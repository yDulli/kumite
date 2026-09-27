// M6 acceptance scenario for Kumite: practice bots (menu, command, losing and winning against a bot, disconnect,
// party and kit checks), chat format, join/quit/first-join messages, the welcome, and the lobby extras (always day,
// no rain, no mobs, no chests/armor stands/pickups, double jump).
//
// Run against a LOCAL test server only (online-mode=false, "KumiteBot" as operator, difficulty peaceful,
// theme.small-caps: false, max-players >= 3). See tools/bot/README.md. Never point this at a public server.
//
//   KUMITE_PLUGIN_DIR=<server>/plugins/Kumite node m6-acceptance.mjs
//
// Environment: KUMITE_HOST (localhost), KUMITE_PORT (25565), KUMITE_VERSION (1.21.4),
//              KUMITE_PLUGIN_DIR (needed for the fight the player wins: adds a harmless "dummy" difficulty)

import fs from 'node:fs';
import path from 'node:path';
import mineflayer from 'mineflayer';

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const results = [];
const version = process.env.KUMITE_VERSION ?? '1.21.4';
// 1.21.11 renamed the game rules.
const newGameRules = /^(26\.|1\.21\.1[1-9])/.test(version);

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

function itemName(item) {
  if (!item) return '';
  return item.customName ? plainText(safeJson(item.customName)) : item.name;
}

function itemText(item) {
  if (!item) return '';
  const lore = (item.customLore ?? []).map((line) => plainText(safeJson(line)));
  return [itemName(item), ...lore].join('\n');
}

class Player {
  constructor(name) {
    this.name = name;
    this.lines = [];
    this.raw = [];
    this.flags = 0;
    this.objectives = new Map();
    this.display = {};
    this.scores = new Map();
  }

  async connect() {
    this.objectives.clear();
    this.display = {};
    this.scores.clear();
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
    bot.on('message', (message) => {
      // Paper sends formatted chat as "unsigned content" – that is what clients show.
      const shown = message.unsigned ?? message;
      this.raw.push(JSON.stringify(shown.json));
      log('chat', shown.toString());
    });
    const client = bot._client;
    client.on('action_bar', (packet) => log('bar', plainText(packet.text)));
    client.on('set_title_text', (packet) => log('title', plainText(packet.text)));
    client.on('set_title_subtitle', (packet) => log('subtitle', plainText(packet.text)));
    client.on('abilities', (packet) => { this.flags = packet.flags; });
    this.hurt = [];
    client.on('damage_event', (packet) => {
      if (packet.entityId === bot.entity?.id) this.hurt.push(Date.now());
    });
    client.on('entity_velocity', (packet) => {
      if (packet.entityId !== bot.entity?.id) return;
      // Before 1.21.9 the velocity is sent in 1/8000 blocks per tick (Mineflayer converts only that format).
      const y = newGameRules ? packet.velocity.y : packet.velocity.y / 8000;
      this.launch = Math.max(this.launch ?? 0, y);
    });
    client.on('scoreboard_objective', (packet) => {
      if (packet.action !== 1) {
        this.objectives.set(packet.name, plainText(packet.displayText));
        return;
      }
      this.objectives.delete(packet.name);
      for (const [key, score] of this.scores) {
        if (score.objective === packet.name) this.scores.delete(key);
      }
    });
    client.on('scoreboard_display_objective', (packet) => { this.display[packet.position] = packet.name; });
    client.on('scoreboard_score', (packet) => {
      this.scores.set(`${packet.scoreName}/${packet.itemName}`, { objective: packet.scoreName, value: packet.value,
        text: packet.display_name ? plainText(packet.display_name) : packet.itemName });
    });
    bot.on('kicked', (reason) => console.log(`  [${this.name}] kicked: ${JSON.stringify(reason)}`));
    bot.on('error', (error) => console.log(`  [${this.name}] error: ${error.message}`));
    await new Promise((resolve) => bot.once('spawn', resolve));
    await sleep(1500);
  }

