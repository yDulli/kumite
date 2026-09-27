// Load-test swarm for Kumite: many light clients (minecraft-protocol, no Mineflayer world or physics) that queue for a
// kit, walk to their opponent, hit with a fully charged attack and queue again after every match.
//
// Run against a LOCAL offline-mode test server only (see tools/bot/README.md, "Load test"). Never point this at a
// public server.
//
//   node load/swarm.mjs                     # standalone: prints the swarm state every 10 s until Ctrl+C
//
// Environment: KUMITE_HOST (localhost), KUMITE_PORT (25565), KUMITE_VERSION (1.21.4), LOAD_PLAYERS (200),
// LOAD_PROCESSES (4), LOAD_KIT (classic), LOAD_JOIN_MS (150, pause between two joins), LOAD_HIT_CHANCE (0.5, share of
// swings that are sent as hits – players miss too), LOAD_QUEUE (1: queue right away, 0: wait for a "queue" message from
// the parent process)
import { fork } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import mc from 'minecraft-protocol';

const host = process.env.KUMITE_HOST ?? 'localhost';
const port = Number(process.env.KUMITE_PORT ?? 25565);
const version = process.env.KUMITE_VERSION ?? '1.21.4';
const players = Number(process.env.LOAD_PLAYERS ?? 200);
const processes = Number(process.env.LOAD_PROCESSES ?? 4);
const kit = process.env.LOAD_KIT ?? 'classic';
const joinMillis = Number(process.env.LOAD_JOIN_MS ?? 150);
const DEBUG = process.env.LOAD_DEBUG === '1';
const hitChance = Number(process.env.LOAD_HIT_CHANCE ?? 0.5);

const REACH = 2.9;
const KEEP_DISTANCE = 2.2;
const STEP = 0.2; // blocks per tick – a little slower than walking
const ATTACK_EVERY = 650; // ms – a sword is fully charged after 625 ms
const REQUEUE_AFTER = 1500; // ms in the lobby before queueing again
const REQUEUE_RETRY = 20000; // ms – queue again if still in the lobby (e.g. the command was lost)

// ─── One client ─────────────────────────────────────────────────────────────

class LoadPlayer {
  constructor(name, stats, queueing) {
    this.name = name;
    this.stats = stats;
    this.queueing = queueing;
    this.entities = new Map();
    this.position = null;
    this.world = '';
    this.lastAttack = 0;
    this.queuedAt = 0;
    this.lobbySince = 0;
    this.connected = false;
  }

  connect() {
    const client = mc.createClient({ host, port, username: this.name, version, auth: 'offline', hideErrors: true });
    this.client = client;
    client.on('login', (packet) => {
      this.connected = true;
      this.self = packet.entityId;
      this.#world(packet.worldState.name);
    });
    client.on('respawn', (packet) => this.#world(packet.worldState.name));
    client.on('position', (packet) => {
      const flags = packet.flags ?? {};
      const base = this.position ?? { x: 0, y: 0, z: 0 };
      this.position = {
        x: flags.x ? base.x + packet.x : packet.x,
        y: flags.y ? base.y + packet.y : packet.y,
        z: flags.z ? base.z + packet.z : packet.z,
      };
      client.write('teleport_confirm', { teleportId: packet.teleportId });
      this.#move(0, 0);
    });
    client.on('spawn_entity', (packet) => {
      if (packet.type === PLAYER_TYPE) {
        this.entities.set(packet.entityId, { x: packet.x, y: packet.y, z: packet.z });
      }
    });
    const moved = (packet) => {
      const entity = this.entities.get(packet.entityId);
      if (entity) {
        entity.x += packet.dX / 4096;
        entity.y += packet.dY / 4096;
        entity.z += packet.dZ / 4096;
      }
    };
    client.on('rel_entity_move', moved);
    client.on('entity_move_look', moved);
    const teleported = (packet) => {
      const entity = this.entities.get(packet.entityId);
      if (entity) Object.assign(entity, { x: packet.x, y: packet.y, z: packet.z });
    };
    client.on('entity_teleport', teleported);
    client.on('sync_entity_position', teleported);
    client.on('entity_destroy', (packet) => {
      for (const id of packet.entityIds) this.entities.delete(id);
    });
    client.on('update_health', (packet) => {
      if (packet.health <= 0) {
        this.stats.deaths++;
        try {
          client.write('client_command', { actionId: 'perform_respawn' });
        } catch {
          client.write('client_command', { actionId: 0 });
        }
      }
    });
    client.on('end', (reason) => {
      if (this.connected) this.stats.disconnects[reason] = (this.stats.disconnects[reason] ?? 0) + 1;
      this.connected = false;
    });
    client.on('kick_disconnect', (packet) => {
      this.stats.kicks[String(packet.reason).slice(0, 80)] = (this.stats.kicks[String(packet.reason).slice(0, 80)] ?? 0) + 1;
    });
    client.on('error', (error) => {
      this.stats.errors[error.message.slice(0, 80)] = (this.stats.errors[error.message.slice(0, 80)] ?? 0) + 1;
    });
  }

  get inArena() {
    return this.world.includes('kumite_arenas');
  }

  #world(name) {
    this.world = name;
    this.entities.clear();
    if (!this.inArena) this.lobbySince = Date.now();
  }

