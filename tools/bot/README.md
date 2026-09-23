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
4. Start the server.

## Scenarios

| Command | What it checks |
|---|---|
| `npm run m1` | Arena setup (wand, spawns, save), 10 instances within the tick budget, reset after building, breaking, lava and TNT (verified block by block), kit creation, rules, kit editor |
| `npm run m1:after-restart` | Run after restarting the server: arena and kit layout are still there |

Every check prints `PASS`/`FAIL`; the exit code is non-zero if anything failed.
Mineflayer supports Minecraft up to 26.1, so the bot scenarios run on 1.21.4; the newest version is covered by
console smoke tests.