  async disconnect() {
    const ended = new Promise((resolve) => this.bot.once('end', resolve));
    this.bot.quit();
    await Promise.race([ended, sleep(3000)]);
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

  since(from) {
    return this.lines.slice(from);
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

  async openWindow(command) {
    const opened = this.nextWindow();
    this.bot.chat(`/${command}`);
    return opened;
  }

  nextWindow(timeout = 5000) {
    return Promise.race([new Promise((resolve) => this.bot.once('windowOpen', resolve)), sleep(timeout).then(() => null)]);
  }

  async use(slot) {
    this.bot.setQuickBarSlot(slot);
    await sleep(150);
    this.bot.activateItem();
    await sleep(100);
    this.bot.deactivateItem();
  }

  async click(slot) {
    const opened = this.nextWindow(1500);
    await this.bot.clickWindow(slot, 0, 0);
    return opened;
  }

  sidebar() {
    const name = this.display[1];
    if (!name || !this.objectives.has(name)) return [];
    return [...this.scores.values()].filter((score) => score.objective === name)
        .sort((a, b) => b.value - a.value).map((score) => score.text);
  }

  inLobby() {
    const position = this.bot.entity.position;
    return Math.abs(position.x) < 100 && Math.abs(position.z) < 100 && position.y > -61
        && this.bot.game.gameMode === 'adventure';
  }

  /** The practice bot this player sees (a zombie before 1.21.9, a mannequin after). */
  practiceBot() {
    return Object.values(this.bot.entities).find((entity) => (entity.name === 'zombie' || entity.name === 'mannequin')
        && entity.position.distanceTo(this.bot.entity.position) < 40);
  }
}

function entityName(entity) {
  return entity ? entity.metadata.filter((value) => value && typeof value === 'object')
      .map((value) => plainText(value)).join(' ') : '';
}

async function waitUntil(condition, timeout = 10000) {
  const end = Date.now() + timeout;
  while (Date.now() < end) {
    if (condition()) return true;
    await sleep(50);
  }
  return false;
}

const admin = new Player('KumiteBot');
const rival = new Player('KumiteRival');
const newbie = new Player(`KumiteNew${String(Math.floor(Math.random() * 10000)).padStart(4, '0')}`);

/** Whether the server still has a practice bot entity anywhere (every bot carries the tag kumite_bot). */
async function botEntitiesLeft() {
  const answer = await admin.command('execute if entity @e[tag=kumite_bot]', /Test (passed|failed)/, 3000);
  return answer ? answer[1] === 'passed' : null;
}

/** Asks until no bot is left (the match ends after matches.end-delay). */
async function botsGone(timeout = 8000) {
  const end = Date.now() + timeout;
  while (Date.now() < end) {
    if ((await botEntitiesLeft()) === false) return true;
    await sleep(1000);
  }
  return false;
}

// ─── Scenarios ──────────────────────────────────────────────────────────────

async function joinAndChat() {
  await admin.connect();
  let mark = admin.mark();
  const welcomed = rival.mark();
  await rival.connect();
  // On a fresh server the rival is new, too.
  check('join message', !!(await admin.waitFor(/^\[\+\] KumiteRival$|KumiteRival is new here/, mark, 3000)));
  check('no vanilla join message', !admin.since(mark).some((line) => /joined the game/.test(line)));
  check('welcome title', !!(await rival.waitFor(/^Kumite$/, welcomed, 4000)));
  check('welcome message with tips', !!(await rival.waitFor(/Welcome, KumiteRival!.*\/bot practice against a bot/s,
      welcomed, 4000)));

  mark = admin.mark();
  await newbie.connect();
  check('first-join message', !!(await admin.waitFor(new RegExp(`${newbie.name} is new here – welcome!`), mark, 3000)));

  mark = admin.mark();
  rival.bot.chat('hello from the rival');
  // No LuckPerms on the test server: the rank placeholder shows nothing.
  check('chat format', !!(await admin.waitFor(/^KumiteRival » hello from the rival$/, mark, 3000)));

  mark = admin.mark();
  await newbie.disconnect();
  check('quit message', !!(await admin.waitFor(new RegExp(`^\\[-\\] ${newbie.name}$`), mark, 3000)));
  check('no vanilla quit message', !admin.since(mark).some((line) => /left the game/.test(line)));
}

async function lobbyWorld() {
  const time = admin.bot.time.timeOfDay;
  await sleep(2500);
  // Kumite sets noon at startup; an admin's /time set afterwards is kept, but the time stands still.
  check('the lobby stays day', time >= 0 && time <= 12000 && admin.bot.time.timeOfDay === time,
      `${time} → ${admin.bot.time.timeOfDay}`);
  const rules = newGameRules ? ['advance_time', 'advance_weather', 'spawn_mobs']
      : ['doDaylightCycle', 'doWeatherCycle', 'doMobSpawning'];
  for (const rule of rules) {
    check(`game rule ${rule} is off`, !!(await admin.command(`gamerule ${rule}`, /currently set to: false/, 3000)));
  }
  await admin.command('weather rain', /weather/i, 3000);
  await sleep(1500);
  check('no rain in the lobby', !admin.bot.isRaining);
}

async function botMenu() {
  const hotbar = [...Array(9).keys()].map((slot) => itemName(rival.bot.inventory.slots[36 + slot]));
  check('tidy lobby hotbar: fights left, party in the middle, own things right',
      /Unranked/.test(hotbar[0]) && /Ranked/.test(hotbar[1]) && /Bot fight/.test(hotbar[2]) && !hotbar[3]
      && /Party/.test(hotbar[4]) && !hotbar[5] && /Live/.test(hotbar[6]) && /Kit editor/.test(hotbar[7])
      && /Profile/.test(hotbar[8]),
      hotbar.map((name) => name.split(' ·')[0] || '-').join(' | '));
  const opened = rival.nextWindow();
  await rival.use(2);
  const menu = await opened;
  check('the bot item opens the difficulty menu', !!menu && /Bot fight/.test(plainText(safeJson(menu.title))),
      menu ? plainText(safeJson(menu.title)) : 'no window');
  if (!menu) return;
  const icons = menu.slots.slice(0, menu.inventoryStart).map((item, slot) => ({ slot, name: itemName(item) }));
  check('a big menu with the difficulties in the middle row', menu.inventoryStart === 54
      && ['Easy', 'Medium', 'Hard', 'Expert'].every((name, i) => icons[19 + 2 * i].name === name),
      `${menu.inventoryStart} slots`);
  check('tabs to the other play menus', /Unranked/.test(icons[46].name) && /Ranked/.test(icons[48].name)
      && /2v2/.test(icons[50].name) && /Bot fight/.test(icons[52].name)
      && /Open/.test(itemText(menu.slots[52])) && /to switch/.test(itemText(menu.slots[46])));
  const easy = icons.find((icon) => /^Easy$/.test(icon.name));
  check('four difficulties', ['Easy', 'Medium', 'Hard', 'Expert'].every((name) => icons.some((icon) => icon.name === name)),
      icons.filter((icon) => icon.name && !/glass/.test(icon.name)).map((icon) => icon.name).join(', '));
  const kitMenu = easy ? await rival.click(easy.slot) : null;
  check('the difficulty opens the kit menu', !!kitMenu && /Easy » choose a kit/.test(plainText(safeJson(kitMenu.title))));
  if (!kitMenu) return;
  const kits = kitMenu.slots.slice(0, kitMenu.inventoryStart).map((item, slot) => ({ slot, name: itemName(item) }))
      .filter((icon) => ['NoDebuff', 'Debuff', 'Gapple', 'Classic', 'Sumo', 'BuildUHC', 'Archer', 'Boxing', 'Soup', 'Axe',
        'Mace', 'Crystal', 'Spleef', 'Vanilla'].includes(icon.name));
  check('only the kits bots can fight in', kits.length === 10 && !kits.some((icon) => ['Archer', 'Crystal', 'Spleef', 'Mace']
      .includes(icon.name)), kits.map((icon) => icon.name).join(', '));
  check('ten kits: a full middle row, three centered below', kits.map((icon) => icon.slot).join(',')
      === '19,20,21,22,23,24,25,30,31,32', kits.map((icon) => icon.slot).join(','));
  const sumo = kits.find((icon) => icon.name === 'Sumo');
  const mark = rival.mark();
  await rival.click(sumo.slot);
  check('bot fight found', !!(await rival.waitFor(/Bot fight · Bot Easy · Sumo/, mark, 8000)));
  check('countdown and Hajime', !!(await rival.waitFor(/Hajime!/, mark, 15000)));
  const body = rival.practiceBot();
  check('the bot stands in the arena with its name', !!body && /Bot · Easy/.test(entityName(body)),
      body ? `${body.name}: ${entityName(body)}` : 'none');
  check('the sidebar shows the bot as opponent', rival.sidebar().some((line) => /Bot Easy/.test(line)),
      rival.sidebar().join(' | '));
  // The easy bot walks up; then the player steps off the Sumo platform.
  const start = body ? body.position.distanceTo(rival.bot.entity.position) : 0;
  await sleep(2500);
  const now = rival.practiceBot();
  check('the bot walks towards the player', !!now && now.position.distanceTo(rival.bot.entity.position) < start - 0.5,
      `${start.toFixed(1)} → ${now ? now.position.distanceTo(rival.bot.entity.position).toFixed(1) : '-'}`);
  rival.bot.setControlState('back', true);
  const ended = await rival.waitFor(/^(Victory|Defeat)$/, mark, 15000);
  rival.bot.clearControlStates();
  check('falling off loses the Sumo fight', ended && ended[1] === 'Defeat');
  check('summary with the bot', !!(await rival.waitFor(/Defeat · Sumo[\s\S]*Bot Easy/, mark, 5000)));
  check('back in the lobby', await waitUntil(() => rival.inLobby(), 12000));
  check('the bot is gone after the match', (await botEntitiesLeft()) === false);
}

async function playTabs() {
  // Just back from the Sumo fight: the lobby reset closes open menus, so wait for it first.
  await sleep(1500);
  const bot = await rival.openWindow('bot');
  const unranked = bot ? await rival.click(46) : null;
  check('the unranked tab opens the unranked menu', !!unranked && /Unranked/.test(plainText(safeJson(unranked.title)))
      && /Open/.test(itemText(unranked.slots[46])), unranked ? plainText(safeJson(unranked.title)) : 'no window');
  const duo = unranked ? await rival.click(50) : null;
  check('the 2v2 tab opens the 2v2 menu', !!duo && /2v2/.test(plainText(safeJson(duo.title))));
  if (duo) rival.bot.closeWindow(duo);
  await sleep(300);
}

async function botWins() {
  const mark = rival.mark();
  check('/bot nodebuff expert', !!(await rival.command('bot nodebuff expert', /Bot fight · Bot Expert · NoDebuff/, 8000)));
  await rival.waitFor(/Hajime!/, mark, 15000);
  const started = Date.now();
  rival.hurt = [];
  const ended = await rival.waitFor(/^(Victory|Defeat)$/, mark, 60000);
  check('the expert bot beats a player who does nothing', ended && ended[1] === 'Defeat',
      ended ? `${((Date.now() - started) / 1000).toFixed(1)} s` : 'no end');
  // A diamond sword charges in 12.5 ticks (0.625 s): the expert waits for full hits, so hits come no faster.
  const gaps = rival.hurt.slice(1).map((time, i) => time - rival.hurt[i]).sort((a, b) => a - b);
  const median = gaps.length ? gaps[Math.floor(gaps.length / 2)] : 0;
  check('the bot waits for its attack cooldown', gaps.length >= 5 && median >= 580,
      `${rival.hurt.length} hits, median gap ${median} ms, shortest ${gaps[0] ?? '-'} ms`);
  await rival.waitFor(/\[Rematch\]/, mark, 5000);
  check('rematch button starts the same bot fight', rival.raw.slice(-10).some((json) => json.includes('/bot nodebuff expert')));
  check('no rating for bot fights', !rival.since(mark).some((line) => /Rating|Placement/.test(line)));
  if (process.env.KUMITE_WEB) {
    // Bot fights are not stored, so they have no match page to link to.
    check('no match link after a bot fight', !rival.since(mark).some((line) => /\/match\//.test(line)));
  }
  await waitUntil(() => rival.inLobby(), 12000);
}

async function playerWins() {
  const dir = process.env.KUMITE_PLUGIN_DIR;
  if (!dir) {
    console.log('  (KUMITE_PLUGIN_DIR not set – skipping the fight the player wins)');
    return;
  }
  const file = path.join(dir, 'config.yml');
  const original = fs.readFileSync(file, 'utf8');
  const patched = original.replace(/(\n {2}difficulties:\n)/,
      '$1    dummy: { reach: 0.5, charge: 1, accuracy: 0, speed: 0.05, strafe: 0, heal-at: 0, damage: 0 }\n');
  try {
    fs.writeFileSync(file, patched);
    await admin.command('kumite reload', /reloaded/i, 10000);
    const mark = rival.mark();
    check('/bot nodebuff dummy', !!(await rival.command('bot nodebuff dummy', /Bot fight · Bot dummy/, 8000)));
    await rival.waitFor(/Hajime!/, mark, 15000);
    rival.bot.setQuickBarSlot(0);
    let hits = 0;
    const end = Date.now() + 60000;
    while (Date.now() < end && !rival.since(mark).some((line) => /^(Victory|Defeat)$/.test(line))) {
      const body = rival.practiceBot();
      if (body) {
        await rival.bot.lookAt(body.position.offset(0, 1.5, 0), true);
        const distance = body.position.distanceTo(rival.bot.entity.position);
        rival.bot.setControlState('forward', distance > 2.2);
        if (distance < 3) {
          rival.bot.attack(body);
          hits++;
        }
      }
      await sleep(650);
    }
    rival.bot.clearControlStates();
    const ended = await rival.waitFor(/^(Victory|Defeat)$/, mark, 1000);
    check('the player beats the bot', ended && ended[1] === 'Victory', `${hits} swings`);
    check('the summary counts the player\'s hits', !!(await rival.waitFor(/KumiteRival ❤[\s\S]*Hits [1-9]/, mark, 5000)));
    await waitUntil(() => rival.inLobby(), 12000);
    check('no bot left after winning', (await botEntitiesLeft()) === false);
  } finally {
    fs.writeFileSync(file, original);
    await admin.command('kumite reload', /reloaded/i, 10000);
  }
}

async function botRules() {
  check('unknown difficulty', !!(await rival.command('bot nodebuff nope', /Unknown difficulty nope/, 3000)));
  check('kit without bots', !!(await rival.command('bot archer easy', /Archer can't be played against bots/, 3000)));
  await admin.command('party create', /Party created/, 3000);
  check('no bot fights in a party', !!(await admin.command('bot nodebuff easy', /You are in a party/, 3000)));
  await admin.command('party leave', null);
  await admin.command('party disband', null);

  const mark = rival.mark();
  await rival.command('bot nodebuff easy', /Bot fight/, 8000);
  await rival.waitFor(/Hajime!/, mark, 15000);
  await sleep(1000);
  await rival.disconnect();
  check('a disconnect ends the bot fight and removes the bot', await botsGone());
  await rival.connect();
  check('back in the lobby after reconnecting', await waitUntil(() => rival.inLobby(), 8000));
}

/** The match link of the chat summary leads to the real page (needs web.enabled and KUMITE_WEB=<public-url>). */
async function webPages() {
  const web = process.env.KUMITE_WEB;
  if (!web) {
    console.log('  (KUMITE_WEB not set – skipping the web pages)');
    return;
  }
  const mark = rival.mark();
  await admin.command('duel KumiteRival sumo', /Challenged KumiteRival/, 3000);
  await rival.waitFor(/challenges you/, mark, 3000);
  await rival.command('duel accept KumiteBot');
  await rival.waitFor(/Hajime!/, mark, 15000);
  rival.bot.setControlState('back', true);
  await rival.waitFor(/^(Victory|Defeat)$/, mark, 15000);
  rival.bot.clearControlStates();
  const link = await rival.waitFor(/\[Match page\] (\S+\/match\/([0-9A-Z]{26}))/, mark, 5000);
  check('the summary links to the match page', !!link, link?.[1]);
  await waitUntil(() => rival.inLobby() && admin.inLobby(), 12000);
  if (!link) return;
  const page = await fetch(link[1]);
  const html = await page.text();
  check('the link opens the match page', page.status === 200 && html.includes('<div id="root">')
      && /og:title" content="[^"]*KumiteBot[^"]*KumiteRival|og:title" content="[^"]*KumiteRival[^"]*KumiteBot/.test(html),
      `${page.status} ${html.match(/<title>(.*?)<\/title>/)?.[1]}`);
  const match = await (await fetch(`${web}/api/matches/${link[2]}`)).json();
  const names = match.teams.flat().map((player) => player.name).sort().join(', ');
  check('the page data has both players and the winner', names === 'KumiteBot, KumiteRival'
      && match.teams.flat().filter((player) => player.winner).map((player) => player.name).join() === 'KumiteBot',
      names);
  const image = await fetch(`${web}/og/match/${link[2]}.png`);
  check('the preview image exists', image.status === 200 && image.headers.get('content-type') === 'image/png');
  const profile = await fetch(`${web}/api/players/KumiteRival`);
  const history = profile.ok ? (await profile.json()).history : [];
  check('the match shows in the profile', history.some((item) => item.matchId === link[2]));
}

async function lobbyProtection() {
  const at = rival.bot.entity.position.floored();
  // Empty hands: hotbar items would open their menu instead of the block.
  await admin.command('clear KumiteRival', null);
  await admin.command(`setblock ${at.x + 2} ${at.y} ${at.z} chest`, null);
  await sleep(500);
  const chest = rival.bot.blockAt(at.offset(2, 0, 0));
  const opened = rival.nextWindow(2000);
  if (chest) {
    await rival.bot.lookAt(chest.position.offset(0.5, 0.5, 0.5), true);
    await rival.bot.activateBlock(chest).catch(() => {});
  }
  check('chests stay closed in the lobby', !!chest && chest.name === 'chest' && (await opened) === null);
  await admin.command(`setblock ${at.x + 2} ${at.y} ${at.z} air`, null);

  await admin.command(`summon armor_stand ${at.x + 0.5} ${at.y} ${at.z + 2.5} {Tags:["m6"]}`, null);
  await sleep(800);
  const stand = Object.values(rival.bot.entities).find((entity) => entity.name === 'armor_stand'
      && entity.position.distanceTo(rival.bot.entity.position) < 4);
  if (stand) {
    await rival.bot.lookAt(stand.position.offset(0, 1, 0), true);
    for (let i = 0; i < 3; i++) {
      rival.bot.attack(stand);
      await sleep(300);
    }
    await sleep(800);
  }
  check('armor stands can\'t be broken', !!stand && !!rival.bot.entities[stand.id]);
  await admin.command('kill @e[type=armor_stand,tag=m6]', null);

  await admin.command(`summon item ${at.x + 0.5} ${at.y + 0.5} ${at.z + 0.5} {Item:{id:"minecraft:diamond",count:1},Tags:["m6"]}`, null);
  await sleep(2500);
  check('no picking up items', !rival.bot.inventory.items().some((item) => item.name === 'diamond'));
  await admin.command('kill @e[type=item,tag=m6]', null);

  // Double jump: allowed to "fly" on the ground, the flight request becomes a jump.
  rival.bot.setControlState('jump', true);
  await sleep(200);
  rival.bot.setControlState('jump', false);
  check('double jump is ready on the ground', await waitUntil(() => (rival.flags & 4) !== 0, 3000), `flags ${rival.flags}`);
  await sleep(1000);
  const ground = rival.bot.entity.position.y;
  rival.launch = 0;
  rival.bot.setControlState('jump', true);
  await sleep(150);
  rival.bot._client.write('abilities', { flags: 2 });
  rival.bot.setControlState('jump', false);
  let top = ground;
  const end = Date.now() + 1500;
  while (Date.now() < end) {
    top = Math.max(top, rival.bot.entity.position.y);
    await sleep(25);
  }
  // Mineflayer applies the velocity only before 1.21.9: there it must lift the bot, later the server's packet counts.
  check('double jump launches the player', rival.launch > 0.8 && (newGameRules || top - ground > 1.8),
      `${(top - ground).toFixed(2)} blocks, velocity ${rival.launch.toFixed(2)}`);
  check('no flying after the double jump', (rival.flags & 2) === 0);
  await sleep(1500);
}

async function main() {
  const steps = [joinAndChat, lobbyWorld, botMenu, playTabs, botWins, playerWins, botRules, webPages, lobbyProtection];
  for (const step of steps) {
    console.log(`── ${step.name}`);
    try {
      await step();
    } catch (error) {
      check('step crashed', false, error.stack);
    }
  }
  await admin.command('weather clear', null);
  const failed = results.filter((result) => !result.ok);
  console.log(`\n${results.length - failed.length}/${results.length} checks passed`);
  process.exit(failed.length === 0 ? 0 : 1);
}

main();