  /** Called every tick (50 ms). */
  tick(now) {
    if (!this.connected || !this.position) return;
    if (!this.inArena) {
      const idle = now - this.lobbySince;
      if (this.queueing.on && idle > REQUEUE_AFTER && now - this.queuedAt > REQUEUE_RETRY) {
        this.queuedAt = now;
        this.stats.queued++;
        this.client.chat(`/queue ${kit}`);
      }
      return;
    }
    const target = this.#nearest();
    if (DEBUG && this.name.endsWith('000') && now - (this.lastDebug ?? 0) > 1000) {
      this.lastDebug = now;
      console.log(`[debug] ${this.name} ${this.world} at ${this.position.x.toFixed(1)},${this.position.y.toFixed(1)},`
          + `${this.position.z.toFixed(1)} · ${this.entities.size} players seen · target ${target
            ? `${target.id} at ${target.distance.toFixed(1)}` : '-'}`);
    }
    if (!target) return;
    const dx = target.x - this.position.x;
    const dz = target.z - this.position.z;
    const distance = Math.hypot(dx, dz);
    const step = Math.min(STEP, Math.max(0, distance - KEEP_DISTANCE));
    this.#move(distance > 0 ? dx / distance * step : 0, distance > 0 ? dz / distance * step : 0,
        -Math.atan2(dx, dz) * 180 / Math.PI);
    if (distance <= REACH && now - this.lastAttack >= ATTACK_EVERY) {
      this.lastAttack = now;
      // Like the game: the attack first, then the swing (1.21.11 resets the attack cooldown on a swing).
      if (Math.random() < hitChance) {
        this.stats.attacks++;
        this.client.write('use_entity', { target: target.id, mouse: 1, sneaking: false });
      }
      this.client.write('arm_animation', { hand: 0 });
    }
  }

  #nearest() {
    let best = null;
    for (const [id, entity] of this.entities) {
      const distance = Math.hypot(entity.x - this.position.x, entity.z - this.position.z);
      if (distance < 48 && (!best || distance < best.distance)) best = { id, distance, x: entity.x, z: entity.z };
    }
    return best;
  }

  #move(dx, dz, yaw = 0) {
    this.position.x += dx;
    this.position.z += dz;
    this.client.write('position_look', {
      x: this.position.x, y: this.position.y, z: this.position.z, yaw, pitch: 0,
      flags: { onGround: true, hasHorizontalCollision: false },
    });
  }
}

let PLAYER_TYPE = 147;

// ─── Worker: a share of the clients ─────────────────────────────────────────

