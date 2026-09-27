// M4 acceptance scenario for Kumite: hotbar, menus, settings, lobby protection, scoreboard, tab list, health below
// the name, kit room, armor trims and leaderboard holograms.
//
// Run against a LOCAL test server only (online-mode=false, "KumiteBot" as operator, difficulty peaceful, the M3 test
// overrides in ranked.yml). A fresh player ("KumiteNew" plus four digits) joins every run and must reach a ranked
// match with the hotbar and menus alone. See tools/bot/README.md. Never point this at a public server.
//
//   node m4-acceptance.mjs
//
// Environment: KUMITE_HOST (localhost), KUMITE_PORT (25565), KUMITE_VERSION (1.21.4), KUMITE_PLUGIN_DIR (optional:
// the server's plugins/Kumite folder – then the scenario also changes menus.yml, reloads and checks the result)

import { readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import mineflayer from 'mineflayer';

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const results = [];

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

/** Item name and lore as plain text. */
function itemText(item) {
  if (!item) return '';
  const name = item.customName ? plainText(safeJson(item.customName)) : item.name;
  const lore = (item.customLore ?? []).map((line) => plainText(safeJson(line)));
  return [name, ...lore].join('\n');
}

class Player {
  constructor(name) {
    this.name = name;
    this.lines = [];
    this.objectives = new Map();
    this.display = {};
    this.scores = new Map();
    this.tablist = '';
  }

  async connect() {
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
    bot.on('message', (message) => log('chat', message.toString()));
    const client = bot._client;
    client.on('action_bar', (packet) => log('bar', plainText(packet.text)));
    client.on('set_title_text', (packet) => log('title', plainText(packet.text)));
    client.on('set_title_subtitle', (packet) => log('subtitle', plainText(packet.text)));
    // The scoreboard as the client sees it (raw packets: lines are score entries with a display name).
    client.on('scoreboard_objective', (packet) => {
      if (packet.action !== 1) {
        this.objectives.set(packet.name, plainText(packet.displayText));
        return;
      }
      // Removing an objective also removes its scores and takes it off every display slot.
      this.objectives.delete(packet.name);
      for (const [key, score] of this.scores) {
        if (score.objective === packet.name) this.scores.delete(key);
      }
      for (const [slot, name] of Object.entries(this.display)) {
        if (name === packet.name) delete this.display[slot];
      }
    });
    client.on('scoreboard_display_objective', (packet) => { this.display[packet.position] = packet.name; });
    client.on('scoreboard_score', (packet) => {
      this.scores.set(`${packet.scoreName}/${packet.itemName}`, { objective: packet.scoreName, value: packet.value,
        text: packet.display_name ? plainText(packet.display_name) : packet.itemName });
    });
    client.on('reset_score', (packet) => {
      for (const [key, score] of this.scores) {
        if (key.endsWith(`/${packet.entity_name}`) && (!packet.objective_name || score.objective === packet.objective_name)) {
          this.scores.delete(key);
        }
      }
    });
    client.on('playerlist_header', (packet) => { this.tablist = `${plainText(packet.header)}\n${plainText(packet.footer)}`; });
    bot.on('kicked', (reason) => console.log(`  [${this.name}] kicked: ${JSON.stringify(reason)}`));
    bot.on('error', (error) => console.log(`  [${this.name}] error: ${error.message}`));
    await new Promise((resolve) => bot.once('spawn', resolve));
    this.spawnedAt = Date.now();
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

  /** Right-clicks the item in a hotbar slot. */
  async use(slot) {
    this.bot.setQuickBarSlot(slot);
    await sleep(150);
    this.bot.activateItem();
    await sleep(100);
    this.bot.deactivateItem();
  }

  /** Clicks a slot of the open window; resolves with the window that opens because of it, if any. */
  async click(window, slot, mode = 0, button = 0) {
    const opened = this.nextWindow(1500);
    await this.bot.clickWindow(slot, button, mode);
    return opened;
  }

  hotbar(slot) {
    return this.bot.inventory.slots[36 + slot];
  }

  sidebar() {
    const name = this.display[1];
    if (!name || !this.objectives.has(name)) return [];
    return [...this.scores.values()].filter((score) => score.objective === name)
        .sort((a, b) => b.value - a.value).map((score) => score.text);
  }

  inLobby() {
    const position = this.bot.entity.position;
    return Math.abs(position.x) < 100 && Math.abs(position.z) < 100 && position.y > -60
        && this.bot.game.gameMode === 'adventure';
  }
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

/** A player who has never seen Kumite: hotbar → ranked menu → kit, and the rival queues too. */
async function firstRankedMatch() {
  const names = [0, 1, 2, 3, 4, 5, 6, 7, 8].map((slot) => itemText(newbie.hotbar(slot)).split('\n')[0]);
  check('new player gets the lobby hotbar', names.join(',') === 'Unranked · right-click,Ranked · right-click,'
      + 'Bot fight · right-click,,Party · right-click,,Live matches · right-click,Kit editor · right-click,Profile · right-click',
      names.join(', '));
  const opened = newbie.nextWindow();
  await newbie.use(1);
  const menu = await opened;
  const title = menu ? plainText(safeJson(menu.title)) : '';
  check('the ranked hotbar item opens the ranked menu', /Ranked/.test(title), title);
  const sumo = menu?.containerItems().find((item) => itemText(item).startsWith('Sumo'));
  check('the ranked menu explains the kit (placements)', !!sumo && /Placement 0\/5/.test(itemText(sumo)),
      itemText(sumo).replace(/\n/g, ' | '));
  const mark = newbie.mark();
  if (sumo) await newbie.click(menu, sumo.slot);
  check('clicking the kit starts the search', !!(await newbie.waitFor(/Searching Ranked Sumo/, mark, 5000)));
  await sleep(500);
  check('queue hotbar: leave item', /Leave the queue/.test(itemText(newbie.hotbar(8))), itemText(newbie.hotbar(8)));
  check('queue sidebar', newbie.sidebar().some((line) => /Searching Sumo/.test(line)), newbie.sidebar().join(' | '));

  const leaveMark = newbie.mark();
  await newbie.use(8);
  check('the leave item leaves the queue', !!(await newbie.waitFor(/Left the queue/, leaveMark, 5000)));
  await sleep(300);
  check('back to the lobby hotbar', /Ranked/.test(itemText(newbie.hotbar(1))));

  const again = newbie.nextWindow();
  await newbie.use(1);
  const menu2 = await again;
  const sumo2 = menu2?.containerItems().find((item) => itemText(item).startsWith('Sumo'));
  const matchMark = { newbie: newbie.mark(), admin: admin.mark() };
  if (sumo2) await newbie.click(menu2, sumo2.slot);
  rival.bot.chat('/ranked sumo');
  const found = await newbie.waitFor(/Opponent found: KumiteRival/, matchMark.newbie, 10000);
  const seconds = (Date.now() - newbie.spawnedAt) / 1000;
  check('new player reaches a ranked match via hotbar and menu in under 30 s', !!found && seconds < 30,
      `${seconds.toFixed(1)} s after joining, 2 clicks`);
  await newbie.waitFor(/Hajime!/, matchMark.newbie, 8000);
  await sleep(1200);
  const lines = newbie.sidebar();
  check('match sidebar: opponent, pings, hits, combo, time', lines.some((line) => /Opponent: KumiteRival/.test(line))
      && lines.some((line) => /Ping: \d+ vs \d+/.test(line)) && lines.some((line) => /Hits: 0/.test(line))
      && lines.some((line) => /Combo: 0/.test(line)) && lines.some((line) => /Time: 0:0\d/.test(line)), lines.join(' | '));
  check('no potion line in a kit without potions', !lines.some((line) => /Potions/.test(line)));
  check('health below the name during the match', newbie.display[2] === 'kumite_health', String(newbie.display[2]));
  const health = newbie.scores.get('kumite_health/KumiteRival');
  check("the opponent's health is shown right away", health?.value === 20, JSON.stringify(health));
  newbie.bot.setControlState('back', true);
  await newbie.waitFor(/Yame!/, matchMark.newbie, 10000);
  newbie.bot.clearControlStates();
  await waitUntil(() => newbie.inLobby() && rival.inLobby(), 8000);
  await sleep(1000);
  check('after the match: lobby hotbar again', /Ranked/.test(itemText(newbie.hotbar(1))));
  check('after the match: no health below the name', !newbie.display[2], String(newbie.display[2]));
}

async function lobbyAndTablist() {
  check('tab list header and footer', /KUMITE/.test(newbie.tablist) && /Online \d+/.test(newbie.tablist),
      newbie.tablist.replace(/\n/g, ' | '));
  check('lobby sidebar', newbie.sidebar().some((line) => /Online: \d+/.test(line)), newbie.sidebar().join(' | '));

  const before = itemText(newbie.hotbar(0));
  newbie.bot.setQuickBarSlot(0);
  newbie.bot.tossStack(newbie.hotbar(0)).catch(() => {});
  await sleep(800);
  check('hotbar items cannot be dropped', itemText(newbie.hotbar(0)) === before);

  await admin.command(`execute as ${newbie.name} at @s run tp @s ~ ~15 ~`);
  await sleep(3500);
  check('no fall damage in the lobby', newbie.bot.health === 20, `health ${newbie.bot.health}`);
  await admin.command(`execute as ${newbie.name} at @s run tp @s ~ -75 ~`);
  const rescued = await waitUntil(() => newbie.bot.entity.position.y > -61
      && newbie.bot.entity.position.distanceTo(admin.bot.entity.position) < 60, 8000);
  check('falling into the void brings you back to the lobby', rescued, `y ${newbie.bot.entity.position.y.toFixed(1)}`);
}

async function settings() {
  const opened = newbie.nextWindow();
  await newbie.use(8);
  const profile = await opened;
  check('the profile item opens your stats with leaderboards and settings', !!profile
      && /Stats/.test(plainText(safeJson(profile.title))) && /Leaderboards/.test(itemText(profile.slots[48]))
      && /Settings/.test(itemText(profile.slots[50])), profile ? plainText(safeJson(profile.title)) : 'no window');
  if (!profile) return;
  const menu = await newbie.click(profile, 50);
  check('the profile opens /settings', !!menu && /Settings/.test(plainText(safeJson(menu.title))));
  if (!menu) return;
  check('settings show their state', /On · click to turn off/.test(itemText(menu.slots[23]))
      && /On/.test(itemText(menu.slots[32])) && menu.slots[32]?.name === 'lime_stained_glass_pane',
      itemText(menu.slots[23]).replace(/\n/g, ' | '));

  await newbie.click(menu, 23);
  const hidden = await waitUntil(() => newbie.sidebar().length === 0, 3000);
  check('scoreboard setting off hides the sidebar', hidden);
  check('the pane below turns red', menu.slots[32]?.name === 'red_stained_glass_pane', menu.slots[32]?.name);
  // The pane switches as well.
  await newbie.click(menu, 32);
  check('scoreboard setting on shows it again', await waitUntil(() => newbie.sidebar().length > 0, 3000));

  check('the rival is visible in the lobby', await waitUntil(() => !!newbie.bot.players.KumiteRival?.entity, 3000));
  await newbie.click(menu, 25);
  check('"players in the lobby" off hides the others', await waitUntil(() => !newbie.bot.players.KumiteRival?.entity, 3000));
  await newbie.click(menu, 25);
  check('and on shows them again', await waitUntil(() => !!newbie.bot.players.KumiteRival?.entity, 3000));
  newbie.bot.closeWindow(menu);

  const rivalMenu = await rival.openWindow('settings');
  await rival.click(rivalMenu, 19);
  await sleep(300);
  check('duel requests off: challenges are refused', !!(await admin.command('duel KumiteRival sumo',
      /KumiteRival doesn't accept duel requests/, 3000)));
  await rival.click(rivalMenu, 19);
  await rival.click(rivalMenu, 21);
  rival.bot.closeWindow(rivalMenu);

  const mark = rival.mark();
  const adminMark = admin.mark();
  await admin.command('duel KumiteRival sumo', /Challenged KumiteRival/);
  await rival.waitFor(/challenges you/, mark, 3000);
  await rival.command('duel accept KumiteBot');
  await admin.waitFor(/^3$/, adminMark, 8000);
  check('spectators off: the match can\'t be watched', !!(await newbie.command('spectate KumiteRival',
      /The match of KumiteRival can't be watched/, 3000)));
  await admin.command('leave', /counts as a loss|left/i, 3000);
  await waitUntil(() => admin.inLobby() && rival.inLobby(), 8000);

  const rivalMenu2 = await rival.openWindow('settings');
  await rival.click(rivalMenu2, 21);
  rival.bot.closeWindow(rivalMenu2);
  const mark2 = rival.mark();
  await admin.command('duel KumiteRival sumo', /Challenged KumiteRival/);
  await rival.waitFor(/challenges you/, mark2, 3000);
  await rival.command('duel accept KumiteBot');
  await sleep(2500);
  check('spectators on: watching works', !!(await newbie.command('spectate KumiteRival', /Watching KumiteRival/, 3000)));
  await sleep(1500);
  check('spectator sidebar', newbie.sidebar().some((line) => /Watching Sumo/.test(line)), newbie.sidebar().join(' | '));
  await newbie.command('leave');
  await admin.command('leave');
  await waitUntil(() => admin.inLobby() && rival.inLobby() && newbie.inLobby(), 8000);
}

async function kitRoomAndTrims() {
  await admin.command('clear');
  await admin.command('give KumiteBot ender_pearl 16');
  await admin.command('give KumiteBot water_bucket 1');
  await sleep(500);
  const saved = await admin.command('kumite kit room classic save', /Kit room of classic saved · (\d+) item/, 3000);
  check('/kumite kit room save takes the inventory (without hotbar items)', saved?.[1] === '2', saved?.[0]);
  await admin.command('kumite kit rule classic kit-room true', /kit-room/, 3000);
  await admin.command('clear');

  const editor = await newbie.openWindow('kiteditor classic');
  check('kit editor shows the kit room and trim buttons', !!editor && editor.slots[24]?.name === 'chest'
      && editor.slots[33]?.name === 'smithing_table', `${editor?.slots[24]?.name} ${editor?.slots[33]?.name}`);
  if (!editor) return;
  const room = await newbie.click(editor, 24);
  const pool = room ? room.containerItems().filter((item) => ['ender_pearl', 'water_bucket'].includes(item.name)) : [];
  check('the kit room shows the pool', pool.length === 2, pool.map((item) => item.name).join(', '));
  if (!room) return;
  const pearl = pool.find((item) => item.name === 'ender_pearl');
  let mark = newbie.mark();
  await newbie.click(room, pearl.slot);
  check('clicking a pool item adds it', !!(await newbie.waitFor(/Added to your inventory/, mark, 3000)));
  // The fishing rod (hotbar slot 2) onto the cursor, then into the trash.
  mark = newbie.mark();
  await newbie.click(room, 54 + 27 + 2);
  await newbie.click(room, 53);
  check('items put into the kit room are thrown away', !!(await newbie.waitFor(/Thrown away/, mark, 3000)));
  // Closing the kit room (Esc) leads back to the editor; the trim menu below uses its back button.
  const reopened = newbie.nextWindow();
  newbie.bot.closeWindow(room);
  const back = await reopened;
  check('closing the kit room returns to the editor', !!back && /Edit layout/.test(plainText(safeJson(back.title))));
  const editor2 = back ?? editor;

  const trims = await newbie.click(editor2, 33);
  const template = trims?.containerItems().find((item) => item.name.endsWith('_armor_trim_smithing_template'));
  check('the trim menu lists patterns and materials', !!template
      && trims.containerItems().some((item) => item.name === 'gold_ingot'), template?.name);
  if (template) {
    await newbie.click(trims, template.slot);
    await sleep(400);
    const gold = trims.containerItems().find((item) => item.name === 'gold_ingot');
    await newbie.click(trims, gold.slot);
    await sleep(400);
    check('the chosen pattern and material are marked', /Selected/.test(itemText(trims.slots[template.slot]))
        && /Selected/.test(itemText(trims.slots[gold.slot])));
  }
  const editor3 = trims ? await newbie.click(trims, 49) : editor2;
  mark = newbie.mark();
  if (editor3) await newbie.click(editor3, 47);
  check('saving the kit-room layout', !!(await newbie.waitFor(/Layout saved/, mark, 3000)));
  await sleep(500);
  check('after saving: the lobby hotbar is back', /Ranked/.test(itemText(newbie.hotbar(1))));

  const matchMark = newbie.mark();
  await newbie.command('queue classic', /Searching/, 3000);
  rival.bot.chat('/queue classic');
  await newbie.waitFor(/Hajime!/, matchMark, 10000);
  await sleep(500);
  const pearls = newbie.hotbar(4);
  check('in the match: the extra item from the kit room', pearls?.name === 'ender_pearl' && pearls.count === 16,
      `${pearls?.name} x${pearls?.count}`);
  check('in the match: the thrown-away kit item is gone',
      !newbie.bot.inventory.items().some((item) => item.name === 'fishing_rod'));
  const chestplate = newbie.bot.inventory.slots[6];
  const components = JSON.stringify(chestplate?.components ?? chestplate?.nbt ?? {});
  check('in the match: the armor wears the trim', /trim/.test(components), components.slice(0, 200));
  await newbie.command('leave');
  await waitUntil(() => newbie.inLobby() && rival.inLobby(), 8000);

  await admin.command('kumite kit rule classic kit-room false', /kit-room/, 3000);
  await admin.command('kumite kit room classic clear', /cleared/, 3000);
}

async function holograms() {
  const created = await admin.command('kumite hologram create m4test sumo 5', /Hologram m4test created/, 3000);
  check('/kumite hologram create', !!created);
  await sleep(3000);
  const display = Object.values(admin.bot.entities).find((entity) => entity.name === 'text_display'
      && entity.position.distanceTo(admin.bot.entity.position) < 4);
  // The text component (gradients split it into one part per letter), as plain text.
  const text = display ? display.metadata.filter((value) => value && typeof value === 'object')
      .map((value) => plainText(value)).join(' ') : '';
  check('a text display shows the leaderboard', !!display && /TOP/.test(text) && /Sumo/.test(text)
      && /(KumiteRival|No one is placed yet)/.test(text), text.slice(0, 300));
  check('/kumite hologram list', !!(await admin.command('kumite hologram list', /m4test/, 3000)));
  await admin.command('kumite hologram delete m4test', /deleted/, 3000);
  const removed = await waitUntil(() => !display || !admin.bot.entities[display.id], 3000);
  check('/kumite hologram delete removes the entity', removed);
}

/** Ranked needs a running season (a test server may be between seasons). */
async function ensureSeason() {
  const info = await admin.command('kumite season info', /No ranked season is running|Season/, 3000);
  if (info && /No ranked season/.test(info[0])) {
    await admin.command('kumite season start M4 Test', /Start season/, 3000);
    await admin.command('kumite season confirm', /started/, 5000);
  }
}

/** Menus follow menus.yml: rows, filler and slots change with /kumite reload. */
async function configurableMenus() {
  const folder = process.env.KUMITE_PLUGIN_DIR;
  if (!folder) {
    console.log('  (skipped: KUMITE_PLUGIN_DIR not set)');
    return;
  }
  const file = join(folder, 'menus.yml');
  const original = readFileSync(file, 'utf8');
  const section = original.match(/\nqueue:\n(?: .*\n)+/);
  if (!section) {
    check('menus.yml has a queue section', false);
    return;
  }
  try {
    const custom = ['', 'queue:', '  rows: 3', '  border: ""', '  filler: black_stained_glass_pane', '  slots:',
      '    kits: ["10-16"]', ''].join('\n');
    writeFileSync(file, original.replace(section[0], custom));
    await admin.command('kumite reload', /Reloaded/, 5000);
    const window = await newbie.openWindow('queue');
    const slots = window ? window.slots.slice(0, 27) : [];
    check('menus.yml: rows, filler and slots apply after /kumite reload', slots.length === 27
        && slots[0]?.name === 'black_stained_glass_pane' && slots[10]?.name !== 'black_stained_glass_pane'
        && slots[10] != null, `${window?.slots.length} slots, 0=${slots[0]?.name}, 10=${slots[10]?.name}`);
    if (window) newbie.bot.closeWindow(window);
  } finally {
    writeFileSync(file, original);
    await admin.command('kumite reload', /Reloaded/, 5000);
  }
}

/** The small-caps font (theme.small-caps): texts change, player names stay as they are. */
async function smallCapsFont() {
  const folder = process.env.KUMITE_PLUGIN_DIR;
  if (!folder) {
    console.log('  (skipped: KUMITE_PLUGIN_DIR not set)');
    return;
  }
  const file = join(folder, 'config.yml');
  const original = readFileSync(file, 'utf8');
  if (!/small-caps: false/.test(original)) {
    check('config.yml has small-caps: false for the bot tests', false);
    return;
  }
  try {
    writeFileSync(file, original.replace('small-caps: false', 'small-caps: true'));
    await admin.command('kumite reload', /Reloaded/, 5000);
    await sleep(500);
    const ranked = itemText(newbie.hotbar(1)).split('\n')[0];
    check('small caps: hotbar items', ranked === 'ʀᴀɴᴋᴇᴅ · ʀɪɢʜᴛ-ᴄʟɪᴄᴋ', ranked);
    const challenged = await admin.command('duel KumiteRival sumo', /ᴄʜᴀʟʟᴇɴɢᴇᴅ KumiteRival ᴛᴏ ꜱᴜᴍᴏ/, 3000);
    check('small caps: chat, with the player name unchanged', !!challenged, challenged?.[0]);
    const help = await admin.command('kumite', /\/kumite reload/, 3000);
    check('small caps: admin messages keep normal letters', !!help);
  } finally {
    writeFileSync(file, original);
    await admin.command('kumite reload', /Reloaded/, 5000);
  }
}

async function main() {
  await admin.connect();
  await rival.connect();
  await ensureSeason();
  await newbie.connect();
  const steps = [firstRankedMatch, lobbyAndTablist, settings, kitRoomAndTrims, holograms, configurableMenus,
    smallCapsFont];
  for (const step of steps) {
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
