// Load test for Kumite: starts a LOCAL test server, then measures the server tick in three phases – idle, all load
// players in the lobby, and all of them fighting in parallel 1v1 matches – with spark (tick durations, CPU, memory)
// and a Java Flight Recorder profile (Kumite's share of the main thread during the fight, see JfrShare.java).
// Everything stays local: no profile is uploaded anywhere.
//
// Only for a LOCAL offline-mode test server (see tools/bot/README.md, "Load test"):
//
//   LOAD_SERVER_DIR=../../run node load/load-test.mjs
//
// Environment: everything of swarm.mjs, plus LOAD_SERVER_DIR (server folder, required), LOAD_SERVER_JAR (paper.jar
// in that folder), LOAD_HEAP (5G), LOAD_JVM_FLAGS (extra JVM options, e.g. Aikar's G1 flags), LOAD_ARENA (dojo), LOAD_POOL (players / 2 + 10), LOAD_MEASURE_S (60),
// LOAD_OUT (load-result.txt)
import { spawn } from 'node:child_process';
import { writeFileSync } from 'node:fs';
import path from 'node:path';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { startSwarm } from './swarm.mjs';

const here = path.dirname(fileURLToPath(import.meta.url));
const serverDir = process.env.LOAD_SERVER_DIR;
const serverJar = process.env.LOAD_SERVER_JAR ?? 'paper.jar';
const heap = process.env.LOAD_HEAP ?? '5G';
const jvmFlags = (process.env.LOAD_JVM_FLAGS ?? '').split(/\s+/).filter(Boolean);
const players = Number(process.env.LOAD_PLAYERS ?? 200);
const arena = process.env.LOAD_ARENA ?? 'dojo';
const pool = Number(process.env.LOAD_POOL ?? Math.ceil(players / 2) + 10);
const measureSeconds = Number(process.env.LOAD_MEASURE_S ?? 60);
const out = path.resolve(process.env.LOAD_OUT ?? 'load-result.txt');

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const lines = [];
function report(text) {
  console.log(text);
  lines.push(text);
}

async function waitUntil(condition, timeout, every = 1000) {
  const end = Date.now() + timeout;
  while (Date.now() < end) {
    if (await condition()) return true;
    await sleep(every);
  }
  return false;
}

// ─── The server process: console in, log out ────────────────────────────────