async function worker(first, count, offset) {
  const data = (await import('minecraft-data')).default(version);
  PLAYER_TYPE = data.entitiesByName.player.id;
  const stats = { attacks: 0, queued: 0, deaths: 0, maxLag: 0, cpu: 0, disconnects: {}, kicks: {}, errors: {} };
  const queueing = { on: process.env.LOAD_QUEUE !== '0' };
  const all = [];
  process.on('message', (message) => {
    if (message === 'queue') queueing.on = true;
    if (message === 'stop') {
      for (const player of all) player.client?.end('load test done');
      setTimeout(() => process.exit(0), 1000);
    }
  });
  for (let i = 0; i < count; i++) {
    setTimeout(() => {
      const player = new LoadPlayer(`Load${String(first + i).padStart(3, '0')}`, stats, queueing);
      all.push(player);
      player.connect();
    }, (offset + i * processes) * joinMillis);
  }
  let lastTick = Date.now();
  let cpu = process.cpuUsage();
  let cpuAt = Date.now();
  setInterval(() => {
    const now = Date.now();
    stats.maxLag = Math.max(stats.maxLag, now - lastTick - 50);
    lastTick = now;
    for (const player of all) {
      try {
        player.tick(now);
      } catch (error) {
        stats.errors[error.message.slice(0, 80)] = (stats.errors[error.message.slice(0, 80)] ?? 0) + 1;
      }
    }
  }, 50);
  setInterval(() => {
    const used = process.cpuUsage(cpu);
    stats.cpu = Math.round((used.user + used.system) / 10 / (Date.now() - cpuAt));
    cpu = process.cpuUsage();
    cpuAt = Date.now();
    process.send?.({
      connected: all.filter((player) => player.connected).length,
      inArena: all.filter((player) => player.connected && player.inArena).length,
      ...stats,
    });
  }, 2000);
}

// ─── Parent: starts the workers and sums up their state ─────────────────────

export function startSwarm(options = {}) {
  const env = { ...process.env, ...options.env };
  const total = Number(env.LOAD_PLAYERS ?? players);
  const count = Number(env.LOAD_PROCESSES ?? processes);
  const children = [];
  const states = new Map();
  const perProcess = Math.ceil(total / count);
  for (let index = 0; index < count; index++) {
    const first = index * perProcess;
    const size = Math.min(perProcess, total - first);
    if (size <= 0) break;
    const child = fork(fileURLToPath(import.meta.url), ['--worker', String(first), String(size), String(index)], { env });
    child.on('message', (state) => states.set(index, state));
    children.push(child);
  }
  return {
    state() {
      const sum = { connected: 0, inArena: 0, attacks: 0, queued: 0, deaths: 0, maxLag: 0, cpu: [], disconnects: {}, kicks: {}, errors: {} };
      for (const state of states.values()) {
        for (const key of ['connected', 'inArena', 'attacks', 'queued', 'deaths']) sum[key] += state[key];
        sum.maxLag = Math.max(sum.maxLag, state.maxLag);
        sum.cpu.push(state.cpu);
        for (const key of ['disconnects', 'kicks', 'errors']) {
          for (const [reason, times] of Object.entries(state[key])) sum[key][reason] = (sum[key][reason] ?? 0) + times;
        }
      }
      return sum;
    },
    queue() {
      for (const child of children) child.send('queue');
    },
    stop() {
      for (const child of children) child.send('stop');
      return new Promise((resolve) => setTimeout(resolve, 2500));
    },
  };
}

if (process.argv[2] === '--worker') {
  worker(Number(process.argv[3]), Number(process.argv[4]), Number(process.argv[5]));
} else if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const swarm = startSwarm();
  if (process.env.LOAD_SECONDS) {
    setTimeout(async () => {
      await swarm.stop();
      process.exit(0);
    }, Number(process.env.LOAD_SECONDS) * 1000);
  }
  setInterval(() => {
    const state = swarm.state();
    console.log(`${new Date().toISOString().slice(11, 19)} connected ${state.connected}/${players} · in arenas ${state.inArena}`
        + ` · attacks ${state.attacks} · queued ${state.queued} · worker CPU ${state.cpu.join('/')} % · max tick lag ${state.maxLag} ms`);
  }, 10000);
}
