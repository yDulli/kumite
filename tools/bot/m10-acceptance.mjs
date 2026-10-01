// M10 acceptance scenario for Kumite: events. A tournament of nine in Sumo (seven byes, eight fights to the champion),
// a tournament of three with a walkover in the final, a Sumo event of four that starts on its own and survives a
// player quitting, and king of the hill for three. Every fight is decided by the bots: the one listed later steps off the ring, so the first bot (KumiteBot)
// wins everything. With KUMITE_WEB the event pages are checked too.
//
// Run against a LOCAL test server only (online-mode=false, "KumiteBot" as operator, difficulty peaceful,
// theme.small-caps: false, max-players >= 10, the premade Sumo kit and arena). See tools/bot/README.md.
// Never point this at a public server.
//
//   KUMITE_WEB=<web.public-url> node m10-acceptance.mjs
//
// Environment: KUMITE_HOST (localhost), KUMITE_PORT (25565), KUMITE_VERSION (1.21.4),
//              KUMITE_WEB (optional: web.enabled with this web.public-url)

import mineflayer from 'mineflayer';
import { Vec3 } from 'vec3';

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const results = [];
const version = process.env.KUMITE_VERSION ?? '1.21.4';
const web = process.env.KUMITE_WEB;

function check(name, ok, detail = '') {
  results.push({ name, ok });
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? `  (${detail})` : ''}`);
}

function plainText(component) {
  if (component == null) return '';
  if (typeof component === 'string') return component;
  if (Array.isArray(component)) return component.map(plainText).join('');
  if (component.type === 'string') return component.value;
  if (component.type === 'compound' || component.type === 'list') return plainText(component.value);
  if (component.type !== undefined && component.value !== undefined) return plainText(component.value);
  let text = '';
  if (component.text !== undefined) text += plainText(component.text);
  if (component[''] !== undefined) text += plainText(component['']);
  if (component.extra !== undefined) text += plainText(component.extra);
  return text;
}

function safeJson(text) {
  if (typeof text !== 'string') return text;
  try {
    return JSON.parse(text);
  } catch {
    return text;
  }
}

class Player {
  constructor(name) {
    this.name = name;
    this.lines = [];
  }

  async connect() {
    const bot = mineflayer.createBot({
      host: process.env.KUMITE_HOST ?? 'localhost',
      port: Number(process.env.KUMITE_PORT ?? 25565),
      username: this.name,
      auth: 'offline',
      version,
    });
    this.bot = bot;
    const log = (kind, text) => {
      this.lines.push(text);
      console.log(`  [${this.name} ${kind}] ${text.replace(/\n/g, ' ⏎ ')}`);
    };
    bot.on('message', (message) => log('chat', (message.unsigned ?? message).toString()));
    const client = bot._client;
    client.on('action_bar', (packet) => log('bar', plainText(packet.text)));
    client.on('set_title_text', (packet) => log('title', plainText(packet.text)));
    client.on('set_title_subtitle', (packet) => log('subtitle', plainText(packet.text)));
    bot.on('kicked', (reason) => console.log(`  [${this.name}] kicked: ${JSON.stringify(reason)}`));
    bot.on('error', (error) => console.log(`  [${this.name}] error: ${error.message}`));
    await new Promise((resolve) => bot.once('spawn', resolve));
    await sleep(1500);
  }

  mark() {
    return this.lines.length;
  }

  /** The first line from {@code from} on that matches, with its index; null after the timeout. */
  async waitForLine(pattern, from = 0, timeout = 15000) {
    const end = Date.now() + timeout;
    while (Date.now() < end) {
      for (let i = from; i < this.lines.length; i++) {
        const match = this.lines[i].match(pattern);
        if (match) return { match, index: i };
      }
      await sleep(50);
    }
    return null;
  }

  async waitFor(pattern, from = 0, timeout = 15000) {
    return (await this.waitForLine(pattern, from, timeout))?.match ?? null;
  }

  count(pattern, from = 0) {
    return this.lines.slice(from).filter((line) => pattern.test(line)).length;
  }

  async command(text, pattern, timeout) {
    const mark = this.mark();
    this.bot.chat(`/${text}`);
    if (!pattern) {
      await sleep(500);
      return null;
    }
    return this.waitFor(pattern, mark, timeout);
  }

  inLobby() {
    const position = this.bot.entity?.position;
    return !!position && Math.abs(position.x) < 100 && Math.abs(position.z) < 100 && position.y > -61
        && this.bot.game.gameMode === 'adventure';
  }

  /** Name of the item in hotbar slot {@code slot} (0–8). */
  hotbar(slot) {
    return this.bot.inventory.slots[36 + slot]?.name ?? '';
  }

  /** Display name of the item in hotbar slot {@code slot} (0–8). */
  hotbarName(slot) {
    const item = this.bot.inventory.slots[36 + slot];
    return item?.customName ? plainText(safeJson(item.customName)) : '';
  }

  /** Walks straight towards a point (x, z) until close enough. */
  async walkTo(x, z, within = 0.6, timeout = 8000) {
    const end = Date.now() + timeout;
    while (Date.now() < end) {
      const position = this.bot.entity.position;
      if (Math.hypot(x - position.x, z - position.z) <= within) break;
      await this.bot.lookAt(new Vec3(x, position.y + 1.62, z), true);
      this.bot.setControlState('forward', true);
      await sleep(100);
    }
    this.bot.clearControlStates();
  }
}

async function waitUntil(condition, timeout = 10000) {
  const end = Date.now() + timeout;
  while (Date.now() < end) {
    if (await condition()) return true;
    await sleep(100);
  }
  return false;
}

async function api(path) {
  const response = await fetch(`${web}${path}`);
  return { status: response.status, json: response.ok ? await response.json() : null };
}

const everyone = ['KumiteBot', 'KumiteWatch', 'KumiteRival', 'KumiteFour', 'KumiteFive', 'KumiteSix', 'KumiteSeven',
  'KumiteEight', 'KumiteNine', 'KumiteTen'].map((name) => new Player(name));
const [host, watch, rival, four, , , seven, eight, , ten] = everyone;
const rank = (name) => everyone.findIndex((player) => player.name === name);

/**
 * Decides every Sumo fight of the given players: after "Hajime!" the one listed later steps back off the ring.
 * Returns a stop function that resolves once every loop has ended.
 */
function autoFight(players) {
  const state = { done: false, fights: 0 };
  const loops = players.map(async (player) => {
    let from = player.mark();
    while (!state.done) {
      const hit = await player.waitForLine(/^Hajime!$/, from, 500);
      if (!hit) continue;
      from = hit.index + 1;
      await sleep(300);
      // Watchers (spectator mode) only look.
      const opponent = player.bot.game.gameMode === 'spectator' ? null
        : player.bot.nearestEntity((entity) => entity.type === 'player' && entity.username !== player.name);
      if (opponent && rank(player.name) > rank(opponent.username)) {
        state.fights++;
        player.bot.setControlState('back', true);
        await waitUntil(() => player.inLobby(), 20000);
        player.bot.clearControlStates();
      }
    }
  });
  return async () => {
    state.done = true;
    await Promise.all(loops);
    return state.fights;
  };
}

// ─── Scenarios ──────────────────────────────────────────────────────────────

/** Leftovers of an earlier run. */
async function cleanUp() {
  await host.command('event cancel', null);
  for (const player of everyone) {
    await player.command('leave', null);
  }
}

async function commands() {
  check('/event without an event', !!(await watch.command('event', /No event right now\./, 3000)));
  check('only hosts can host', !!(await rival.command('event host tournament sumo', /Unknown or incomplete command|Incorrect argument/, 3000)));
  check('unknown event types', !!(await host.command('event host bingo sumo', /Unknown event type bingo\. Types: tournament, sumo, koth/, 3000)));
  check('unknown kits', !!(await host.command('event host tournament nokit', /There is no kit nokit/, 3000)));
}

async function signupAndCancel() {
  const marks = everyone.map((player) => player.mark());
  await host.command('event host tournament sumo', null);
  const announced = await Promise.all(everyone.map((player, index) =>
    player.waitFor(/★ Tournament in Sumo · hosted by KumiteBot[\s\S]*\[Join\] · sign-up for \d+s · \/event join/, marks[index], 5000)));
  check('everyone sees the announcement with a join button', announced.every(Boolean),
    announced.map((line) => (line ? 1 : 0)).join(''));
  check('a second event waits', !!(await host.command('event host sumo sumo', /An event is already on: Tournament\./, 3000)));
  check('joining', !!(await seven.command('event join', /You're in the Tournament \(1\/64\)/, 3000)));
  check('the leave item while waiting', await waitUntil(() => seven.hotbar(8) === 'red_dye'
      && /Leave the event/.test(seven.hotbarName(8)), 3000), `${seven.hotbar(8)} "${seven.hotbarName(8)}"`);
  check('starting early needs enough players', !!(await host.command('event start', /Not enough players yet \(1\/2\) – the sign-up stays open\./, 3000)));
  check('/leave leaves the event', !!(await seven.command('leave', /You left the Tournament\./, 3000)));
  check('the lobby items come back', await waitUntil(() => seven.hotbar(8) !== 'red_dye', 3000), seven.hotbar(8));
  const cancelled = ten.mark();
  await host.command('event cancel', null);
  check('cancelling tells everyone', !!(await ten.waitFor(/The Tournament was cancelled by KumiteBot\./, cancelled, 3000)));
  check('nothing is running afterwards', !!(await ten.command('event', /No event right now\./, 3000)));
}

let tournamentId = null;

async function tournament() {
  const fighters = everyone.slice(0, 9);
  const marks = new Map(everyone.map((player) => [player, player.mark()]));
  await host.command('event host tournament sumo', null);
  check('/event during sign-up', !!(await ten.command('event', /Tournament in Sumo · sign-up, \d+s left · 0\/64 players \[Join\]/, 3000)));
  await seven.command('party create', /Party created/, 3000);
  check('parties cannot join', !!(await seven.command('event join', /Leave your party first/, 3000)));
  await seven.command('party disband', null);
  await eight.command('queue sumo', null);
  check('players in a queue cannot join', !!(await eight.command('event join', /Finish your match or leave the queue first\./, 3000)));
  await eight.command('leave', null);
  await sleep(500);
  for (const [index, player] of fighters.entries()) {
    check(`${player.name} joins`, !!(await player.command('event join', new RegExp(`You're in the Tournament \\(${index + 1}/64\\)`), 3000)));
  }
  check('joining twice', !!(await host.command('event join', /You're already signed up\./, 3000)));
  if (web) {
    const events = await api('/api/events');
    check('the web shows the sign-up', events.json?.current?.status === 'signup' && events.json.current.players === 9
        && events.json.current.type === 'tournament', JSON.stringify(events.json?.current));
    tournamentId = events.json?.current?.id ?? null;
  }

  const stop = autoFight(fighters);
  check('starting early', !!(await host.command('event start', /Starting now with 9 players\./, 3000)));
  const titles = await Promise.all(fighters.map((player) => player.waitFor(/^9 players · good luck!$/, marks.get(player), 5000)));
  check('every player gets the start title', titles.every(Boolean));
  await sleep(1000);
  // Nine players: a bracket of 16, the seven best seeds skip the first round, 8 and 9 fight for the last place.
  const byes = fighters.filter((player) => player.count(/No opponent this round – you move on \(Round of 16\)\./, marks.get(player)) > 0);
  check('the seven best seeds get a free pass', byes.length === 7, byes.map((player) => player.name).join(', '));
  check('the first round is announced', !!(await host.waitFor(/Round of 16 · 1 fight\(s\)/, marks.get(host), 5000)));
  const first = fighters.filter((player) => player.count(/Next up: you vs \w+ · Round of 16/, marks.get(player)) > 0);
  check('the two without a pass hear their opponent', first.length === 2, first.map((player) => player.name).join(', '));
  check('quarter-finals between two passes start at once', !!(await host.waitFor(/Quarter-finals · 4 fight\(s\)/, marks.get(host), 5000)));

  const won = await ten.waitFor(/★ KumiteBot wins the Tournament in Sumo!/, marks.get(ten), 300000);
  const fights = await stop();
  check('the champion is announced to everyone', !!won);
  check('the champion gets a title', !!(await host.waitFor(/^Champion!$/, marks.get(host), 5000)));
  check('eight fights were fought', fights === 8, `${fights}`);
  check('the champion hears every result', host.count(/\w+ beats \w+ and moves on\./, marks.get(host)) === 8,
    `${host.count(/beats/, marks.get(host))}`);
  const out = fighters.filter((player) => player !== host);
  check('the losers are out', out.every((player) => player.count(/You're out of the Tournament\. Thanks for fighting!/, marks.get(player)) === 1),
    out.map((player) => `${player.name}:${player.count(/You're out/, marks.get(player))}`).join(' '));
  check('everyone is back in the lobby', await waitUntil(() => fighters.every((player) => player.inLobby()), 20000));
  check('with the lobby items', await waitUntil(() => fighters.every((player) => player.hotbar(8) !== 'red_dye'), 5000),
    fighters.map((player) => player.hotbar(8)).join(','));
  check('free to queue again', !!(await watch.command('queue sumo', /Searching Sumo/, 3000)));
  await watch.command('leave', null);

  if (web) {
    const events = await api('/api/events');
    const latest = events.json?.recent?.[0];
    check('the web lists the tournament', events.json?.current === null && latest?.type === 'tournament'
        && latest.winner?.name === 'KumiteBot' && latest.players === 9 && latest.id === tournamentId, JSON.stringify(latest));
    const detail = await api(`/api/events/${tournamentId}`);
    const rounds = detail.json?.rounds ?? [];
    const fought = rounds.flat().filter((match) => match.matchId).length;
    check('the bracket on the web', rounds.length === 4 && rounds[0].length === 8
        && rounds[0].filter((match) => match.bye).length === 7 && rounds[3][0]?.winner?.name === 'KumiteBot' && fought === 8,
    JSON.stringify(rounds.map((round) => round.map((match) => `${match.first?.name}-${match.second?.name}>${match.winner?.name}`))));
    const page = await (await fetch(`${web}/event/${tournamentId}`)).text();
    check('the event page has its preview texts', /<title>Tournament · Sumo · [^<]+<\/title>/.test(page)
        && /with 9 players · winner: KumiteBot/.test(page), page.match(/<title>.*?<\/title>/)?.[0]);
  }
}

/** Three players, the host only hosts: the one with the free pass leaves, the final is a walkover. */
async function walkover() {
  const fighters = [watch, rival, four];
  const marks = new Map(everyone.map((player) => [player, player.mark()]));
  await host.command('event host tournament sumo', null);
  for (const player of fighters) {
    await player.command('event join', /You're in the Tournament/, 3000);
  }
  const stop = autoFight(fighters);
  await host.command('event start', /Starting now with 3 players\./, 3000);
  await sleep(1000);
  const pass = fighters.find((player) => player.count(/you move on \(Semi-finals\)/, marks.get(player)) > 0);
  check('one free pass', !!pass, pass?.name);
  if (!pass) {
    await stop();
    await host.command('event cancel', null);
    return;
  }
  check('leaving while waiting for the final', !!(await pass.command('event leave', /You left the Tournament\./, 3000)));
  const winner = fighters.filter((player) => player !== pass).sort((a, b) => rank(a.name) - rank(b.name))[0];
  const won = await ten.waitFor(new RegExp(`★ ${winner.name} wins the Tournament in Sumo!`), marks.get(ten), 90000);
  const fights = await stop();
  check('the semi-final winner wins the walkover final', !!won && fights === 1, `${winner.name}, ${fights} fight(s)`);
  check('the one who left is not told they lost', pass.count(/You're out of the Tournament/, marks.get(pass)) === 0);
  if (web) {
    const id = (await api('/api/events')).json?.recent?.[0]?.id;
    const final = (await api(`/api/events/${id}`)).json?.rounds?.[1]?.[0];
    check('the final on the web is a walkover', final?.winner?.name === winner.name && final.matchId === null
        && !final.bye && final.first?.name === pass.name, JSON.stringify(final));
  }
  await waitUntil(() => fighters.every((player) => player.inLobby()), 20000);
}

async function sumoEvent() {
  const fighters = [host, watch, rival, four];
  const marks = new Map(everyone.map((player) => [player, player.mark()]));
  await host.command('event host sumo sumo', null);
  const seconds = Number((await ten.waitFor(/★ Sumo event in Sumo · hosted by KumiteBot[\s\S]*\[Join\] · sign-up for (\d+)s/, marks.get(ten), 5000))?.[1] ?? 60);
  for (const player of fighters) {
    await player.command('event join', /You're in the Sumo event/, 3000);
  }
  check('a reminder for the others', !!(await ten.waitFor(/Sumo event starts in \d+s · 4 signed up \[Join\]/, marks.get(ten), (seconds + 2) * 1000)));
  const stop = autoFight(fighters);
  check('the Sumo event starts on its own', !!(await host.waitFor(/^Sumo event$/, marks.get(host), (seconds + 5) * 1000)));
  const first = await host.waitFor(/⚔ (\w+) vs (\w+) · 4 left/, marks.get(host), 10000);
  check('the first fight is announced', !!first, first?.[0]);
  const waiting = fighters.filter((player) => first && !first.slice(1, 3).includes(player.name));
  const watched = await Promise.all(waiting.map((player) => player.waitFor(/Watching \w+ · Sumo/, marks.get(player), 15000)));
  check('the others watch the fight', waiting.length === 2 && watched.every(Boolean), waiting.map((player) => player.name).join(', '));
  // A watcher quits: the event goes on without them.
  const quitter = waiting.sort((a, b) => rank(b.name) - rank(a.name))[0];
  quitter?.bot.quit();
  const won = await ten.waitFor(/★ KumiteBot wins the Sumo event in Sumo!/, marks.get(ten), 120000);
  const fights = await stop();
  check('the Sumo event has a winner', !!won);
  check('two fights without the one who quit', fights === 2, `${fights}`);
  if (quitter) {
    await quitter.connect();
    check('the one who quit is free again', !!(await quitter.command('event', /No event right now\./, 3000))
        && quitter.hotbar(8) !== 'red_dye', quitter.hotbar(8));
  }
  check('everyone is back in the lobby', await waitUntil(() => fighters.every((player) => player.inLobby()), 20000));
  if (web) {
    const id = (await api('/api/events')).json?.recent?.[0]?.id;
    const detail = await api(`/api/events/${id}`);
    const list = detail.json?.fights ?? [];
    check('the fights on the web', detail.json?.event?.type === 'sumo' && list.length === 2
        && list.every((fight) => fight.winner && fight.matchId && !fight.running) && list[1].winner.name === 'KumiteBot',
    JSON.stringify(list.map((fight) => `${fight.first.name}-${fight.second.name}>${fight.winner?.name}`)));
  }
}

async function kingOfTheHill() {
  const fighters = [host, watch, rival];
  const marks = new Map(everyone.map((player) => [player, player.mark()]));
  await host.command('event host koth sumo 5', null);
  for (const player of fighters) {
    await player.command('event join', /You're in the King of the hill/, 3000);
  }
  await host.command('event start', null);
  const hill = await host.waitFor(/The hill is the middle of the arena \((-?\d+) (-?\d+) (-?\d+)\)\. Hold it alone for 5s\./, marks.get(host), 20000);
  check('the fighters learn where the hill is', !!hill, hill?.[0]);
  check('nobody starts on the hill', !!(await host.waitFor(/The hill is free – get on it!/, marks.get(host), 3000)));
  if (!hill) return;
  const [x, z] = [Number(hill[1]) + 0.5, Number(hill[3]) + 0.5];
  // Two climb the hill: contested. Then one steps back and the other holds it alone.
  const contestedMark = host.mark();
  await Promise.all([host.walkTo(x, z), watch.walkTo(x, z, 0.9)]);
  check('two on the hill: contested', !!(await host.waitFor(/The hill is contested!/, contestedMark, 3000)));
  watch.bot.setControlState('back', true);
  await sleep(900);
  watch.bot.clearControlStates();
  await host.walkTo(x, z, 0.4, 3000);
  check('one alone holds it', !!(await rival.waitFor(/KumiteBot holds the hill · 3\/5/, marks.get(rival), 8000)));
  check('holding it long enough wins', !!(await ten.waitFor(/★ KumiteBot wins the King of the hill in Sumo!/, marks.get(ten), 10000)));
  check('everyone is back in the lobby', await waitUntil(() => fighters.every((player) => player.inLobby()), 20000));
  if (web) {
    const id = (await api('/api/events')).json?.recent?.[0]?.id;
    const detail = await api(`/api/events/${id}`);
    const points = detail.json?.points ?? [];
    check('the hill points on the web', detail.json?.event?.type === 'koth' && detail.json.target === 5
        && points[0]?.player?.name === 'KumiteBot' && points[0].points === 5, JSON.stringify(points));
  }
}

async function main() {
  for (const player of everyone) {
    await player.connect();
  }
  for (const step of [cleanUp, commands, signupAndCancel, tournament, walkover, sumoEvent, kingOfTheHill]) {
    console.log(`── ${step.name}`);
    try {
      await step();
    } catch (error) {
      check('step crashed', false, error.stack);
    }
  }
  const failed = results.filter((result) => !result.ok);
  console.log(`\n${results.length - failed.length}/${results.length} checks passed`);
  process.exit(failed.length === 0 ? 0 : 1);
}

main();
