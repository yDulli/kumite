// M1 acceptance scenario for Kumite, played by a Mineflayer bot.
//
// Run against a LOCAL test server only: online-mode=false, a flat world, and the bot "KumiteBot" as operator
// (see tools/bot/README.md). Never point this at a public server.
//
//   node m1-acceptance.mjs                  # full scenario: arena, instances, reset test, kit, kit editor
//   node m1-acceptance.mjs --after-restart  # after a server restart: the saved layout and the arena still exist
//
// Environment: KUMITE_HOST (localhost), KUMITE_PORT (25565), KUMITE_VERSION (1.21.4)

import mineflayer from 'mineflayer';
import { Vec3 } from 'vec3';

const afterRestart = process.argv.includes('--after-restart');
const bot = mineflayer.createBot({
  host: process.env.KUMITE_HOST ?? 'localhost',
  port: Number(process.env.KUMITE_PORT ?? 25565),
  username: 'KumiteBot',
  auth: 'offline',
  version: process.env.KUMITE_VERSION ?? '1.21.4',
});

const results = [];
const lines = [];
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

function check(name, ok, detail = '') {
  results.push({ name, ok });
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${name}${detail ? `  (${detail})` : ''}`);
}

bot.on('messagestr', (text) => {
  lines.push(text);
  console.log(`  [chat] ${text}`);
});
// Paper sends action bars with their own packet, which Mineflayer does not turn into an event.
bot._client.on('action_bar', (packet) => {
  const text = plainText(packet.text);
  lines.push(text);
  console.log(`  [bar]  ${text}`);
});
bot.on('title', (text) => console.log(`  [title] ${text}`));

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
bot.on('kicked', (reason) => console.log(`kicked: ${reason}`));
bot.on('error', (error) => console.log(`error: ${error.message}`));

/** Waits for a chat/action bar line matching the pattern that arrived after `from`. */
async function waitFor(pattern, from, timeout = 15000) {
  const end = Date.now() + timeout;
  while (Date.now() < end) {
    for (let i = from; i < lines.length; i++) {
      const match = lines[i].match(pattern);
      if (match) return match;
    }
    await sleep(100);
  }
  return null;
}

/** Runs a command and waits for a reply matching the pattern. */
async function command(text, pattern, timeout) {
  const mark = lines.length;
  bot.chat(`/${text}`);
  if (!pattern) {
    await sleep(400);
    return null;
  }
  return waitFor(pattern, mark, timeout);
}

async function equip(name) {
  const item = bot.inventory.items().find((candidate) => candidate.name === name);
  if (!item) throw new Error(`no ${name} in inventory`);
  await bot.equip(item, 'hand');
}

async function openWindow(text) {
  const opened = new Promise((resolve) => bot.once('windowOpen', resolve));
  bot.chat(`/${text}`);
  return Promise.race([opened, sleep(5000).then(() => null)]);
}

async function buildSourceArena(g) {
  const setup = [
    'gamemode creative',
    `fill 98 ${g + 1} 98 132 ${g + 12} 122 minecraft:air`,
    `fill 100 ${g} 100 130 ${g} 120 minecraft:smooth_stone`,
    // Walls one block inside the floor's edge, so the corners of the floor can be clicked from above.
    `fill 101 ${g + 1} 101 129 ${g + 3} 101 minecraft:glass`,
    `fill 101 ${g + 1} 119 129 ${g + 3} 119 minecraft:glass`,
    `fill 101 ${g + 1} 101 101 ${g + 3} 119 minecraft:glass`,
    `fill 129 ${g + 1} 101 129 ${g + 3} 119 minecraft:glass`,
    // A pillar marks the upper corner of the arena.
    `fill 130 ${g + 1} 120 130 ${g + 4} 120 minecraft:polished_andesite`,
    `setblock 105 ${g + 1} 112 minecraft:stone`,
    `setblock 105 ${g + 2} 112 minecraft:torch`,
    `setblock 102 ${g + 1} 108 minecraft:oak_sign[rotation=4]{front_text:{messages:['"Hajime!"','""','""','""']}}`,
    `setblock 102 ${g + 1} 113 minecraft:red_banner[rotation=4]{patterns:[{color:"white",pattern:"minecraft:stripe_top"}]}`,
    `setblock 106 ${g + 1} 109 minecraft:oak_stairs[facing=east]`,
    `setblock 110 ${g} 115 minecraft:water`,
  ];
  for (const line of setup) {
    await command(line);
  }
}

async function createArena(g) {
  const started = Date.now();
  check('arena create', !!(await command('kumite arena create dojo', /Setting up arena dojo/)));
  await sleep(500);

  // Stand on the floor corner and look straight down: the targeted block is the corner itself.
  await command(`tp @s 100.5 ${g + 1} 100.5 0 90`);
  await sleep(700);
  await bot.look(0, -Math.PI / 2, true);
  await sleep(300);
  check('corner 1 by command', !!(await command('kumite arena pos1', new RegExp(`Corner 1 at 100, ${g}, 100`))));

  await command(`tp @s 128.5 ${g + 1} 118.5 0 0`);
  await sleep(700);
  await equip('blaze_rod');
  const mark = lines.length;
  await bot.activateBlock(bot.blockAt(new Vec3(130, g + 4, 120)));
  check('corner 2 by wand right-click', !!(await waitFor(/Corner 2 at 130, -?\d+, 120 · size 31×5×21/, mark)));

  await command(`tp @s 103.5 ${g + 1} 110.5 -90 0`);
  await sleep(400);
  check('spawn 1', !!(await command('kumite arena spawn', /Spawn 1 set/)));
  await command(`tp @s 127.5 ${g + 1} 110.5 90 0`);
  await sleep(400);
  check('spawn 2', !!(await command('kumite arena spawn', /Spawn 2 set/)));
  check('build limit', !!(await command(`kumite arena buildlimit ${g + 6}`, /Build limit/)));
  check('tag', !!(await command('kumite arena tag add build', /Tags: classic, build/)));
  const saved = await command('kumite arena save', /Arena dojo saved/, 30000);
  check('arena save', !!saved);
  const details = await waitFor(/(\d+)×(\d+)×(\d+) · ([\d,]+) blocks · (\d+) KB · (\d+) ms/, 0, 5000);
  check('saved arena contents', !!details, details ? details[0] : 'no details');
  console.log(`      admin steps for the arena took ${((Date.now() - started) / 1000).toFixed(1)} s (bot)`);
}

async function buildInstances() {
  const built = await command('kumite arena pool build dojo 10', /Built (\d+) instance\(s\) of dojo in (\d+) ms \(max ([\d.]+) ms per tick, budget ([\d.]+) ms\)/, 120000);
  check('10 instances built', !!built && Number(built[1]) === 10, built ? built[0] : 'timeout');
  if (built) {
    check('tick budget respected', Number(built[3]) <= Number(built[4]) * 1.5, `max ${built[3]} ms, budget ${built[4]} ms`);
  }
  const pool = await command('kumite arena pool', /Instances (\d+)\/(\d+) · (\d+) ready/);
  check('pool status', !!pool && Number(pool[3]) >= 10, pool ? pool[0] : 'no status');
}

async function resetTest() {
  for (const line of [
    'gamemode survival',
    'clear',
    'effect give @s minecraft:resistance 300 4 true',
    'effect give @s minecraft:saturation 300 1 true',
    'give @s minecraft:cobblestone 64',
    'give @s minecraft:lava_bucket 1',
    'give @s minecraft:tnt 2',
    'give @s minecraft:flint_and_steel 1',
    'give @s minecraft:diamond_pickaxe 1',
  ]) {
    await command(line);
  }
  const started = await command('kumite arena try dojo', /Testing dojo \(instance #(\d+)\)/, 20000);
  check('arena try started', !!started);
  if (!started) return;
  const slot = Number(started[1]);
  await sleep(1500);
  const p = bot.entity.position.floored();
  const floor = p.y - 1;
  console.log(`      testing in instance #${slot} at ${p}`);

  // Build a small tower next to the spawn.
  await equip('cobblestone');
  let placed = 0;
  for (let dy = 0; dy < 3; dy++) {
    try {
      await bot.placeBlock(bot.blockAt(new Vec3(p.x + 1, floor + dy, p.z)), new Vec3(0, 1, 0));
      placed++;
    } catch (error) {
      console.log(`      place failed: ${error.message}`);
    }
  }
  check('placed blocks', placed === 3, `${placed}/3`);

  // Break a floor block of the template and the stone that holds the torch (the torch drops via physics).
  await equip('diamond_pickaxe');
  let broken = 0;
  for (const target of [new Vec3(p.x - 1, floor, p.z - 1), new Vec3(p.x + 2, floor + 1, p.z + 2)]) {
    try {
      await bot.dig(bot.blockAt(target), true);
      broken++;
    } catch (error) {
      console.log(`      dig failed: ${error.message}`);
    }
  }
  check('broke template blocks', broken === 2, `${broken}/2`);

  // Pour lava on the floor.
  await equip('lava_bucket');
  await bot.lookAt(new Vec3(p.x + 0.5, floor + 1, p.z - 2.5), true);
  await sleep(200);
  bot.activateItem();
  await sleep(300);
  bot.deactivateItem();

  // Place two TNT next to each other and light one (the second one goes off in a chain reaction).
  await equip('tnt');
  try {
    await bot.placeBlock(bot.blockAt(new Vec3(p.x - 3, floor, p.z + 3)), new Vec3(0, 1, 0));
    await bot.placeBlock(bot.blockAt(new Vec3(p.x - 3, floor, p.z + 2)), new Vec3(0, 1, 0));
    await equip('flint_and_steel');
    await bot.activateBlock(bot.blockAt(new Vec3(p.x - 3, floor + 1, p.z + 3)));
    check('tnt lit', true);
  } catch (error) {
    check('tnt lit', false, error.message);
  }
  await sleep(7000);

  const ended = await command('kumite arena try', /Test ended – (\S+) changed block/);
  check('arena try ended', !!ended, ended ? `${ended[1]} changed blocks journaled` : 'no message');

  let verified = null;
  for (let attempt = 0; attempt < 20 && !verified; attempt++) {
    await sleep(1000);
    verified = await command(`kumite arena verify ${slot}`,
      /Instance #\d+: (\d+) blocks checked, (\d+) difference|is not ready/, 10000);
    if (verified && verified[0].includes('not ready')) verified = null;
  }
  check('instance exactly like the template after the reset', !!verified && Number(verified[2]) === 0,
    verified ? `${verified[1]} blocks checked, ${verified[2]} differences` : 'no result');
}

async function kitTest() {
  for (const line of [
    'gamemode survival',
    'clear',
    'give @s minecraft:diamond_sword 1',
    'give @s minecraft:ender_pearl 16',
    'give @s minecraft:cooked_beef 64',
    'give @s minecraft:splash_potion[potion_contents={potion:"minecraft:strong_healing"}] 30',
    'item replace entity @s armor.head with minecraft:diamond_helmet',
    'item replace entity @s armor.chest with minecraft:diamond_chestplate',
    'item replace entity @s armor.legs with minecraft:diamond_leggings',
    'item replace entity @s armor.feet with minecraft:diamond_boots',
  ]) {
    await command(line);
  }
  const started = Date.now();
  check('kit create', !!(await command('kumite kit create nodebuff', /Kit nodebuff created/)));
  check('kit rule by command', !!(await command('kumite kit rule nodebuff pearl-cooldown 10s', /pearl-cooldown → 10s/)));
  check('kit ranked', !!(await command('kumite kit rule nodebuff ranked true', /ranked → true/)));
  console.log(`      admin steps for the kit took ${((Date.now() - started) / 1000).toFixed(1)} s (bot)`);
  check('kit list', !!(await command('kumite kit list', /nodebuff\) · ranked · arenas: classic · 37 items/)));

  // Rules menu (six rows, rules centered from slot 19): slot 22 is fall-damage (on by default); a click switches it off.
  const rules = await openWindow('kumite kit rule nodebuff');
  check('rules menu opens', !!rules);
  if (rules) {
    await sleep(400);
    const before = rules.slots[22]?.name;
    await bot.clickWindow(22, 0, 0);
    await sleep(600);
    const after = bot.currentWindow?.slots[22]?.name;
    check('rules menu toggles fall-damage', before === 'lime_dye' && after === 'gray_dye', `${before} → ${after}`);
    bot.closeWindow(bot.currentWindow ?? rules);
    await sleep(300);
    check('rule change was saved', !!(await command('kumite kit rule nodebuff fall-damage true', /fall-damage → true/)));
  }

  // Preview: row 3 of the menu shows the hotbar (slot 27 = hotbar 0), slot 45 the helmet.
  const preview = await openWindow('kumite kit preview nodebuff');
  check('kit preview', preview?.slots[27]?.name === 'diamond_sword' && preview?.slots[45]?.name === 'diamond_helmet',
    `hotbar 0 = ${preview?.slots[27]?.name}, helmet = ${preview?.slots[45]?.name}`);
  if (preview) {
    bot.closeWindow(preview);
    await sleep(300);
  }
  await command('clear');

  const window = await openWindow('kiteditor nodebuff');
  check('kit editor opens', !!window);
  if (!window) return;
  await sleep(500);
  const hotbar = (index) => window.slots[window.inventoryStart + 27 + index];
  check('editor shows the kit', hotbar(0)?.name === 'diamond_sword' && hotbar(8)?.name === 'splash_potion',
    `hotbar 0 = ${hotbar(0)?.name}, 8 = ${hotbar(8)?.name}`);
  // Swap the sword (hotbar 0) with the potion in hotbar 8.
  const first = window.inventoryStart + 27;
  const last = window.inventoryStart + 35;
  await bot.clickWindow(first, 0, 0);
  await bot.clickWindow(last, 0, 0);
  await bot.clickWindow(first, 0, 0);
  await sleep(300);
  const mark = lines.length;
  await bot.clickWindow(20, 0, 0);
  check('layout saved', !!(await waitFor(/Layout saved/, mark)));
  await sleep(800);
  check('inventory restored after editing', bot.inventory.items().length === 0, `${bot.inventory.items().length} items`);
  await checkLayout('layout applied when editing again');
}

