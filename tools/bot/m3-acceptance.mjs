// M3 acceptance scenario for Kumite: ranked, placements, belts, leaderboards, stats, seasons, placeholders.
//
// Run against a LOCAL test server only (online-mode=false, "KumiteBot" as operator, difficulty peaceful) with
// ranked.yml → matchmaking.rematch-cooldown: 0s (two bots have to meet again and again) and PlaceholderAPI
// installed. See tools/bot/README.md. Never point this at a public server.
//
//   node m3-acceptance.mjs                  # everything; ends by starting "Season 2"
//   node m3-acceptance.mjs --after-restart  # after a restart: ratings and seasons were stored
//
// Environment: KUMITE_HOST (localhost), KUMITE_PORT (25565), KUMITE_VERSION (1.21.4)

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
      version: process.env.KUMITE_VERSION ?? '1.21.4',
    });
    this.bot = bot;
    const log = (kind, text) => {
      this.lines.push(text);
      console.log(`  [${this.name} ${kind}] ${text.replace(/\n/g, ' ⏎ ')}`);
    };
    bot.on('message', (message) => log('chat', message.toString()));
    bot._client.on('action_bar', (packet) => log('bar', plainText(packet.text)));
    bot._client.on('set_title_text', (packet) => log('title', plainText(packet.text)));
    bot._client.on('set_title_subtitle', (packet) => log('subtitle', plainText(packet.text)));
    bot.on('kicked', (reason) => console.log(`  [${this.name}] kicked: ${JSON.stringify(reason)}`));
    bot.on('error', (error) => console.log(`  [${this.name}] error: ${error.message}`));
    await new Promise((resolve) => bot.once('spawn', resolve));
    await sleep(2000);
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

  /** The first whole line since {@code from} matching the pattern. */
  async waitForLine(pattern, from = 0, timeout = 15000) {
    const end = Date.now() + timeout;
    while (Date.now() < end) {
      for (let i = from; i < this.lines.length; i++) {
        if (pattern.test(this.lines[i])) return this.lines[i];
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
    const opened = new Promise((resolve) => this.bot.once('windowOpen', resolve));
    this.bot.chat(`/${command}`);
    return Promise.race([opened, sleep(5000).then(() => null)]);
  }

  inLobby() {
    const position = this.bot.entity.position;
    return Math.abs(position.x) < 100 && Math.abs(position.z) < 100 && this.bot.game.gameMode === 'adventure';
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

/** Item name and lore as plain text. */
function itemText(item) {
  const name = item.customName ? plainText(safeJson(item.customName)) : item.name;
  const lore = (item.customLore ?? []).map((line) => plainText(safeJson(line)));
  return [name, ...lore].join('\n');
}

function safeJson(text) {
  if (typeof text !== 'string') return text;
  try {
    return JSON.parse(text);
  } catch {
    return text;
  }
}

/** The kit icons of a kit menu: without the frame (glass panes) and the info item at the top (a head). */
function kitIcons(window) {
  // The bottom row holds the tabs to the other play menus.
  return window.containerItems().filter((item) => item.slot < 45 && !item.name.endsWith('_stained_glass_pane')
      && item.name !== 'player_head');
}

/** The ranked line (placement, placed or rating change) of one player in a match summary. */
function ratingLine(summary, name) {
  if (!summary) return '';
  const lines = summary.split('\n');
  const start = lines.findIndex((line) => line.startsWith(`${name} ❤`));
  for (let i = start + 1; start >= 0 && i < lines.length; i++) {
    if (lines[i].includes(' ❤ ') || lines[i].trim() === '') break;
    const match = lines[i].match(/(Placement \d\/\d|Placed:.*|Rating .*)/);
    if (match) return match[1].trim();
  }
  return '';
}

const admin = new Player('KumiteBot');
const rival = new Player('KumiteRival');
/** KumiteRival's all-time Sumo wins before this run (earlier scenarios, e.g. m2, may have added some). */
let baseWins = 0;

/** One ranked Sumo match that KumiteBot loses by walking off the ring. Returns both players' summaries. */
async function rankedSumoLoss(label) {
  const mark = { admin: admin.mark(), rival: rival.mark() };
  await admin.command('ranked sumo', /Searching Ranked Sumo/);
  rival.bot.chat('/ranked sumo');
  const found = await admin.waitFor(/Opponent found: KumiteRival \(.*\) · Ranked Sumo/, mark.admin, 8000);
  await admin.waitFor(/Hajime!/, mark.admin, 8000);
  admin.bot.setControlState('back', true);
  await admin.waitFor(/Yame!/, mark.admin, 10000);
  admin.bot.clearControlStates();
  const summary = await admin.waitForLine(/Defeat · Sumo/, mark.admin, 5000);
  const rivalSummary = await rival.waitForLine(/Victory · Sumo/, mark.rival, 5000);
  await waitUntil(() => admin.inLobby() && rival.inLobby(), 8000);
  const result = { found: !!found, admin: ratingLine(summary, 'KumiteBot'), rival: ratingLine(summary, 'KumiteRival'),
    rivalView: ratingLine(rivalSummary, 'KumiteRival'), mark };
  console.log(`  ${label}: admin ${result.admin} · rival ${result.rival}`);
  return result;
}

async function rankedMenu() {
  const window = await admin.openWindow('ranked');
  const kits = window ? kitIcons(window) : [];
  const texts = kits.map(itemText);
  check('/ranked opens the ranked kits', !!window && kits.length === 12, `${kits.length} kits`);
  check('ranked menu shows the placement progress', texts.some((text) => /Placement 0\/5/.test(text)),
      texts.find((text) => text.includes('Sumo'))?.replace(/\n/g, ' | '));
  if (window) admin.bot.closeWindow(window);
  check('/ranked with an unranked kit is refused', !!(await admin.command('ranked classic', /has no ranked queue/)));
}

async function placements() {
  let last = null;
  for (let game = 1; game <= 5; game++) {
    last = await rankedSumoLoss(`placement ${game}`);
    if (game === 1) check('ranked opponents see each other\'s standing', last.found);
    if (game < 5) {
      check(`placement ${game}: both see their progress`, last.admin === `Placement ${game}/5`
          && last.rival === `Placement ${game}/5`, `${last.admin} / ${last.rival}`);
    }
  }
  check('after 5 games both are placed', /^Placed:/.test(last.admin) && /^Placed:/.test(last.rival),
      `${last.admin} / ${last.rival}`);
  check('placement title with the belt', !!(await rival.waitFor(/Belt$/, last.mark.rival, 5000)));
  const winner = Number(last.rival.match(/(\d+)$/)?.[1]);
  const loser = Number(last.admin.match(/(\d+)$/)?.[1]);
  check('the winner is rated higher', winner > 1500 && loser < 1500, `${winner} vs ${loser}`);
  return { winner, loser };
}

async function ratedGame(placed) {
  const game = await rankedSumoLoss('rated game');
  const adminLine = game.admin.match(/Rating (\d+) → (\d+) \(([+−])(\d+)\)/);
  const rivalLine = game.rival.match(/Rating (\d+) → (\d+) \(([+−])(\d+)\)/);
  check('rating line after placements', !!adminLine && !!rivalLine, `${game.admin} / ${game.rival}`);
  if (adminLine && rivalLine) {
    check('rating before = rating after the last game', Number(adminLine[1]) === placed.loser
        && Number(rivalLine[1]) === placed.winner);
    check('winner gains, loser loses', rivalLine[3] === '+' && adminLine[3] === '−');
    check('change adds up', Number(rivalLine[2]) - Number(rivalLine[1]) === Number(rivalLine[4])
        && Number(adminLine[1]) - Number(adminLine[2]) === Number(adminLine[4]));
  }
  check('repeated opponent gives less rating', /25% – same opponent again/.test(game.rival), game.rival);
  check('both players get the same summary', game.rivalView === game.rival, game.rivalView);
  return rivalLine ? Number(rivalLine[2]) : 0;
}

async function leaveInCountdownIsALoss() {
  const mark = { admin: admin.mark(), rival: rival.mark() };
  await admin.command('ranked sumo', /Searching Ranked Sumo/);
  rival.bot.chat('/ranked sumo');
  await admin.waitFor(/^3$/, mark.admin, 8000);
  await admin.command('leave', /counts as a loss/);
  const summary = await admin.waitForLine(/Defeat \(forfeit\) · Sumo/, mark.admin, 5000);
  const line = ratingLine(summary, 'KumiteBot');
  check('leaving in the countdown costs rating', /\(−\d+\)/.test(line), line);
  await waitUntil(() => admin.inLobby() && rival.inLobby(), 8000);
}

async function menus(rivalRating) {
  const board = await admin.openWindow('leaderboard sumo');
  await sleep(1500);
  const entries = board ? board.containerItems().filter((item) => item.name === 'player_head').map(itemText) : [];
  check('/leaderboard sumo lists both players', entries.some((text) => text.startsWith('#1 KumiteRival'))
      && entries.some((text) => text.startsWith('#2 KumiteBot')), entries.map((text) => text.split('\n')[0]).join(', '));
  check('leader shows belt, Dan and rating', entries.some((text) => new RegExp(`10\\. Dan · ${rivalRating}`).test(text)),
      entries.find((text) => text.startsWith('#1'))?.replace(/\n/g, ' | '));
  if (board) admin.bot.closeWindow(board);

  const stats = await admin.openWindow('stats KumiteRival');
  await sleep(500);
  const items = stats ? stats.containerItems() : [];
  const sumo = items.map(itemText).find((text) => text.startsWith('Sumo'));
  check('/stats of another player shows the kit stats', !!sumo && new RegExp(`Wins ${baseWins + 7} · Losses 0`).test(sumo),
      sumo?.replace(/\n/g, ' | '));
  const history = items.filter((item) => item.name === 'lime_dye');
  check('/stats shows the latest matches', history.length === 7, `${history.length} wins listed`);
  if (stats) admin.bot.closeWindow(stats);
}

async function placeholders(rivalRating) {
  const parsed = await admin.command('papi parse KumiteRival R=%kumite_rating_sumo% W=%kumite_wins_sumo% D=%kumite_dan_sumo% T=%kumite_top_sumo_1_name% S=%kumite_season%',
      /R=(\S*) W=(\S*) D=(\S*) T=(\S*) S=(.*)/, 5000);
  check('PlaceholderAPI placeholders', !!parsed && Number(parsed[1]) === rivalRating && parsed[2] === String(baseWins + 7)
      && parsed[3] === '10' && parsed[4] === 'KumiteRival' && parsed[5] === 'Season 1', parsed?.[0] ?? 'no reply');
}

async function newSeason() {
  const mark = rival.mark();
  await admin.command('kumite season start Season 2', /Start season Season 2\?/);
  const started = await admin.command('kumite season confirm', /Season Season 2 started\. 2 rating\(s\) carried over/);
  check('/kumite season start runs after confirming', !!started);
  check('everyone is told about the new season', !!(await rival.waitFor(/Season 2 has begun/, mark, 5000)));
  const window = await admin.openWindow('ranked');
  const sumo = window?.containerItems().map(itemText).find((text) => text.startsWith('Sumo'));
  check('new season: placements again', !!sumo && /Placement 0\/5/.test(sumo), sumo?.replace(/\n/g, ' | '));
  if (window) admin.bot.closeWindow(window);

  const board = await admin.openWindow('leaderboard sumo');
  await sleep(1500);
  const empty = board?.containerItems().some((item) => /Nobody is placed yet/.test(itemText(item)));
  check('new season leaderboard starts empty', !!empty);
  const previous = board?.containerItems().find((item) => /Previous season/.test(itemText(item)));
  check('previous season can be opened from the leaderboard', !!previous);
  if (previous) {
    const reopened = new Promise((resolve) => admin.bot.once('windowOpen', resolve));
    await admin.bot.clickWindow(previous.slot, 0, 0);
    const old = await Promise.race([reopened, sleep(5000).then(() => null)]);
    await sleep(1000);
    const names = old ? old.containerItems().filter((item) => item.name === 'player_head').map((item) => itemText(item).split('\n')[0]) : [];
    check('old season still lists its players', names.includes('#1 KumiteRival'), names.join(', '));
    if (old) admin.bot.closeWindow(old);
  }
}

async function afterRestart() {
  const window = await admin.openWindow('leaderboard sumo');
  await sleep(1500);
  const title = window ? plainText(safeJson(window.title)) : '';
  check('after restart: the active season is Season 2', /Season 2/.test(title), title);
  if (window) admin.bot.closeWindow(window);
  const stats = await admin.openWindow('stats KumiteRival');
  await sleep(500);
  const sumo = stats?.containerItems().map(itemText).find((text) => text.startsWith('Sumo'));
  const wins = await admin.command('papi parse KumiteRival W=%kumite_wins_sumo%', /W=(\d+)/, 5000);
  check('after restart: all-time stats are kept', !!sumo && !!wins && Number(wins[1]) >= 7
      && new RegExp(`Wins ${wins[1]} · Losses 0`).test(sumo), sumo?.replace(/\n/g, ' | '));
  if (stats) admin.bot.closeWindow(stats);
}

async function main() {
  await admin.connect();
  await rival.connect();
  const before = await admin.command('papi parse KumiteRival W=%kumite_wins_sumo%', /W=(\d+)/, 5000);
  baseWins = before ? Number(before[1]) : 0;
  let steps;
  if (process.argv.includes('--after-restart')) {
    steps = [afterRestart];
  } else {
    let placed;
    let rating;
    steps = [
      rankedMenu,
      async () => { placed = await placements(); },
      async () => { rating = await ratedGame(placed); },
      leaveInCountdownIsALoss,
      async () => { await sleep(1500); await menus(await currentRating()); },
      async () => placeholders(await currentRating()),
      newSeason,
    ];
    async function currentRating() {
      const line = await admin.command('papi parse KumiteRival X=%kumite_rating_sumo%', /X=(\d+)/, 5000);
      return line ? Number(line[1]) : rating;
    }
  }
  for (const step of steps) {
    console.log(`── ${step.name || 'step'}`);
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
