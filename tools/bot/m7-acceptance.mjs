// M7 acceptance scenario for Kumite: the new premade kits (Boxing, Soup, Spleef, Axe, Mace, Crystal, Vanilla), the live
// menu (/spectate without a name), and – with KUMITE_WEB – the live API, the head to head, the player card and /profile.
//
// Run against a LOCAL test server only (online-mode=false, "KumiteBot" as operator, difficulty peaceful,
// theme.small-caps: false, max-players >= 3). See tools/bot/README.md. Never point this at a public server.
//
//   KUMITE_WEB=<web.public-url> node m7-acceptance.mjs
//
// Environment: KUMITE_HOST (localhost), KUMITE_PORT (25565), KUMITE_VERSION (1.21.4),
//              KUMITE_WEB (optional: web.enabled with this web.public-url)

import mineflayer from 'mineflayer';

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
    this.raw = [];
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
    bot.on('message', (message) => {
      const shown = message.unsigned ?? message;
      this.raw.push(JSON.stringify(shown.json));
      log('chat', shown.toString());
    });
    bot._client.on('action_bar', (packet) => log('bar', plainText(packet.text)));
    bot._client.on('set_title_text', (packet) => log('title', plainText(packet.text)));
    bot._client.on('set_title_subtitle', (packet) => log('subtitle', plainText(packet.text)));
    bot.on('kicked', (reason) => console.log(`  [${this.name}] kicked: ${JSON.stringify(reason)}`));
    bot.on('error', (error) => console.log(`  [${this.name}] error: ${error.message}`));
    await new Promise((resolve) => bot.once('spawn', resolve));
    await sleep(1500);
  }

  mark() {
    return this.lines.length;
  }

  since(from) {
    return this.lines.slice(from);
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

  nextWindow(timeout = 5000) {
    return Promise.race([new Promise((resolve) => this.bot.once('windowOpen', resolve)), sleep(timeout).then(() => null)]);
  }

  async openWindow(command) {
    const opened = this.nextWindow();
    this.bot.chat(`/${command}`);
    return opened;
  }

  inLobby() {
    const position = this.bot.entity.position;
    return Math.abs(position.x) < 100 && Math.abs(position.z) < 100 && position.y > -61
        && this.bot.game.gameMode === 'adventure';
  }

  holds(name) {
    return this.bot.inventory.items().some((item) => item.name === name);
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
const watch = new Player('KumiteWatch');
const everyone = [admin, rival, watch];

/** KumiteBot challenges KumiteRival in a kit; resolves once the fight started. */
async function duel(kit) {
  await waitUntil(() => everyone.every((player) => player.inLobby()), 12000);
  const adminMark = admin.mark();
  const rivalMark = rival.mark();
  await admin.command(`duel KumiteRival ${kit}`, /Challenged KumiteRival/, 3000);
  await rival.waitFor(/challenges you/, rivalMark, 3000);
  await rival.command('duel accept KumiteBot');
  const started = await admin.waitFor(/Hajime!/, adminMark, 20000);
  await sleep(300);
  return { started: !!started, adminMark, rivalMark };
}

/** Hits the target until the pattern shows up (or the time is over); returns the swings. */
async function fight(attacker, target, until, from, timeout = 30000) {
  let swings = 0;
  const end = Date.now() + timeout;
  attacker.bot.setQuickBarSlot(0);
  while (Date.now() < end && !attacker.since(from).some((line) => until.test(line))) {
    const body = attacker.bot.players[target.name]?.entity;
    if (body) {
      await attacker.bot.lookAt(body.position.offset(0, 1.5, 0), true);
      const distance = body.position.distanceTo(attacker.bot.entity.position);
      attacker.bot.setControlState('forward', distance > 2.2);
      if (distance < 3) {
        attacker.bot.attack(body);
        swings++;
      }
    }
    await sleep(650);
  }
  attacker.bot.clearControlStates();
  return swings;
}

// ─── Scenarios ──────────────────────────────────────────────────────────────

async function kitsInstalled() {
  await admin.command('kumite kit defaults', null);
  await admin.command('kumite arena defaults', null);
  await sleep(1500);
  const mark = admin.mark();
  admin.bot.chat('/kumite kit list');
  await sleep(1500);
  const text = admin.since(mark).join('\n');
  const missing = ['boxing', 'soup', 'axe', 'mace', 'crystal', 'spleef', 'vanilla'].filter((kit) => !text.includes(`(${kit})`));
  check('the new premade kits are installed', missing.length === 0, missing.length ? `missing ${missing}` : '');
  const hotbar = itemText(watch.bot.inventory.slots[36 + 6]).split('\n')[0];
  check('live matches item in the lobby hotbar', /Live matches/.test(hotbar), hotbar);
}

async function boxing() {
  await admin.command('kumite kit rule boxing hits-to-win 5', /hits-to-win → 5/, 3000);
  const { started, adminMark } = await duel('boxing');
  check('boxing duel starts', started);
  if (!started) return;

  // Meanwhile a third player picks the match from the live menu and watches it.
  const menu = await watch.openWindow('spectate');
  const entry = menu?.containerItems().find((item) => /KumiteBot vs KumiteRival|KumiteRival vs KumiteBot/.test(itemText(item)));
  check('the live menu lists the running match', !!menu && /Live/.test(plainText(safeJson(menu.title))) && !!entry,
      entry ? itemText(entry).replace(/\n/g, ' | ') : 'no entry');
  if (entry) {
    await watch.bot.clickWindow(entry.slot, 0, 0);
    check('a click starts watching', await waitUntil(() => watch.bot.game.gameMode === 'spectator', 5000));
  }
  if (web) {
    const live = await (await fetch(`${web}/api/live`)).json();
    const running = live.matches.find((match) => match.kit === 'boxing');
    check('the live API shows the match', !!running && running.teams.flat().length === 2 && live.online >= 3,
        `${live.matches.length} matches, ${live.online} online`);
  }

  let lowest = 20;
  const watchHealth = () => { lowest = Math.min(lowest, rival.bot.health); };
  rival.bot.on('health', watchHealth);
  const swings = await fight(admin, rival, /^(Victory|Defeat)$/, adminMark, 30000);
  rival.bot.off('health', watchHealth);
  const ended = await admin.waitFor(/^(Victory|Defeat)$/, adminMark, 3000);
  check('boxing: five hits win', ended?.[1] === 'Victory', `${swings} swings`);
  check('boxing: hits do no damage', lowest === 20, `lowest health ${lowest}`);
  await admin.command('kumite kit rule boxing hits-to-win 100', /hits-to-win → 100/, 3000);
  await watch.command('leave');
}

async function soup() {
  const { started, rivalMark } = await duel('soup');
  check('soup duel starts', started);
  if (!started) return;
  await admin.command('damage KumiteRival 8', null);
  await waitUntil(() => rival.bot.health <= 12.5, 3000);
  const hurt = rival.bot.health;
  rival.bot.setQuickBarSlot(1);
  await sleep(200);
  rival.bot.activateItem();
  await sleep(150);
  rival.bot.deactivateItem();
  const healed = await waitUntil(() => rival.bot.health >= hurt + 6.5, 3000);
  check('soup heals 3.5 hearts at once', healed, `${hurt} → ${rival.bot.health}`);
  check('the soup leaves a bowl', await waitUntil(() => rival.bot.inventory.slots[36 + 1]?.name === 'bowl', 2000),
      rival.bot.inventory.slots[36 + 1]?.name);
  await rival.command('leave', /counts as a loss|left/i, 3000);
  await rival.waitFor(/^(Victory|Defeat)$/, rivalMark, 8000);
}

async function spleef() {
  const { started, rivalMark } = await duel('spleef');
  check('spleef duel starts', started);
  if (!started) return;
  check('spleef: a shovel in the hand', rival.holds('diamond_shovel'));
  // The rival digs away the snow under its own feet (every block its body stands on) and falls through.
  const feet = rival.bot.entity.position;
  const under = [];
  for (const [dx, dz] of [[-0.3, -0.3], [-0.3, 0.3], [0.3, -0.3], [0.3, 0.3]]) {
    const block = rival.bot.blockAt(feet.offset(dx, -0.5, dz).floored());
    if (block && !under.some((known) => known.position.equals(block.position))) under.push(block);
  }
  check('spleef: the floor is snow', under.length > 0 && under.every((block) => block.name === 'snow_block'),
      under.map((block) => block.name).join(','));
  rival.bot.setQuickBarSlot(0);
  // Mineflayer can't read 1.21 enchantment components for its dig time ("enchantments is not iterable"); an
  // Efficiency V diamond shovel breaks snow blocks instantly anyway.
  rival.bot.digTime = () => 50;
  let dug = 0;
  for (const block of under) {
    try {
      await rival.bot.dig(block, true);
      dug++;
    } catch (error) {
      console.log(`  (dig failed: ${error.message})`);
    }
  }
  const broken = await waitUntil(() => under.every((block) => rival.bot.blockAt(block.position)?.name === 'air'), 2000);
  check('spleef: the arena snow can be broken', broken, `${dug}/${under.length} dug`);
  await sleep(300);
  const drops = Object.values(rival.bot.entities).filter((entity) => entity.name === 'item'
      && entity.position.distanceTo(feet) < 6);
  check('spleef: broken snow drops nothing', drops.length === 0, `${drops.length} items`);
  const ended = await rival.waitFor(/^(Victory|Defeat)$/, rivalMark, 15000);
  check('spleef: falling through loses', ended?.[1] === 'Defeat');
}

async function otherKits() {
  for (const [kit, item] of [['axe', 'shield'], ['mace', 'mace'], ['crystal', 'end_crystal'], ['vanilla', 'totem_of_undying']]) {
    const { started, rivalMark } = await duel(kit);
    const has = started && await waitUntil(() => rival.holds(item) || rival.bot.inventory.slots[45]?.name === item, 3000);
    check(`${kit}: the match starts with the kit (${item})`, started && has);
    await rival.command('leave', null);
    await rival.waitFor(/^(Victory|Defeat)$/, rivalMark, 8000);
  }
}

async function webPages() {
  if (!web) {
    console.log('  (KUMITE_WEB not set – skipping the web checks)');
    return;
  }
  const versus = await fetch(`${web}/api/versus/KumiteBot/KumiteRival`);
  const data = versus.ok ? await versus.json() : null;
  check('head to head of the two players', !!data && data.firstWins >= 3 && data.matches.length >= 3,
      data ? `${data.firstWins}–${data.secondWins}, ${data.draws} draws` : String(versus.status));
  const page = await (await fetch(`${web}/vs/KumiteBot/KumiteRival`)).text();
  check('the head to head page has its preview', /og:image" content="[^"]*\/og\/vs\/KumiteBot\/KumiteRival\.png"/.test(page));
  const card = await fetch(`${web}/card/KumiteBot.png`);
  check('the player card is an image', card.status === 200 && card.headers.get('content-type') === 'image/png');
  const mark = admin.mark();
  await admin.command('profile', null);
  await admin.waitFor(/\[Web profile\]/, mark, 3000);
  check('/profile links to the web profile and card', admin.raw.slice(-5).some((json) =>
      json.includes(`${web}/player/KumiteBot`) && json.includes(`${web}/card/KumiteBot.png`)));
}

async function main() {
  for (const player of everyone) {
    await player.connect();
  }
  const steps = [kitsInstalled, boxing, soup, spleef, otherKits, webPages];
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