async function checkLayout(name) {
  const window = await openWindow('kiteditor nodebuff');
  if (!window) {
    check(name, false, 'editor did not open');
    return;
  }
  await sleep(500);
  const slot = window.slots[window.inventoryStart + 35];
  check(name, slot?.name === 'diamond_sword', `hotbar 8 = ${slot?.name}`);
  await bot.clickWindow(24, 0, 0);
  await sleep(500);
}

async function afterRestartChecks() {
  check('arena still exists', !!(await command('kumite arena list', /dojo\) · 31×5×21/)));
  await sleep(3000);
  const pool = await command('kumite arena pool', /(\d+) ready/);
  check('copies built on startup', !!pool && Number(pool[1]) >= 1, pool ? pool[0] : 'no status');
  await command('clear');
  await checkLayout('kit layout survived the restart');

  // "Default" puts everything back where the kit has it; saving that removes the custom layout.
  const window = await openWindow('kiteditor nodebuff');
  if (window) {
    await sleep(400);
    await bot.clickWindow(22, 0, 0);
    await sleep(300);
    const mark = lines.length;
    await bot.clickWindow(20, 0, 0);
    await waitFor(/Layout saved/, mark);
    await sleep(600);
  }
  const again = await openWindow('kiteditor nodebuff');
  check('default layout restored', again?.slots[again.inventoryStart + 27]?.name === 'diamond_sword',
    `hotbar 0 = ${again?.slots[again?.inventoryStart + 27]?.name}`);
  if (again) {
    await bot.clickWindow(24, 0, 0);
  }
}

bot.once('spawn', async () => {
  try {
    await sleep(2000);
    if (afterRestart) {
      await afterRestartChecks();
    } else {
      const g = Math.floor(bot.entity.position.y) - 1;
      await buildSourceArena(g);
      await createArena(g);
      await buildInstances();
      await resetTest();
      await kitTest();
    }
  } catch (error) {
    check('scenario ran without errors', false, error.stack);
  }
  const failed = results.filter((result) => !result.ok);
  console.log(`\n${results.length - failed.length}/${results.length} checks passed`);
  bot.quit();
  await sleep(500);
  process.exit(failed.length === 0 ? 0 : 1);
});
