# Kumite bot scenarios

In-game acceptance tests played by [Mineflayer](https://github.com/PrismarineJS/mineflayer) bots.

> **Local test servers only.** The bots log in without a Mojang account, so the server must run with
> `online-mode=false`. Never use that setting on a server that is reachable from the internet.

## Setup

1. `npm install` in this folder (Node 20+).
2. A Paper test server with Kumite (e.g. `./gradlew runServer` from the repository root, then stop it once).
3. In the server folder:
   - `server.properties`: `online-mode=false`, `level-type=minecraft\:flat`, `spawn-protection=0`
   - `ops.json`: make `KumiteBot` an operator
     (offline UUID `/op KumiteBot` in the server console after the bot joined once works too).
4. In `plugins/Kumite/config.yml`: `theme: { small-caps: false }` – the scenarios compare texts in normal letters
   (`m4` switches the small-caps font on once to check it).
5. Start the server.

## Scenarios

| Command | What it checks |
|---|---|
| `npm run m1` | Arena setup (wand, spawns, save), 10 instances within the tick budget, reset after building, breaking, lava and TNT (verified block by block), kit creation, rules, kit editor |
| `npm run m1:after-restart` | Run after restarting the server: arena and kit layout are still there |
| `npm run m2` | Premade kits/arenas, queue menu, queue → arena time, countdown freeze, a real fight with the summary numbers cross-checked, inventory view, Sumo (fall), best of 3, duel accept/deny/expire, rematch, disconnect, `/leave`, time limit, spectating, arena pool clean. Ends with `/stop` during a running match |
| `npm run m2:after-restart` | Run after restarting the server: the players of the stopped match join into the lobby |
| `npm run m3` | Ranked menu, 5 placement games with progress, placement title, rating line with the repeated-opponent factor, forfeit in the countdown costs rating, leaderboard with Dan rank, `/stats` of another player, PlaceholderAPI values, new season with soft reset and browsable old season |
| `npm run m3:after-restart` | Run after restarting the server: active season and all-time stats are still there |
| `npm run m5` | Four players: party create/invite/accept, party chat (`@` and `/party chat`), party hotbars and sidebar line, solo queue/duel blocked in a party, 2v2 from two parties and from four single players, party against party with a disconnect in the fight, party split, party FFA (own start positions), kick, promote, disband, a partner quitting while the duo is queued |
| `npm run m6` | Tidy lobby hotbar, big centered menus and the play tabs (bot → unranked → 2v2); practice bots: lobby item and menus, a Sumo fight lost by stepping off, an expert bot beating an idle player, a player beating a harmless bot (with `KUMITE_PLUGIN_DIR`), rematch button, disconnect, party/kit/difficulty checks; chat format, join/quit/first-join messages, welcome; lobby world (noon, no rain, game rules), chests, armor stands, item pickup, double jump. Runs on 1.21.4 (zombie bots) and 1.21.11 (mannequins, `KUMITE_VERSION=1.21.11`) |
| `npm run m7` | New premade kits: Boxing (five hits win, no damage), Soup (a stew heals 3.5 hearts, leaves a bowl), Spleef (dig the snow under your feet, no drops, falling through loses), Axe/Mace/Crystal/Vanilla start with their items; the live menu (`/spectate`, lobby item) lists the running match and a click starts watching; with `KUMITE_WEB` also `/api/live`, the head-to-head API and page, the player card and `/profile` links. Runs on 1.21.4 and 1.21.11 |
| `npm run m9` | Clans: founding (tag and name rules, unique tags), invites with buttons, accepting, roles (promote, officers can't kick the leader), reserved tags, the tag in chat, the tab list, the sidebar and above the head, the clan color, clan chat with `#`, the clan menu; a clan war of two Sumo duels (challenge, accept, sign-up, parallel duels, result 2–0, rating 1016/984, announcement) and a second one that counts half (+7), the ranking menu and `/clan info`; with `KUMITE_WEB` the clan API, the clan page preview and the clan on the profile; leaving, kicking and disbanding. Runs on 1.21.4 and 1.21.11 |
| `npm run m10` | Events: `/event` rights and errors, sign-up with the join button, the leave item, `/event start` with too few players, cancelling; a tournament of nine in Sumo (bracket of 16, seven free passes, eight fights to the champion, party and queue players can't join); a tournament of three whose final is a walkover; a Sumo event of four that starts on its own while the others watch and one of them quits; king of the hill for three (ring start, contested hill, 5 points win); with `KUMITE_WEB` the event API, the bracket and the page texts. Runs on 1.21.4 and 1.21.11 |
| `npm run m4` | A brand-new player reaches a ranked match with the hotbar and menu alone (time from joining), queue hotbar and leave item, sidebar per state (lobby, queue, match, spectator), tab list, health below the name, lobby protection (drop, fall damage, void), `/settings` (scoreboard, hide players, duel requests, spectators), kit room (take, throw away, saved arrangement in a match), armor trims, leaderboard hologram, and – with `KUMITE_PLUGIN_DIR` – a `menus.yml` change applied by `/kumite reload` |

### Extra setup for `m2`

- Three bots join: `KumiteBot` (operator), `KumiteRival` and `KumiteWatch` – `max-players` at least 3.
- Start with a **fresh** `plugins/Kumite/` that only contains a `config.yml` with
  `matches: { duel-timeout: 5s }`, so the premade kits and arenas get installed and the expiry test is quick.
- `difficulty peaceful` and `time set day` in the console, so no mob interferes with the waiting bots.
- The match records can be checked afterwards in `plugins/Kumite/kumite.db` (tables `kumite_matches`,
  `kumite_match_players`).

Every check prints `PASS`/`FAIL`; the exit code is non-zero if anything failed.
Mineflayer supports Minecraft up to 26.1, so the bot scenarios run on 1.21.4; the newest version is covered by
console smoke tests.

### Extra setup for `m3`

- `KumiteBot` (operator) and `KumiteRival`; the scenario can run on the data of `m2`.
- `plugins/Kumite/ranked.yml` with `matchmaking: { rematch-cooldown: 0s }` – the two bots have to meet repeatedly.
- [PlaceholderAPI](https://repo.extendedclip.com/releases/me/clip/placeholderapi/) in `plugins/` (for `%kumite_…%`).

### Extra setup for `m4`

- `KumiteBot` (operator), `KumiteRival` and a new `KumiteNew…` player every run – `max-players` at least 3.
- The same `ranked.yml` as for `m3`; the scenario starts a season if none is running. It can run on the data of `m3`.
- Optional: `KUMITE_PLUGIN_DIR=<server>/plugins/Kumite` – the scenario then edits `menus.yml`, reloads, checks the
  queue menu and restores the file.

### Extra setup for `m5`

- Four bots join: `KumiteBot` (operator), `KumiteRival`, `KumiteWatch` and `KumiteFour` – `max-players` at least 4.
- Uses the premade Sumo kit and arena; can run on the data of `m4`.

### Extra setup for `m6`

- `KumiteBot` (operator), `KumiteRival` and a new `KumiteNew…` player every run – `max-players` at least 3.
- Uses the premade kits and arenas; can run on the data of `m5`. A `hotbar.yml` from before M5b has no bot item
  (hotbar states are opaque) – delete it once so the new default is written.
- `KUMITE_PLUGIN_DIR=<server>/plugins/Kumite` adds a harmless `dummy` difficulty for the fight the player wins
  (the file is restored afterwards).
- With `web.enabled: true` and `KUMITE_WEB=<web.public-url>` the scenario also plays a duel, opens the match link of
  the chat summary and checks the page, the API data, the preview image and the profile history.
- PlaceholderAPI without LuckPerms: the chat line has no rank (`%luckperms_prefix%` stays unresolved and shows nothing).

### Extra setup for `m7`

- `KumiteBot` (operator), `KumiteRival` and `KumiteWatch` – `max-players` at least 3.
- Runs `/kumite kit defaults` and `/kumite arena defaults` itself, so it can run on the data of `m6`. Kit files written
  before a rule existed keep its default: delete `kits/spleef.*` once if it came from an older build (no `spleef` rule),
  and `hotbar.yml` if it has no `live` item.
- With `web.enabled: true` and `KUMITE_WEB=<web.public-url>` the web checks run too (they need `web.public-url` for the
  `/profile` links).


### Extra setup for `m9`

- Four bots: `KumiteBot` (operator), `KumiteRival`, `KumiteWatch`, `KumiteFour` – `max-players` at least 4; the premade
  Sumo kit and arena.
- The sidebar check needs the clan line of the current `messages/<language>.yml` (a fresh plugin folder, or delete the
  file once). Clans of an earlier run are disbanded at the start; `M9_KEEP=1` keeps them at the end.

### Extra setup for `m10`

- Ten bots: `KumiteBot` (operator) and `KumiteWatch`, `KumiteRival`, `KumiteFour` … `KumiteTen` – `max-players` at
  least 10; the premade Sumo kit and arena. The Sumo event waits for the full `events.signup-time` (default 60 s).

## Load test (`load/`)

Measures the server with many players at once: 200 light clients (plain `minecraft-protocol`, no Mineflayer world or
physics) join, queue for a kit, walk to their opponent and hit (about every second swing lands), and queue again after
every match. `load/load-test.mjs` starts the server itself and measures three phases of one minute each – idle, all
players in the lobby, all of them fighting – with spark (`spark tps`, `spark health`) and a Java Flight Recorder
profile that `load/JfrShare.java` reads: Kumite's share of the main thread, its hottest entry points and the garbage
collector pauses. Nothing is uploaded anywhere.

Only for a LOCAL test server:

- `online-mode=false`, `max-players=250` or more, `difficulty=peaceful`, a flat world.
- `bukkit.yml`: `settings.connection-throttle: -1` (otherwise the server refuses 200 logins from one address).
- A fresh plugin folder works; the script builds enough copies of the arena first (`kumite arena pool build`).

```
cd tools/bot
LOAD_SERVER_DIR=../../run LOAD_SERVER_JAR=paper.jar KUMITE_PORT=25565 node load/load-test.mjs
```

| Variable | Default | Meaning |
|---|---|---|
| `LOAD_SERVER_DIR`, `LOAD_SERVER_JAR` | – , `paper.jar` | Server folder and jar (relative to the folder) |
| `LOAD_HEAP` | `5G` | `-Xmx` of the server (an 8 GB machine) |
| `LOAD_PLAYERS`, `LOAD_PROCESSES` | `200`, `4` | Clients and the Node processes they are spread over |
| `LOAD_KIT`, `LOAD_ARENA`, `LOAD_POOL` | `classic`, `dojo`, players / 2 + 10 | What they fight in and how many copies are built first |
| `LOAD_HIT_CHANCE` | `0.5` | Share of swings sent as hits |
| `LOAD_MEASURE_S` | `60` | Length of each phase |
| `LOAD_OUT` | `load-result.txt` | Report file (the profile is kept as `kumite-load-*.jfr`) |
| `LOAD_JVM_FLAGS` | – | Extra JVM options for the server, e.g. Aikar's G1 flags (the M8 numbers use them with `LOAD_HEAP=6G`) |
| `KUMITE_PORT`, `KUMITE_VERSION` | `25565`, `1.21.4` | Server port and protocol version (`1.21.11` works too) |

`node load/swarm.mjs` alone only runs the clients (`LOAD_SECONDS` ends it, `LOAD_DEBUG=1` prints what `Load000`
sees). The server log shows "Couldn't look up profile properties … 429": offline-mode players have no skin, and Paper
asks Mojang for the head in the lobby hotbar – off the main thread, and not on online-mode servers.
