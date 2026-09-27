// M9 acceptance scenario for Kumite: clans. Two clans are founded, members invited and promoted, the tag shows in
// chat, the tab list and the sidebar, the clan chat stays in the clan, then the clans fight a clan war of two Sumo
// duels. The result changes both ratings and shows in the ranking, in /clan info and – with KUMITE_WEB – on the web
// pages. At the end members leave, get kicked and the clans are disbanded.
//
// Run against a LOCAL test server only (online-mode=false, "KumiteBot" as operator, difficulty peaceful,
// theme.small-caps: false, max-players >= 4, the premade Sumo kit and arena). See tools/bot/README.md.
// Never point this at a public server.
//
//   KUMITE_WEB=<web.public-url> node m9-acceptance.mjs
//   M9_KEEP=1 …                          # keep the clans at the end (to look at the web pages)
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
    this.objectives = new Map();
    this.scores = new Map();
    this.display = {};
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
    client.on('reset_score', (packet) => {
      for (const [key, score] of this.scores) {
        if (key.endsWith(`/${packet.entity_name}`) && (!packet.objective_name || score.objective === packet.objective_name)) {
          this.scores.delete(key);
        }
      }
    });
    bot.on('kicked', (reason) => console.log(`  [${this.name}] kicked: ${JSON.stringify(reason)}`));
    bot.on('error', (error) => console.log(`  [${this.name}] error: ${error.message}`));
    await new Promise((resolve) => bot.once('spawn', resolve));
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
      await sleep(500);
      return null;
    }
    return this.waitFor(pattern, mark, timeout);
  }

  async openWindow(command) {
    const opened = Promise.race([new Promise((resolve) => this.bot.once('windowOpen', resolve)), sleep(5000).then(() => null)]);
    this.bot.chat(`/${command}`);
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

  nameTagPrefix(of) {
    const team = this.bot.teamMap?.[of];
    return team?.prefix ? team.prefix.toString() : '';
  }

  tabColor(of) {
    const name = this.bot.players[of]?.displayName;
    if (!name) return '';
    // The color of the component that holds the tag text.
    const find = (part) => {
      if (!part || typeof part !== 'object') return null;
      if (typeof part.text === 'string' && part.text.includes('KBT')) return part.color ?? null;
      for (const child of part.extra ?? []) {
        const color = find(child);
        if (color) return color;
      }
      return null;
    };
    return find(name.json ?? name) ?? '';
  }

  tabName(of) {
    const entry = this.bot.players[of];
    return entry?.displayName ? entry.displayName.toString() : '';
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

const leader = new Player('KumiteBot');
const officer = new Player('KumiteWatch');
const rival = new Player('KumiteRival');
const four = new Player('KumiteFour');
const everyone = [leader, officer, rival, four];

// ─── Scenarios ──────────────────────────────────────────────────────────────

/** Leftovers of an earlier run: everyone leaves, the leaders disband. */
async function cleanUp() {
  for (const player of everyone) {
    // Leaders disband (ask, then confirm), everyone else leaves.
    await player.command('clan disband', null);
    await player.command('clan disband confirm', null);
    await player.command('clan leave', null);
  }
  await sleep(1000);
}

async function found() {
  check('a tag needs 2–5 characters', !!(await leader.command('clan create K Bad', /A clan tag has 2 to 5 characters/, 3000)));
  check('a name must be clean', !!(await leader.command('clan create KBT <red>Evil', /A clan name may use letters/, 3000)));
  check('founding a clan', !!(await leader.command('clan create KBT Kumite Bots', /Clan Kumite Bots \[KBT\] founded/, 5000)));
  check('tags are unique regardless of case', !!(await rival.command('clan create kbt Other', /The tag kbt is already taken/, 5000)));
  check('command words are no tags', !!(await rival.command('clan create JOIN Joiners', /The tag JOIN is a word of the \/clan command/, 3000)));
  check('the second clan', !!(await rival.command('clan create RVL Rivals', /Clan Rivals \[RVL\] founded/, 5000)));
}

async function invites() {
  const mark = officer.mark();
  await leader.command('clan invite KumiteWatch', null);
  check('the invite arrives with buttons', !!(await officer.waitFor(/invites you to the clan Kumite Bots \[KBT\]!.*\[Join\]/s, mark, 5000)));
  const joined = leader.mark();
  check('accepting the invite', !!(await officer.command('clan accept KBT', /You joined Kumite Bots \[KBT\] \(2\/20\)/, 5000)));
  check('the clan is told', !!(await leader.waitFor(/KumiteWatch joined the clan \(2\/20\)/, joined, 3000)));
  await rival.command('clan invite KumiteFour', null);
  check('accepting the newest invite without a tag', !!(await four.command('clan accept', /You joined Rivals \[RVL\]/, 5000)));
  check('members cannot invite', !!(await four.command('clan invite KumiteBot', /Only the clan leader and officers can do that/, 3000)));
}

async function roles() {
  check('promoting a member', !!(await leader.command('clan promote KumiteWatch', /KumiteWatch is now an officer/, 3000)));
  check('an officer cannot kick the leader', !!(await officer.command('clan kick KumiteBot', /You can't kick KumiteBot/, 3000)));
  check('only the leader disbands', !!(await officer.command('clan disband', /Only the clan leader can do that/, 3000)));
}

async function display() {
  const chat = rival.mark();
  officer.bot.chat('hello clans');
  check('the clan tag in chat', !!(await rival.waitFor(/\[KBT\] KumiteWatch » hello clans/, chat, 5000)));
  const clanChat = { leader: leader.mark(), rival: rival.mark() };
  officer.bot.chat('#only for us');
  check('clan chat reaches the clan', !!(await leader.waitFor(/CLAN » KumiteWatch: only for us/, clanChat.leader, 5000)));
  await sleep(1000);
  check('clan chat stays in the clan', !rival.lines.slice(clanChat.rival).some((line) => /only for us/.test(line)));
  const tab = await waitUntil(() => /\[KBT\] KumiteBot/.test(rival.tabName('KumiteBot')), 5000);
  check('the clan tag in the tab list', tab, rival.tabName('KumiteBot'));
  const side = await waitUntil(() => leader.sidebar().some((line) => /Clan: KBT/.test(line)), 5000);
  check('the clan tag in the sidebar', side, leader.sidebar().join(' | '));
  const head = await waitUntil(() => /\[KBT\]/.test(rival.nameTagPrefix('KumiteWatch')), 5000);
  check('the clan tag above the head', head, rival.nameTagPrefix('KumiteWatch'));
  check('only the leader picks the color', !!(await officer.command('clan color gold', /Only the clan leader can do that/, 3000)));
  check('unknown colors are refused', !!(await leader.command('clan color black', /Unknown color\. Choose one of: red/, 3000)));
  check('the clan gets a color', !!(await leader.command('clan color gold', /The clan tag is now KBT \(gold\)/, 3000)));
  const colored = await waitUntil(() => rival.tabColor('KumiteBot') === 'gold', 5000);
  check('the tab list shows the color', colored, rival.tabColor('KumiteBot'));
}

async function menu() {
  const window = await leader.openWindow('clan');
  const title = window ? plainText(safeJson(window.title)) : '';
  const items = window ? window.containerItems().map(itemText) : [];
  check('the clan menu', /Clan » KBT/.test(title), title);
  check('the menu lists the members with their roles', items.some((text) => /KumiteBot[\s\S]*Role Leader/.test(text))
      && items.some((text) => /KumiteWatch[\s\S]*Role Officer[\s\S]*Click to promote or demote/.test(text)),
  items.filter((text) => /Role/.test(text)).map((text) => text.split('\n')[0]).join(', '));
  check('the menu shows the rating and strength', items.some((text) => /Kumite Bots \[KBT\][\s\S]*Rating 1000[\s\S]*Strength/.test(text)));
  leader.bot.closeWindow(window);
}

async function war() {
  await fightWar({ repeat: null, winner: 'rating 1016 \\(\\+16\\)', loser: 'rating 984 \\(-16\\)' });
}

/** Wars between the same two clans within the repeat window count less for the rating. */
async function secondWar() {
  await fightWar({ repeat: /You fought RVL 1× recently – this war counts 50% for the rating/,
    winner: 'rating 1023 \\(\\+7\\)', loser: 'rating 977 \\(-7\\)' });
}

async function fightWar(expected) {
  const marks = Object.fromEntries(everyone.map((player) => [player.name, player.mark()]));
  check('challenging a clan', !!(await leader.command('clan war RVL sumo 2', /Your clan challenges RVL · Sumo · 2 duels/, 5000)));
  check('the other clan gets the challenge', !!(await rival.waitFor(/Clan war! Kumite Bots \[KBT\] challenges your clan/, marks.KumiteRival, 5000)));
  if (!expected.repeat) {
    check('members cannot accept', !!(await four.command('clan war accept KBT', /Only the clan leader and officers can do that/, 3000)));
  }
  await rival.command('clan war accept KBT', null);
  if (expected.repeat) {
    check('a repeated war counts less', !!(await leader.waitFor(expected.repeat, marks.KumiteBot, 5000)));
  }
  check('both clans are called to fight', !!(await officer.waitFor(/Clan war KBT vs RVL · Sumo · 2 duels/, marks.KumiteWatch, 5000))
      && !!(await four.waitFor(/Clan war KBT vs RVL/, marks.KumiteFour, 5000)));
  for (const player of [leader, rival, officer, four]) {
    await player.command('clan war join', null);
  }
  check('sign-ups are counted', !!(await rival.waitFor(/KumiteFour fights for RVL \(2\/2\)/, marks.KumiteRival, 5000)));
  check('the war starts', !!(await leader.waitFor(/^Clan war$/, marks.KumiteBot, 10000)));
  const fights = await Promise.all(everyone.map((player) => player.waitFor(/Hajime!/, marks[player.name], 20000)));
  check('every fighter gets a duel', fights.every(Boolean), fights.map((fight) => !!fight).join(','));
  // The rivals step off the ring: both duels go to KBT.
  rival.bot.setControlState('back', true);
  four.bot.setControlState('back', true);
  const won = await leader.waitFor(new RegExp(`Clan war won! KBT 2–0 RVL · ${expected.winner}`), marks.KumiteBot, 20000);
  rival.bot.clearControlStates();
  four.bot.clearControlStates();
  check('the winners hear about it', !!won);
  check('the losers too', !!(await rival.waitFor(new RegExp(`Clan war lost\\. RVL 0–2 KBT · ${expected.loser}`), marks.KumiteRival, 5000)));
  check('the server hears about it', !!(await four.waitFor(/Clan war: KBT beat RVL 2–0/, marks.KumiteFour, 5000)));
  await waitUntil(() => everyone.every((player) => player.inLobby()), 15000);
}

async function ranking() {
  check('/clan info', !!(await rival.command('clan info RVL', /Rating 977 \(#2\) · Wars 2 · 0W 2L 0D/, 5000)));
  const window = await rival.openWindow('clan top');
  const entries = window ? window.containerItems().map(itemText).filter((text) => /^#\d/.test(text)) : [];
  check('the ranking menu', /#1 Kumite Bots \[KBT\][\s\S]*Rating 1023/.test(entries[0] ?? '') && /#2 Rivals \[RVL\]/.test(entries[1] ?? ''),
    entries.map((text) => text.split('\n')[0]).join(', '));
  rival.bot.closeWindow(window);
}

async function webPages() {
  if (!web) {
    console.log('  (KUMITE_WEB not set – skipping the web checks)');
    return;
  }
  const clans = await api('/api/clans');
  check('the web ranking', clans.json?.clans?.[0]?.tag === 'KBT' && clans.json.clans[0].rating === 1023
      && clans.json.clans[0].color === '#FFAA00',
    JSON.stringify(clans.json?.clans?.map((clan) => `${clan.tag} ${clan.rating}`)));
  const detail = await api('/api/clans/kbt');
  const warEntry = detail.json?.wars?.[0];
  check('the clan page data: members and the wars', detail.json?.members?.length === 2 && warEntry?.result === 'win'
      && warEntry.points === 2 && warEntry.duels.length === 2 && warEntry.opponent.tag === 'RVL'
      && warEntry.ratingChange === 7 && detail.json.wars.length === 2,
  JSON.stringify(warEntry ?? detail.status));
  const page = await (await fetch(`${web}/clan/KBT`)).text();
  check('the clan page has its preview', /og:image" content="[^"]*\/og\/clan\/KBT\.png"/.test(page));
  const profile = await api('/api/players/KumiteWatch');
  check('the profile names the clan', profile.json?.clan?.tag === 'KBT');
}

async function leaving() {
  check('a member leaves', !!(await four.command('clan leave', /You left the clan RVL/, 3000)));
  check('the last member disbands by leaving', !!(await rival.command('clan leave', /The clan RVL was disbanded/, 3000)));
  const kicked = officer.mark();
  await leader.command('clan kick KumiteWatch', null);
  check('kicking a member', !!(await officer.waitFor(/You were removed from the clan KBT/, kicked, 3000)));
  check('disbanding asks first', !!(await leader.command('clan disband', /Disband KBT\?.*\[Disband\]/, 3000)));
  check('disbanding', !!(await leader.command('clan disband confirm', /The clan KBT was disbanded/, 3000)));
  const tab = await waitUntil(() => !/\[KBT\]/.test(rival.tabName('KumiteBot')), 5000);
  check('the tab list forgets the tag', tab, rival.tabName('KumiteBot'));
  if (web) {
    await sleep(31000);
    const clans = await api('/api/clans');
    check('the web ranking is empty again', clans.json?.clans?.length === 0, JSON.stringify(clans.json));
  }
}

async function main() {
  for (const player of everyone) {
    await player.connect();
  }
  // M9_KEEP=1 leaves the clans in place (e.g. to look at the web pages afterwards).
  const steps = [cleanUp, found, invites, roles, display, menu, war, secondWar, ranking, webPages,
    ...(process.env.M9_KEEP === '1' ? [] : [leaving])];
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