class Server {
  constructor(profile) {
    const args = [`-Xms2G`, `-Xmx${heap}`, ...jvmFlags, '-Dcom.mojang.eula.agree=true',
      `-XX:StartFlightRecording=settings=profile,filename=${profile},dumponexit=true`, '-jar', serverJar, '--nogui'];
    this.process = spawn('java', args, { cwd: serverDir, stdio: ['pipe', 'pipe', 'pipe'] });
    this.log = [];
    let rest = '';
    const read = (chunk) => {
      const text = rest + chunk.toString('utf8');
      const parts = text.split(/\r?\n/);
      rest = parts.pop();
      for (const line of parts) this.log.push(line.replace(/\u001b\[[0-9;]*m/g, ''));
    };
    this.process.stdout.on('data', read);
    this.process.stderr.on('data', read);
    this.exited = new Promise((resolve) => this.process.on('exit', resolve));
  }

  find(pattern, from = 0) {
    for (let i = from; i < this.log.length; i++) {
      const match = this.log[i].match(pattern);
      if (match) return match;
    }
    return null;
  }

  /** Sends a console command and returns the log lines written in the following moments. */
  async command(text, wait = 1500) {
    const from = this.log.length;
    this.process.stdin.write(`${text}\n`);
    await sleep(wait);
    return this.log.slice(from);
  }

  async stop() {
    this.process.stdin.write('stop\n');
    await Promise.race([this.exited, sleep(120000)]);
  }
}

/** spark: "Tick durations (min/med/95%ile/max ms) from last 10s, 1m:" and the next line "a/b/c/d; e/f/g/h". */
function tickDurations(output) {
  const index = output.findIndex((line) => line.includes('Tick durations'));
  const match = index < 0 ? null : output[index + 1]?.match(
      /([\d.]+)\/([\d.]+)\/([\d.]+)\/([\d.]+);\s*([\d.]+)\/([\d.]+)\/([\d.]+)\/([\d.]+)/);
  if (!match) return null;
  const [, , , , , min, median, p95, max] = match.map(Number);
  return { min, median, p95, max };
}

/** Strips the log prefix ("[12:00:00 INFO]: ") from spark's lines. */
function sparkLines(output) {
  return output.map((line) => line.replace(/^\[[\d:]+ \w+\]: /, ''))
      .filter((line) => line.trim() && !line.startsWith('>') && !/^\s*\[[^\]]*\]\s*$/.test(line)
          && !/issued server command|Exception|Couldn't look up|^\s+at /.test(line));
}

async function measure(server, phase, swarm) {
  const samples = [];
  const started = Date.now();
  const end = started + measureSeconds * 1000;
  while (Date.now() < end) {
    if (swarm) samples.push(swarm.state());
    await sleep(5000);
  }
  const tps = await server.command('spark tps', 3000);
  const health = await server.command('spark health', 4000);
  const chunks = await server.command('paper chunkinfo kumite_arenas', 2000);
  const ticks = tickDurations(tps);
  report(`\n=== ${phase} ===`);
  report(ticks ? `Tick (last minute): median ${ticks.median} ms · 95 % ${ticks.p95} ms · max ${ticks.max} ms · min ${ticks.min} ms`
    : 'Tick durations not found in the spark output');
  for (const line of sparkLines(tps).concat(sparkLines(health), sparkLines(chunks))) report(`  ${line}`);
  if (swarm && samples.length) {
    const fighting = samples.map((state) => state.inArena);
    report(`Players in arenas during the minute: min ${Math.min(...fighting)} · average `
      + `${Math.round(fighting.reduce((a, b) => a + b, 0) / fighting.length)} · max ${Math.max(...fighting)}`);
  }
  return { ticks, from: started, to: Date.now() };
}

async function main() {
  if (!serverDir) throw new Error('Set LOAD_SERVER_DIR to the local test server folder');
  const profile = path.resolve(`kumite-load-${Date.now()}.jfr`);
  const server = new Server(profile);
  if (!await waitUntil(() => server.find(/Done \(/), 300000)) throw new Error('The server did not start');
  report(`Load test · ${players} players · kit ${process.env.LOAD_KIT ?? 'classic'} · arena ${arena} · heap ${heap}`
    + `${jvmFlags.length ? ` · ${jvmFlags.join(' ')}` : ''} · ${new Date().toISOString()}`);
  report(server.find(/running Paper version ([^\n]*)/)?.[0] ?? 'Paper version unknown');
  report(server.find(/Kumite [^ ]+ ready in \d+ ms.*/)?.[0] ?? 'Kumite start line not found');

  // Enough copies for every match, built before the measurement.
  const mark = server.log.length;
  await server.command(`kumite arena pool build ${arena} ${pool}`);
  const built = await waitUntil(() => server.find(/Built \d+ instance\(s\) of/, mark), 900000, 2000);
  report(built ? server.find(/Built \d+ instance\(s\) of.*/, mark)[0].replace(/^\[[\d:]+ \w+\]: /, '')
    : 'Arena pool not ready in time – measuring anyway');
  await sleep(10000);
  const idle = await measure(server, 'Idle (no players)', null);

  const swarm = startSwarm({ env: { LOAD_QUEUE: '0' } });
  const joined = await waitUntil(() => swarm.state().connected >= players, 180000);
  report(`\n${swarm.state().connected}/${players} players joined${joined ? '' : ' (timeout)'}`);
  await sleep(10000);
  const lobby = await measure(server, `Lobby (${players} players, no matches)`, swarm);

  swarm.queue();
  const fighting = await waitUntil(() => swarm.state().inArena >= players * 0.95, 240000);
  report(`\n${swarm.state().inArena} players in arenas${fighting ? '' : ' (fewer than 95 % after 4 min)'}`);
  await sleep(10000);
  const fight = await measure(server, `Fighting (${players} players in parallel 1v1 matches)`, swarm);
  const state = swarm.state();
  report(`\nSwarm: attacks ${state.attacks} · queued ${state.queued} · deaths ${state.deaths}`
    + ` · disconnects ${JSON.stringify(state.disconnects)} · kicks ${JSON.stringify(state.kicks)} · errors ${JSON.stringify(state.errors)}`);
  await swarm.stop();

  const problems = server.log.filter((line) => /(WARN|ERROR)\]: \[Kumite\]/.test(line));
  report(`\nKumite warnings/errors in the log: ${problems.length}`);
  for (const line of problems.slice(0, 10)) report(`  ${line}`);
  await server.stop();

  for (const [phase, window] of [['lobby', lobby], ['fight', fight]]) {
    try {
      const share = execFileSync('java', [path.join(here, 'JfrShare.java'), profile, String(window.from), String(window.to)],
          { encoding: 'utf8', maxBuffer: 16 * 1024 * 1024 });
      report(`\n=== Main thread in the ${phase} phase (Java Flight Recorder) ===`);
      report(share.trim());
    } catch (error) {
      report(`Profile could not be read: ${error.message}`);
    }
  }
  report(`\nSummary: median tick idle ${idle.ticks?.median} ms · lobby ${lobby.ticks?.median} ms · fighting ${fight.ticks?.median} ms`
    + ` (95 %: ${idle.ticks?.p95} / ${lobby.ticks?.p95} / ${fight.ticks?.p95} ms)`);
  writeFileSync(out, lines.join('\n') + '\n');
  process.exit(0);
}

main().catch((error) => {
  console.error(error);
  process.exit(1);
});
