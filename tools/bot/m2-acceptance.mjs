// M2 acceptance scenario for Kumite: matches, queue, duels, spectating – played by three Mineflayer bots.
//
// Run against a LOCAL test server only: online-mode=false, a flat world, a FRESH plugin folder (so the premade kits
// and arenas get installed), "KumiteBot" as operator and matches.duel-timeout: 5s (see tools/bot/README.md).
// Never point this at a public server.
//
//   node m2-acceptance.mjs                  # everything; ends by stopping the server during a match (/stop)
//   node m2-acceptance.mjs --after-restart  # after restarting the server: the stopped match left nobody behind
//
// Environment: KUMITE_HOST (localhost), KUMITE_PORT (25565), KUMITE_VERSION (1.21.4)

import mineflayer from 'mineflayer';

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const results = [];

function check(name, ok, detail = '') {
  results.push({ name, ok });
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? `  (${detail})` : ''}`);
}

/** Collects the text of a chat component in network (NBT) or JSON form. */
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

/** One bot with its own log of chat, action bar and title lines. */
class Player {
  constructor(name) {
    this.name = name;
    this.lines = [];
    this.raw = [];
    this.hurt = 0;
  }

  async connect() {
    this.lines.length = 0;
    this.raw.length = 0;
    const bot = mineflayer.createBot({
      host: process.env.KUMITE_HOST ?? 'localhost',
      port: Number(process.env.KUMITE_PORT ?? 25565),
      username: this.name,
      auth: 'offline',
      version: process.env.KUMITE_VERSION ?? '1.21.4',
    });
    this.bot = bot;
    const log = (kind, text) => {
      this.lines.push(text);
      console.log(`  [${this.name} ${kind}] ${text.replace(/\n/g, ' ⏎ ')}`);
    };
    bot.on('message', (message) => {
      this.raw.push(JSON.stringify(message.json));
      log('chat', message.toString());
    });
    // Paper sends action bars and titles as components; read the packets directly.
    bot._client.on('action_bar', (packet) => log('bar', plainText(packet.text)));
    bot._client.on('set_title_text', (packet) => log('title', plainText(packet.text)));
    bot._client.on('set_title_subtitle', (packet) => log('subtitle', plainText(packet.text)));
    bot.on('entityHurt', (entity) => {
      if (entity === bot.entity) this.hurt++;
    });
    bot.on('kicked', (reason) => console.log(`  [${this.name}] kicked: ${JSON.stringify(reason)}`));
    bot.on('error', (error) => console.log(`  [${this.name}] error: ${error.message}`));
    bot.on('end', () => {
      if (this.bot === bot) this.connected = false;
    });
    await new Promise((resolve) => bot.once('spawn', resolve));
    this.connected = true;
    await sleep(1500);
  }

  mark() {
    return this.lines.length;
  }

  async waitFor(pattern, from = 0, timeout = 15000) {
    const end = Date.now() + timeout;
    while (Date.now() < end) {
      for (let i = from; i < this.lines.length; i++) {
        const match = this.lines[i].match(pattern);
        if (match) return match;
      }
      await sleep(50);
    }
    return null;
  }

  /** The first raw (JSON) chat message since `from` containing a click command matching the pattern. */
  clickCommand(pattern, from = 0) {
    for (let i = from; i < this.raw.length; i++) {
      const match = this.raw[i].match(pattern);
      if (match) return match[0];
    }
    return null;
  }

  async command(text, pattern, timeout) {
    const mark = this.mark();
    this.bot.chat(`/${text}`);
    if (!pattern) {
      await sleep(400);
      return null;
    }
    return this.waitFor(pattern, mark, timeout);
  }

  position() {
    return this.bot.entity.position.clone();
  }

  inArena() {
    // Arena instances live far away from the lobby, at y 64 and above.
    const position = this.bot.entity.position;
    return Math.abs(position.x) > 100 || Math.abs(position.z) > 100;
  }

  async quit() {
    const ended = new Promise((resolve) => this.bot.once('end', resolve));
    this.bot.quit();
    await ended;
  }
}

/** Walks towards the opponent and hits whenever in reach, until `stop()` says the match is over. */
async function fight(player, opponent, stop, timeout = 45000) {
  const bot = player.bot;
  bot.setQuickBarSlot(0);
  let lastHit = 0;
  const end = Date.now() + timeout;
  while (Date.now() < end && !stop()) {
    const target = bot.players[opponent.name]?.entity;
    if (target) {
      await bot.lookAt(target.position.offset(0, 1.5, 0), true);
      const distance = bot.entity.position.distanceTo(target.position);
      bot.setControlState('forward', distance > 2.4);
      bot.setControlState('sprint', distance > 2.4);
      if (distance < 3.2 && Date.now() - lastHit > 520) {
        bot.attack(target);
        lastHit = Date.now();
      }
    }
    await sleep(50);
  }
  bot.clearControlStates();
}

/** Parses the player blocks of a summary message. */
function summaryOf(player, from) {
  for (let i = from; i < player.lines.length; i++) {
    const text = player.lines[i];
    if (!text.includes('[Inventory]')) continue;
    const players = {};
    const block = /(\w+) ❤ ([\d.-]+) \[Inventory\]\n Hits (\d+) · Combo (\d+) · Crits (\d+) · Damage ([\d.]+)❤ dealt, ([\d.]+)❤ taken/g;
    let match;
    while ((match = block.exec(text)) !== null) {
      players[match[1]] = {
        health: Number(match[2]), hits: Number(match[3]), combo: Number(match[4]), crits: Number(match[5]),
        dealt: Number(match[6]), taken: Number(match[7]),
      };
    }
    return { text, players };
  }
  return null;
}

async function waitUntil(condition, timeout = 10000) {
  const end = Date.now() + timeout;
  while (Date.now() < end) {
    if (condition()) return true;
    await sleep(25);
  }
  return false;
}

/** Nothing but the lobby hotbar (M4): every item sits in the hotbar and is a "right-click" item. */
function onlyLobbyHotbar(player) {
  const name = (item) => {
    if (typeof item.customName !== 'string') return plainText(item.customName);
    try {
      return plainText(JSON.parse(item.customName));
    } catch {
      return item.customName;
    }
  };
  return player.bot.inventory.items().every((item) => item.slot >= 36 && item.slot <= 44
      && /right-click/.test(name(item)));
}

/** The kit icons of a kit menu: without the frame (glass panes) and the info item at the top (a head). */
function kitIcons(window) {
  // The bottom row holds the tabs to the other play menus.
  return window.containerItems().filter((item) => item.slot < 45 && !item.name.endsWith('_stained_glass_pane')
      && item.name !== 'player_head');
}

async function backInLobby(player, timeout = 8000) {
  return waitUntil(() => !player.inArena() && player.bot.game.gameMode === 'adventure' && onlyLobbyHotbar(player),
      timeout);
}

const admin = new Player('KumiteBot');
const rival = new Player('KumiteRival');
const watcher = new Player('KumiteWatch');

async function premadeContent() {
  check('premade kits installed', !!(await admin.command('kumite kit list', /Kits \(14\)/)));
  check('premade arenas installed', !!(await admin.command('kumite arena list', /Arenas \(4\)/)));
  await sleep(500);
  check('joining players land in the lobby (adventure)', admin.bot.game.gameMode === 'adventure'
      && rival.bot.game.gameMode === 'adventure', `${admin.bot.game.gameMode}/${rival.bot.game.gameMode}`);
}

async function queueMenu() {
  const opened = new Promise((resolve) => admin.bot.once('windowOpen', resolve));
  admin.bot.chat('/queue');
  const window = await Promise.race([opened, sleep(5000).then(() => null)]);
  const kits = window ? kitIcons(window).length : 0;
  check('/queue opens the kit menu', !!window && kits === 14, `${kits} kits`);
  if (window) {
    const classic = window.containerItems().find((item) => item.name === 'iron_sword');
    const mark = admin.mark();
    await admin.bot.clickWindow(classic.slot, 0, 0);
    check('clicking a kit joins its queue', !!(await admin.waitFor(/Searching Classic/, mark)));
  }
  check('/queue classic again leaves', !!(await admin.command('queue classic', /Left the queue for Classic/)));
}

async function queueFight() {
  await admin.command('queue classic', /Searching Classic/);
  const started = Date.now();
  const mark = { admin: admin.mark(), rival: rival.mark() };
  rival.bot.chat('/queue classic');
  const arrived = await waitUntil(() => admin.inArena() && rival.inArena(), 5000);
  const millis = Date.now() - started;
  check('queue → both in the arena within 1 s (warm pool)', arrived && millis < 1000, `${millis} ms`);
  check('opponent found message', !!(await rival.waitFor(/Opponent found: KumiteBot/, mark.rival, 3000)));

  // Someone else opens the queue menu: the classic icon shows the two fighters.
  const opened = new Promise((resolve) => watcher.bot.once('windowOpen', resolve));
  watcher.bot.chat('/queue');
  const menu = await Promise.race([opened, sleep(5000).then(() => null)]);
  const count = menu?.containerItems().find((item) => item.name === 'iron_sword')?.count;
  check('queue menu shows live numbers (2 fighting)', count === 2, `classic icon count ${count}`);
  if (menu) watcher.bot.closeWindow(menu);

  // Countdown: walking is blocked.
  await admin.waitFor(/^3$/, mark.admin, 3000);
  const before = admin.position();
  admin.bot.setControlState('forward', true);
  await sleep(800);
  admin.bot.setControlState('forward', false);
  const moved = Math.hypot(admin.position().x - before.x, admin.position().z - before.z);
  check('frozen during the countdown', moved < 0.2, `moved ${moved.toFixed(2)} blocks`);

  check('Hajime! starts the fight', !!(await admin.waitFor(/Hajime!/, mark.admin, 5000)));
  admin.hurt = 0;
  rival.hurt = 0;
  let over = false;
  const endWatch = Promise.race([
    admin.waitFor(/Yame!/, mark.admin, 60000),
    rival.waitFor(/Yame!/, mark.rival, 60000),
  ]).then(() => { over = true; });
  let health = {};
  await Promise.all([fight(admin, rival, () => over), fight(rival, admin, () => over), endWatch]);
  health = { [admin.name]: admin.bot.health, [rival.name]: rival.bot.health };
  check('Yame! ends the match', over);

  const adminSummary = await waitUntil(() => summaryOf(admin, mark.admin) !== null, 3000) && summaryOf(admin, mark.admin);
  const rivalSummary = summaryOf(rival, mark.rival);
  check('both get one summary message', !!adminSummary && !!rivalSummary);
  if (adminSummary && rivalSummary) {
    const won = adminSummary.text.includes('Victory') ? admin : rival;
    const lost = won === admin ? rival : admin;
    const stats = adminSummary.players;
    const winner = stats[won.name];
    const loser = stats[lost.name];
    console.log(`  summary: ${JSON.stringify(stats)} · hurt seen: ${won.name} ${won.hurt}, ${lost.name} ${lost.hurt}`);
    check('winner sees Victory, loser Defeat',
        (won === admin ? adminSummary : rivalSummary).text.includes('Victory')
        && (lost === admin ? adminSummary : rivalSummary).text.includes('Defeat'));
    check('loser ends with 0 hearts', loser.health === 0);
    check('winner health matches the client', Math.abs(winner.health - health[won.name] / 2) <= 0.5,
        `${winner.health} vs client ${health[won.name] / 2}`);
    check('dealt and taken match across players', Math.abs(winner.dealt - loser.taken) < 0.05
        && Math.abs(loser.dealt - winner.taken) < 0.05);
    // The finishing blow is cancelled (no death), so the loser saw one hurt animation less.
    check('winner hits = hits the loser felt + finishing blow', winner.hits === lost.hurt + 1,
        `${winner.hits} vs ${lost.hurt}+1`);
    check('loser hits = hits the winner felt', loser.hits === won.hurt, `${loser.hits} vs ${won.hurt}`);
    check('combo is between 1 and hits', winner.combo >= 1 && winner.combo <= winner.hits);
    check('summary has a rematch button', !!admin.clickCommand(/\/duel KumiteRival classic/));
  }

  // The inventory button of the summary.
  const button = admin.clickCommand(/\/matchinv [0-9A-Z]{26} [0-9a-f-]{36}/);
  check('summary has inventory buttons', !!button, button ?? '');
  check('both back in the lobby with only the lobby hotbar', await backInLobby(admin) && await backInLobby(rival));
  if (button) {
    const opened = new Promise((resolve) => admin.bot.once('windowOpen', resolve));
    admin.bot.chat(button);
    const window = await Promise.race([opened, sleep(5000).then(() => null)]);
    const names = window ? window.containerItems().map((item) => item.name) : [];
    check('inventory view shows the final items', names.includes('iron_sword') && names.includes('book'),
        names.join(','));
    if (window) admin.bot.closeWindow(window);
  }
}

async function sumo() {
  const mark = { admin: admin.mark(), rival: rival.mark() };
  await admin.command('queue sumo', /Searching Sumo/);
  rival.bot.chat('/queue sumo');
  await admin.waitFor(/Hajime!/, mark.admin, 8000);
  // Walk backwards off the ring.
  admin.bot.setControlState('back', true);
  const decided = await admin.waitFor(/Yame!/, mark.admin, 8000);
  admin.bot.clearControlStates();
  check('sumo: falling off the ring ends the match', !!decided);
  check('sumo: the one who fell loses', !!(await admin.waitFor(/Defeat/, mark.admin, 3000))
      && !!(await rival.waitFor(/Victory/, mark.rival, 3000)));
  await backInLobby(admin);
  await backInLobby(rival);

  // Best of three: rounds with a restored arena in between.
  await admin.command('kumite kit rule sumo rounds 3', /rounds → 3/);
  const round = { admin: admin.mark(), rival: rival.mark() };
  await admin.command('queue sumo', /Searching Sumo/);
  rival.bot.chat('/queue sumo');
  for (let i = 1; i <= 2; i++) {
    await admin.waitFor(new RegExp(`Round ${i}`), round.admin, 15000);
    const hajime = admin.mark();
    await admin.waitFor(/Hajime!/, hajime, 8000);
    admin.bot.setControlState('back', true);
    await sleep(2500);
    admin.bot.clearControlStates();
  }
  check('best of 3: round 1 goes to the rival', !!(await rival.waitFor(/wins round 1 · 0–1/, round.rival, 3000)));
  check('best of 3: match ends 0–2', !!(await rival.waitFor(/Victory.*· 0–2/s, round.rival, 8000)));
  await admin.command('kumite kit rule sumo rounds 1', /rounds → 1/);
  await backInLobby(admin);
  await backInLobby(rival);
}

async function duelQuit() {
  const mark = rival.mark();
  await admin.command('duel KumiteRival classic', /Challenged KumiteRival/);
  check('duel request arrives with buttons', !!(await rival.waitFor(/KumiteBot challenges you to Classic!\n\[Accept\] \[Deny\]/, mark)));
  rival.bot.chat('/duel accept KumiteBot');
  await rival.waitFor(/Hajime!/, mark, 10000);
  await admin.quit();
  check('disconnect: the other player wins by forfeit', !!(await rival.waitFor(/Victory \(forfeit\)/, mark, 5000)));
  check('disconnect: winner back in the lobby', await backInLobby(rival));
  await admin.connect();
  check('rejoin: back in the lobby with only the lobby hotbar', await backInLobby(admin));
}

async function leaveCountsAsLoss() {
  const mark = { admin: admin.mark(), rival: rival.mark() };
  await rival.command('duel KumiteBot classic', /Challenged KumiteBot/);
  await admin.waitFor(/challenges you/, mark.admin);
  admin.bot.chat('/duel accept KumiteRival');
  await rival.waitFor(/^3$/, mark.rival, 8000);
  const left = await rival.command('leave', /You left the match – it counts as a loss/);
  check('/leave during the countdown: counts as a loss', !!left);
  check('/leave: the other player wins by forfeit', !!(await admin.waitFor(/Victory \(forfeit\)/, mark.admin, 5000)));
  check('/leave: player is sent to the lobby at once', await backInLobby(rival, 3000));

  // Rematch: both click the button after the match; the second click starts it.
  const adminRematch = admin.clickCommand(/\/duel KumiteRival classic/, 0);
  await backInLobby(admin);
  const rematch = { admin: admin.mark(), rival: rival.mark() };
  admin.bot.chat(adminRematch ?? '/duel KumiteRival classic');
  await rival.waitFor(/challenges you/, rematch.rival);
  rival.bot.chat('/duel KumiteBot classic');
  check('rematch: both clicking starts the match', !!(await admin.waitFor(/Opponent found: KumiteRival/, rematch.admin, 5000)));
  await admin.waitFor(/Hajime!/, rematch.admin, 8000);
  await admin.command('leave', /counts as a loss/);
  await backInLobby(admin);
  await backInLobby(rival);
}

async function denyAndExpire() {
  const mark = admin.mark();
  await admin.command('duel KumiteRival sumo', /Challenged KumiteRival/);
  await rival.command('duel deny KumiteBot', /declined/);
  check('deny: the challenger is told', !!(await admin.waitFor(/KumiteRival declined your challenge/, mark)));
  await admin.command('duel KumiteRival sumo', /Challenged KumiteRival/);
  check('expire: the challenger is told', !!(await admin.waitFor(/Your challenge to KumiteRival expired/, mark, 9000)));
  check('expired request can not be accepted', !!(await rival.command('duel accept KumiteBot', /No open challenge/)));
}

async function timeoutAndSpectate() {
  await admin.command('kumite kit rule classic max-duration 10s', /max-duration → 10s/);
  const mark = { admin: admin.mark(), rival: rival.mark(), watcher: watcher.mark() };
  await admin.command('duel KumiteRival classic', /Challenged/);
  await rival.waitFor(/challenges you/, mark.rival);
  rival.bot.chat('/duel accept KumiteBot');
  await admin.waitFor(/Hajime!/, mark.admin, 8000);

  const watching = await watcher.command('spectate KumiteBot', /Watching KumiteBot/);
  check('/spectate starts watching', !!watching);
  await waitUntil(() => watcher.inArena(), 3000);
  check('spectator is in spectator mode in the arena', watcher.bot.game.gameMode === 'spectator' && watcher.inArena());
  await sleep(1000);
  check('fighters can not see the spectator', !admin.bot.players.KumiteWatch?.entity);

  check('max duration: the match is a draw', !!(await admin.waitFor(/Draw \(time is up\)/, mark.admin, 15000)));
  check('spectator sees the end', !!(await watcher.waitFor(/Yame!/, mark.watcher, 3000)));
  check('spectator returns to the lobby', await backInLobby(watcher));
  await admin.command('kumite kit rule classic max-duration 10m', /max-duration → 10m/);
  await backInLobby(admin);
  await backInLobby(rival);
}

async function poolIsClean() {
  await sleep(1500);
  const header = await admin.command('kumite arena pool', /Instances (\d+)\/\d+ · (\d+) ready · (\d+) busy/);
  check('every arena instance was reset (none busy)', !!header && header[3] === '0', header ? header[0] : '');
}

/** Stops the server while a match runs: it must be aborted (and recorded), nobody may be left in the arena. */
async function stopDuringMatch() {
  const mark = admin.mark();
  await admin.command('queue classic', /Searching Classic/);
  rival.bot.chat('/queue classic');
  check('a match is running when the server stops', !!(await admin.waitFor(/Hajime!/, mark, 8000)));
  const ended = new Promise((resolve) => rival.bot.once('end', resolve));
  admin.bot.chat('/stop');
  await Promise.race([ended, sleep(30000)]);
  console.log('  server stopped – check the log and the database for the aborted match');
}

/** After a restart: everyone who was in the stopped match joins into the lobby. */
async function afterRestart() {
  check('after restart: fighter joins into the lobby', await backInLobby(admin));
  check('after restart: opponent joins into the lobby', await backInLobby(rival));
}

async function main() {
  const restarted = process.argv.includes('--after-restart');
  await admin.connect();
  await rival.connect();
  if (!restarted) {
    await watcher.connect();
  }
  const steps = restarted ? [afterRestart] : [premadeContent, queueMenu, queueFight, sumo, duelQuit,
    leaveCountsAsLoss, denyAndExpire, timeoutAndSpectate, poolIsClean, stopDuringMatch];
  for (const step of steps) {
    const lost = [admin, rival].find((player) => !player.connected);
    if (lost) {
      check(`${lost.name} is still connected before ${step.name}`, false);
      break;
    }
    console.log(`── ${step.name}`);
    try {
      await step();
    } catch (error) {
      check(`${step.name} crashed`, false, error.stack);
    }
  }
  const failed = results.filter((result) => !result.ok);
  console.log(`\n${results.length - failed.length}/${results.length} checks passed`);
  process.exit(failed.length === 0 ? 0 : 1);
}

main();
