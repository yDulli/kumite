// M5 acceptance scenario for Kumite: parties, party chat, 2v2 queue (duos and single players), party against party,
// party split, party free for all, kicks, handing over the lead, disbanding and disconnects in the middle of a match –
// played by four Mineflayer bots.
//
// Run against a LOCAL test server only (online-mode=false, "KumiteBot" as operator, difficulty peaceful,
// theme.small-caps: false, max-players >= 4). See tools/bot/README.md. Never point this at a public server.
//
//   node m5-acceptance.mjs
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
    client.on('scoreboard_objective', (packet) => {
      if (packet.action !== 1) {
        this.objectives.set(packet.name, plainText(packet.displayText));
        return;
      }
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

  async command(text, pattern, timeout) {
    const mark = this.mark();
    this.bot.chat(`/${text}`);
    if (!pattern) {
      await sleep(400);
      return null;
    }
    return this.waitFor(pattern, mark, timeout);
  }

  hotbar(slot) {
    return itemText(this.bot.inventory.slots[36 + slot]).split('\n')[0];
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

  /** Walks backwards until the fight is over for this player (Sumo: off the platform). */
  async walkOff(from, timeout = 12000) {
    this.bot.setControlState('back', true);
    await this.waitFor(/Yame!|wins round|Defeat|Victory/, from, timeout);
    this.bot.clearControlStates();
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
const four = new Player('KumiteFour');
const everyone = [admin, rival, watch, four];

async function allInLobby(players = everyone, timeout = 12000) {
  return waitUntil(() => players.every((player) => player.inLobby()), timeout);
}

function marks() {
  return new Map(everyone.map((player) => [player, player.mark()]));
}

// ─── Scenarios ──────────────────────────────────────────────────────────────

async function partyBasics() {
  check('/party create', !!(await admin.command('party create', /Party created/, 3000)));
  const invited = rival.mark();
  check('/party invite', !!(await admin.command('party invite KumiteRival', /Invited KumiteRival/, 3000)));
  check('the invite is clickable', !!(await rival.waitFor(/KumiteBot invites you to their party!\n\[Join\] \[Deny\]/,
      invited, 3000)));
  const joined = admin.mark();
  check('/party accept', !!(await rival.command('party accept KumiteBot', /You joined the party of KumiteBot \(2\/8\)/, 3000)));
  check('the party hears about new members', !!(await admin.waitFor(/KumiteRival joined the party \(2\/8\)/, joined, 3000)));
  await sleep(500);
  check('party leader hotbar', admin.hotbar(0).startsWith('Party fight') && admin.hotbar(8).startsWith('Leave the party'),
      `${admin.hotbar(0)} | ${admin.hotbar(8)}`);
  check('party member hotbar', rival.hotbar(4).startsWith('Your party') && rival.hotbar(0) === '',
      `${rival.hotbar(4)} | slot 0: ${rival.hotbar(0)}`);
  await sleep(1200);
  check('the sidebar shows the party', admin.sidebar().some((line) => /Party: 2\/8/.test(line)), admin.sidebar().join(' | '));

  const chat = { admin: admin.mark(), watch: watch.mark() };
  rival.bot.chat('@hello team');
  check('party chat with @', !!(await admin.waitFor(/PARTY » KumiteRival: hello team/, chat.admin, 3000)));
  await sleep(500);
  check('others don\'t see the party chat', !watch.lines.slice(chat.watch).some((line) => /hello team/.test(line)));
  check('/party chat', !!(await admin.command('party chat ready?', /PARTY » KumiteBot: ready\?/, 3000)));
  check('party members can\'t queue alone', !!(await rival.command('queue sumo', /You are in a party/, 3000)));
  check('party members can\'t duel alone', !!(await rival.command('duel KumiteWatch sumo', /Only the party leader/, 3000)));

  await watch.command('party create', /Party created/, 3000);
  await watch.command('party invite KumiteFour', /Invited/, 3000);
  check('second party', !!(await four.command('party accept', /You joined the party of KumiteWatch/, 3000)));
  check('solo players can\'t challenge party members', !!(await admin.command('duel KumiteFour sumo',
      /KumiteFour doesn't lead their party – challenge KumiteWatch/, 3000)));
}

async function duosFromTwoParties() {
  const mark = marks();
  check('a party of two joins the 2v2 queue', !!(await admin.command('2v2 sumo', /Searching 2v2 Sumo/, 3000)));
  check('the partner is queued too', !!(await rival.waitFor(/Searching 2v2 Sumo/, mark.get(rival), 3000)));
  watch.bot.chat('/2v2 sumo');
  const found = await admin.waitFor(/Match found · 2v2 · Sumo · with KumiteRival vs (.+)/, mark.get(admin), 10000);
  check('2v2: two parties of two are matched', !!found && /KumiteWatch/.test(found[1]) && /KumiteFour/.test(found[1]),
      found?.[0]);
  check('2v2: everyone gets the match', (await Promise.all([rival, watch, four].map((player) =>
      player.waitFor(/Match found · 2v2/, mark.get(player), 5000)))).every(Boolean));
  await admin.waitFor(/Hajime!/, mark.get(admin), 10000);
  await sleep(1200);
  const lines = admin.sidebar();
  check('team sidebar: team mate and opponents left', lines.some((line) => /Team: KumiteRival/.test(line))
      && lines.some((line) => /Opponents left: 2/.test(line)), lines.join(' | '));
  const spots = [admin, rival].map((player) => player.bot.entity.position);
  check('team mates stand side by side', spots[0].distanceTo(spots[1]) > 0.8 && spots[0].distanceTo(spots[1]) < 3,
      spots[0].distanceTo(spots[1]).toFixed(2));
  // Admin's team falls off: the other team wins.
  await Promise.all([admin.walkOff(mark.get(admin)), rival.walkOff(mark.get(rival))]);
  check('2v2: the standing team wins', !!(await watch.waitFor(/Victory/, mark.get(watch), 8000))
      && !!(await four.waitFor(/Victory/, mark.get(four), 3000)) && !!(await admin.waitFor(/Defeat/, mark.get(admin), 3000)));
  check('2v2: everyone back in the lobby', await allInLobby());
  await sleep(800);
  check('back in the lobby with the party hotbar', admin.hotbar(0).startsWith('Party fight')
      && four.hotbar(4).startsWith('Your party'));
}

async function partyVersusPartyWithDisconnect() {
  const mark = marks();
  check('party challenge', !!(await admin.command('duel KumiteWatch sumo', /Your party challenged the party of KumiteWatch/, 3000)));
  check('the other leader can accept', !!(await watch.waitFor(/The party of KumiteBot \(2 players\) challenges your party/,
      mark.get(watch), 3000)));
  await watch.command('duel accept KumiteBot');
  check('party vs party starts', !!(await four.waitFor(/Match found · Party vs Party · Sumo/, mark.get(four), 10000)));
  await admin.waitFor(/Hajime!/, mark.get(admin), 10000);
  await sleep(1000);
  // KumiteFour disconnects in the middle of the fight: the match goes on with KumiteWatch.
  await four.disconnect();
  check('a disconnect is announced', !!(await watch.waitFor(/KumiteFour left the match/, mark.get(watch), 5000)));
  await sleep(1000);
  check('the match goes on after a disconnect', admin.sidebar().some((line) => /Opponents left: 1/.test(line)),
      admin.sidebar().join(' | '));
  await watch.walkOff(mark.get(watch));
  check('the remaining team wins', !!(await admin.waitFor(/Victory/, mark.get(admin), 8000))
      && !!(await rival.waitFor(/Victory/, mark.get(rival), 3000)));
  check('the party learns that the quitter left', !!(await watch.waitFor(/KumiteFour left the party \(1\/8\)/,
      mark.get(watch), 5000)));
  await allInLobby([admin, rival, watch]);
  await four.connect();
  check('after reconnecting: lobby, no party', four.inLobby() && four.hotbar(4).startsWith('Party'),
      `${four.hotbar(4)}`);
}

async function splitAndFreeForAll() {
  // One party of four: KumiteWatch's party is disbanded, KumiteBot invites everyone.
  check('/party disband', !!(await watch.command('party disband', /The party of KumiteWatch was disbanded/, 3000)));
  await sleep(300);
  for (const player of [watch, four]) {
    await admin.command(`party invite ${player.name}`, /Invited/, 3000);
    await player.command('party accept', /You joined/, 3000);
  }
  check('a party of four', !!(await admin.waitFor(/joined the party \(4\/8\)/, 0, 3000)));

  let mark = marks();
  await admin.command('party split sumo');
  const found = await admin.waitFor(/Match found · Party Split · Sumo · with (\S+) vs (.+)/, mark.get(admin), 10000);
  check('party split: two teams of two', !!found && found[2].split(', ').length === 2, found?.[0]);
  if (found) {
    await admin.waitFor(/Hajime!/, mark.get(admin), 10000);
    const opponents = found[2].split(', ').map((name) => everyone.find((player) => player.name === name));
    for (const player of opponents) {
      await player.command('leave');
    }
    check('party split: the other team gave up, admin\'s team wins', !!(await admin.waitFor(/Victory/, mark.get(admin), 8000)));
  }
  await allInLobby();
  await sleep(1000);

  mark = marks();
  await admin.command('party ffa sumo');
  check('party FFA: everyone against everyone', !!(await admin.waitFor(/Match found · Party FFA · Sumo · 4 players/,
      mark.get(admin), 10000)));
  await admin.waitFor(/Hajime!/, mark.get(admin), 10000);
  await sleep(1200);
  check('FFA sidebar: players left', admin.sidebar().some((line) => /Players left: 4/.test(line)), admin.sidebar().join(' | '));
  const positions = everyone.map((player) => player.bot.entity.position);
  let spread = true;
  for (let i = 0; i < positions.length; i++) {
    for (let j = i + 1; j < positions.length; j++) {
      spread &&= positions[i].distanceTo(positions[j]) > 1;
    }
  }
  check('FFA: everyone starts at an own position', spread);
  for (const player of [rival, watch]) {
    await player.walkOff(mark.get(player));
  }
  await four.walkOff(mark.get(four));
  check('FFA: the last one standing wins', !!(await admin.waitFor(/Victory/, mark.get(admin), 8000))
      && !!(await rival.waitFor(/Defeat/, mark.get(rival), 3000)));
  await allInLobby();
}

async function partyManagement() {
  const mark = marks();
  check('/party kick', !!(await admin.command('party kick KumiteFour', /KumiteFour was removed from the party \(3\/8\)/, 3000)));
  check('the kicked player is told', !!(await four.waitFor(/You were removed from the party of KumiteBot/, mark.get(four), 3000)));
  check('/party promote', !!(await admin.command('party promote KumiteRival', /KumiteRival now leads the party/, 3000)));
  await sleep(500);
  check('the new leader gets the leader hotbar', rival.hotbar(0).startsWith('Party fight')
      && admin.hotbar(0) === '', `${rival.hotbar(0)} | ${admin.hotbar(0)}`);
  check('only the leader disbands', !!(await admin.command('party disband', /Only the party leader/, 3000)));
  check('leader disbands', !!(await rival.command('party disband', /The party of KumiteRival was disbanded/, 3000)));
  await sleep(500);
  check('without a party: the lobby hotbar again', admin.hotbar(0).startsWith('Unranked') && rival.hotbar(4).startsWith('Party'),
      `${admin.hotbar(0)} | ${rival.hotbar(4)}`);
}

async function duosFromSinglePlayers() {
  const mark = marks();
  for (const player of everyone) {
    await player.command('2v2 sumo', /Searching 2v2 Sumo/, 3000);
  }
  const found = await admin.waitFor(/Match found · 2v2 · Sumo · with (\S+) vs (.+)/, mark.get(admin), 10000);
  check('2v2: four single players make two teams', !!found, found?.[0]);
  if (!found) return;
  await admin.waitFor(/Hajime!/, mark.get(admin), 10000);
  const opponents = found[2].split(', ').map((name) => everyone.find((player) => player.name === name));
  for (const player of opponents) {
    await player.command('leave');
  }
  check('2v2: the team whose players left loses', !!(await admin.waitFor(/Victory/, mark.get(admin), 8000)));
  await allInLobby();
}

async function duoPartnerQuitsWhileQueued() {
  await admin.command('party create', /Party created/, 3000);
  await admin.command('party invite KumiteRival', /Invited/, 3000);
  await rival.command('party accept', /You joined/, 3000);
  const mark = admin.mark();
  await admin.command('2v2 classic', /Searching 2v2 Classic/, 3000);
  await rival.disconnect();
  check('a partner quitting takes the duo out of the queue', !!(await admin.waitFor(/KumiteRival left the 2v2 queue/, mark, 5000)));
  await sleep(500);
  check('the leader is back to the lobby state', admin.hotbar(4).startsWith('Your party'), admin.hotbar(4));
  await rival.connect();
  await admin.command('party disband', /disbanded/, 3000);
}

async function main() {
  for (const player of everyone) {
    await player.connect();
  }
  const steps = [partyBasics, duosFromTwoParties, partyVersusPartyWithDisconnect, splitAndFreeForAll, partyManagement,
    duosFromSinglePlayers, duoPartnerQuitsWhileQueued];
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
