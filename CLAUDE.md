# CLAUDE.md – Arbeitsgrundlage für Kumite

Kumite ist ein Practice-PvP-Plugin für Paper. Die verbindliche Spezifikation steht in `SPEC.md`,
der Stand pro Milestone und alle Entscheidungen in `PROGRESS.md`.

**Session-Start:** `PROGRESS.md` lesen → nächsten offenen Milestone nehmen → Plan (≤ 15 Zeilen) zeigen → umsetzen →
Bericht (Vorlage in `SPEC.md` §10) → auf OK warten.

## Befehle

| Zweck | Befehl |
|---|---|
| Build inkl. Tests und Plugin-JAR | `./gradlew build` |
| Nur Tests | `./gradlew test` |
| Einzelner Test | `./gradlew :kumite-core:test --tests "gg.kumite.core.config.YamlMergerTest"` |
| Testserver (niedrigste Version, 1.21.4, Java 21) | `./gradlew runServer` |
| Testserver (neueste stabile Version, 26.2, Java 25) | `./gradlew runServerLatest` |
| Nur der Kompatibilitäts-Check gegen die neueste Paper-API | `./gradlew :kumite-paper:compileAgainstLatestPaperApi` |
| Bot-Abnahme im Spiel (lokaler Offline-Server, siehe `tools/bot/README.md`) | `cd tools/bot && npm install && npm run m1` bzw. `m2` … `m10` |
| Lasttest (200 Clients, 100 Matches, spark + JFR; lokaler Offline-Server, siehe `tools/bot/README.md`) | `cd tools/bot && LOAD_SERVER_DIR=<server> LOAD_SERVER_JAR=paper.jar npm run load` |
| Geänderte Standardtexte/Menüs/Hotbar als bekannte Standards festhalten (Test erzwingt es) | `./gradlew :kumite-paper:updateDefaultsHistory` |
| Webseiten allein bauen (Typecheck + Vite) | `./gradlew :kumite-web:buildWeb` |
| Webseiten mit Live-Reload gegen einen Testserver (`web.enabled: true`, Port 8080) | `cd kumite-web && npm install && npm run dev` |
| Abhängigkeits-Updates prüfen | Versionen stehen zentral in `gradle/libs.versions.toml` |

- Das **einzige Plugin-JAR** liegt nach dem Build unter `kumite-paper/build/libs/Kumite-<version>.jar`.
  `verifyPluginJar` (Teil von `check`) bricht ab, wenn darin Klassen außerhalb von `gg.kumite` liegen.
- Testserver-Verzeichnisse: `run/` (1.21.4) und `run-latest/` (26.2), beide in `.gitignore`. Die Tasks setzen
  `-Dcom.mojang.eula.agree=true` (nur lokal) – daher die EULA-Warnungen im Testserver-Log.
- Fehlt eine passende JDK (21 bzw. 25), lädt Gradle sie über den foojay-Resolver selbst herunter.
- Die MySQL/MariaDB-Migrationstests laufen über Testcontainers und brauchen Docker. Ohne Docker werden sie
  übersprungen (lokal), in der CI laufen sie immer.
- Windows: `gradlew.bat` statt `./gradlew`, wenn nicht in Git Bash.
- `check` kompiliert den Plugin-Code zusätzlich gegen die neueste Paper-API (`latest-paper-api` im Version-Catalog).
  Schlägt das fehl, benutzt der Code API, die neuere Server nicht mehr haben. Warnungen „zum Entfernen markiert“ ernst nehmen.

## Abnahme auf echten Servern (Vorgehen aus M0)

1. `./gradlew build`, dann `./gradlew runServer` und `./gradlew runServerLatest`.
2. In der Server-Konsole: `kumite version`, `kumite reload`, `kumite debug storage`.
3. Log prüfen: keine `WARN`/`ERROR` mit `[Kumite]`; Zeile `Storage: … · schema vN · …`.
4. Zweiter Start: `… · up to date`.
5. MySQL: `docker run -d --name kumite-mysql -p 3307:3306 -e MYSQL_ROOT_PASSWORD=root -e MYSQL_DATABASE=kumite
   -e MYSQL_USER=kumite -e MYSQL_PASSWORD=kumite-secret mysql:8.4`, in `run/plugins/Kumite/config.yml`
   `type: mysql`, `port: 3307`, `password: "kumite-secret"` setzen, Server starten.
6. Automatisiert: Konsolen-Befehle lassen sich per stdin an `java -jar paper.jar --nogui` schicken
   (nach „Done (“ warten, am Ende `stop`).
7. Ab M1: Bot-Szenarien in `tools/bot` (Mineflayer, nur 1.21.4 – Mineflayer kann bis 26.1) gegen einen lokalen
   Server mit `online-mode=false`, Flachwelt und `KumiteBot` als OP. Danach Server neu starten und
   `npm run m1:after-restart`. Für Zeitmessungen `debug.enabled: true` mit Kategorie `arenas`: jede Kopie loggt
   „max x ms/tick“, langsame Ticks werden mit Job und GC-Anteil gemeldet.
8. Neueste Version per Konsole: Arena/Kit-Dateien vom 1.21.4-Server übernehmen, `kumite arena pool build <arena> 10`,
   `mspt`, `kumite arena verify <slot>`.

## Projektstruktur

```
build-logic/        Convention-Plugin kumite.java-conventions (Toolchain, Encoding, JUnit)
gradle/             Wrapper und libs.versions.toml (einzige Quelle für Versionen)
kumite-api/         Öffentliche API für andere Plugins (nur Interfaces/Events)
kumite-core/        Reines Java, keine Bukkit-Imports, voll unit-getestet
kumite-web/         Webseiten (Vite + React + TypeScript), landen als web/ im Plugin-JAR
kumite-paper/       Paper-Plugin
  src/main/java/gg/kumite/paper/
    arena/     Vorlagen, Aufnahme, Instanz-Pool, Jobs, Journal-Listener, Entwurf, Test-Sitzungen, Befehle
    kit/       Kits (inkl. Standard-Kits), Layouts, Kit-Raum, Trims, Loadouts, Editor, Menüs, Befehle
    lobby/     Lobby-Position (lobby.yml), Hotbar je Zustand, Lobby-Schutz, Weltregeln, Doppelsprung, Spieler ausblenden, /kumite setlobby
    display/   Scoreboard (Seitenleiste, Leben unter dem Namen), Tab-Liste, Bestenlisten-Hologramme
    match/     Match-Ablauf (MatchService), Regeln/Stats (MatchListener), Zusammenfassung, Inventar-Ansicht, Zuschauer-Menü (LiveMenu), Spielerbefehle
    queue/     Warteschlangen (unranked, ranked, 2v2) + Menü
    ranked/    Ratings (Cache), Saisons, Bestenlisten, Anzeige von Gurt/Dan, /stats, /leaderboard, /kumite season
    duel/      Duell-Anfragen (1v1 und Party gegen Party) + Kit-Auswahl
    party/     Partys (PartyService), Befehle, Menüs, Party-Kämpfe (Split, FFA), Party-Chat
    clan/      Clans (ClanService: Cache, Mitglieder, Rollen, Chat, Tab-Tag, Rangliste), Clan-Kriege (ClanWarService), Menüs, /clan
    event/     Events (EventService: Turnier, Sumo-Event, King of the Hill), /event
    bot/       Übungs-Bots: Steuerung pro Tick (BotService), Waffenschaden, Menüs, /bot
    chat/      Chat-Format, Join-/Quit-Nachrichten, Willkommen
    web/       Webserver (WebServer), API-Modell, Daten (PaperWebData), Live-Stand (LiveSnapshots), Köpfe, Vorschaubilder/Karten, Meta-Tags, /profile
    hook/      Optionale Integrationen (PlaceholderAPI-Expansion; Klasse nur laden, wenn das Plugin da ist)
    menu/      Menü-Framework (Menu, MenuListener, Items)
    player/    Spielerzustand (Aktivitäten, Snapshots), Einstellungen (/settings), Legacy-Kampf, Join/Quit
    storage/   JDBC ohne Bukkit-Imports: Database, Migrationen, Repositories
    config/ message/ command/ scheduler/ util/
  src/main/resources/
    plugin.yml              Versionen/Libraries werden beim Build eingesetzt
    config.yml, knockback.yml, ranked.yml, menus.yml, hotbar.yml   Jede Option mit Kommentar
    messages/en.yml, de.yml Alle Texte (MiniMessage)
    db/migration/<dialect>/V<n>__<name>.sql   dialect = sqlite | mysql
tools/bot/          Mineflayer-Abnahmeszenarien (Node, nur lokal)
.github/workflows/  CI (Build bei jedem Push)
```

Daten im Plugin-Ordner: `config.yml`, `knockback.yml`, `ranked.yml`, `menus.yml`, `hotbar.yml`, `messages/`,
`kits/<id>.yml` + `.items` (+ `.room` = Kit-Raum-Pool), `arenas/<id>.yml` + `.blocks`, `lobby.yml`, `holograms.yml`,
`kumite.db`. Fehlt `kits/` bzw. `arenas/` beim Start, werden die
Standard-Kits (`DefaultKits`) bzw. -Arenen (`DefaultArenas`) installiert; `/kumite kit|arena defaults` ergänzt fehlende. Die Welt `kumite_arenas` gehört Kumite und wird bei jedem Start neu erzeugt.

Packages: `gg.kumite.api`, `gg.kumite.core.<bereich>`, `gg.kumite.paper.<bereich>`.

## Konventionen

- **Sprache:** Code, Identifier, Kommentare, Commits auf Englisch. Doku-Dateien (SPEC/PROGRESS/CLAUDE) auf Deutsch.
- **Commits:** Conventional Commits (`feat:`, `fix:`, `build:`, `test:`, `docs:`, `refactor:`, `chore:`, `ci:`), klein und thematisch.
- **Java 21**, `var` sparsam, `record`s für Werte, `final` Klassen wo sinnvoll, keine Lombok.
- **Keine statischen Singletons.** Services werden im Composition-Root (`KumitePlugin#onEnable` → `KumiteRuntime`)
  per Konstruktor verdrahtet.
- **kumite-core** darf weder Bukkit noch Paper noch Adventure importieren. Alles Bukkit-freie, das testbar sein soll,
  gehört dorthin (oder in `kumite-paper` in ein Package ohne Bukkit-Imports, z. B. `storage`).
- **Threads:** Main-Thread nie blockieren. DB-Zugriffe nur über `Database#executor()` / `CompletableFuture`,
  Datei-I/O nach dem Start async. Zurück auf den Main-Thread nur über den `Scheduler` (nie direkt `Bukkit.getScheduler()`).
- **Scheduling nur über `gg.kumite.core.scheduler.Scheduler`** bzw. `PaperScheduler` (Folia-Vorbereitung).
  Entity-/ortsgebundene Arbeit über `runForEntity`/`runAtLocation`, auch wenn Bukkit das heute ignoriert.
- **Texte nur über `MessageService`** und das `Message`-Enum. Keine hartkodierten Strings an Spieler.
  Neuer Text = Eintrag im Enum (mit Platzhalter-Namen) + in `messages/en.yml` **und** `messages/de.yml` (Test prüft das).
  Menü-Icons nutzen `MessageService#lines` (Zeile 1 = Name, Rest = Lore). Befehlshinweise im Text als `[name]`, nie `<name>`.
- **Theme-Tags** in Nachrichten statt Hex-Farben: `<primary>`, `<accent>`, `<text>`, `<muted>`, `<success>`, `<error>`,
  Verläufe über `<brand>`, `<shine>`, `<victory>`, `<defeat>`, `<frost>` (`theme.gradients`). Texte **normal schreiben**:
  die Small-Caps-Schrift macht der Renderer (`TextStyle`, `theme.small-caps`); `admin.*`-Meldungen, Platzhalter-Werte
  und `/befehle` bleiben normal. Design der Menü-Items: Name, Trennlinie, `▪`-Werte, `▸ Klick …`-Hinweise.
- **Configs:** Jede Option in der YAML kommentieren. Neue Keys einfach in die Default-Datei im JAR schreiben –
  `YamlMerger` ergänzt sie beim Nutzer. Umbenennungen brauchen eine Config-Migration (`config-version`).
  Nutzerdefinierte Sammlungen (z. B. Knockback-Profile) als *opaque* markieren, damit gelöschte Einträge nicht zurückkommen.
  Geänderte Standardwerte in `messages/*.yml`, `menus.yml` und `hotbar.yml` erreichen Installationen, die den alten
  Wert nie geändert haben, über `defaults-history.json` (`YamlUpgrader`): nach jeder Änderung
  `./gradlew :kumite-paper:updateDefaultsHistory` und die Datei committen (`DefaultsHistoryTest` erzwingt es).
  `config.yml`-Werte werden nie automatisch geändert (Einstellungen, keine Texte).
- **Datenbank:** Schemaänderungen nur als neue Migration (`V<n+1>__…sql`) **für beide Dialekte**; bestehende Migrationen
  nie ändern (Checksumme wird geprüft). Neue Migration in `Migrations.ALL` eintragen.
- **Libraries:** Große Libraries (JDBC-Treiber, HikariCP) über `libraries:` in der `plugin.yml`, nicht shaden.
  Alles, was doch geshadet wird, **muss relocated** werden (`gg.kumite.libs.*`) – `verifyPluginJar` bricht sonst den Build.
- **Nur Paper-API**, kein NMS, keine Reflection-Hacks. Kompiliert wird gegen die niedrigste unterstützte API (1.21.4).
  Neuere API nur mit Laufzeit-Prüfung und Fallback.
- **Schwere Main-Thread-Arbeit** (Blöcke setzen/prüfen) nur als `TickBudget.Job` über den `ArenaService`: Jobs prüfen die
  Deadline oft und setzen Blöcke mit `applyPhysics = false`.
- **Periodische Arbeit pro Spieler** (Anzeigen, Texte) über die Ticks verteilen statt alle Spieler in einem Tick
  (`ScoreboardService`: ein Zwanzigstel pro Tick, gleiche Zeilen pro Runde einmal rendern). Mit 200 Spielern machte die
  Seitenleiste sonst jeden 20. Tick ~40 ms (M8).
- **Arena-Welt:** jede Blockänderung dort muss entweder durch `ArenaListener` ins Journal einer aufzeichnenden Instanz
  laufen oder abgebrochen werden. Neue Blockänderungs-Events dort ergänzen. Sicht-/Simulationsdistanz und Raster
  (`arenas.view-distance`, `simulation-distance`, `slot-spacing`) sind auf viele parallele Matches ausgelegt (M8);
  Gamerules der Welt in `ArenaWorld#create` (Locator-Bar aus). Leere Kopien über `warm-instances` gibt
  `arenas.idle-release` nach Leerlauf frei (Tickets weg, Slot leer; beim nächsten Bau werden alte Blöcke geräumt).
- **Menüs:** von `Menu` ableiten; Klicks sind standardmäßig abgebrochen. Eigenes Inventar nur mit `allowsOwnInventory()`.
  Layout immer aus `menus.yml` über `MenuLayouts#get("name")`: `layout.rows(…)`, `layout.content(…)` für Listen,
  `button/item(layout, "slot-name", fallback, …)` für Einzelknöpfe, am Ende `fill(layout)` (Rahmen + Füllung). Neues
  Menü = Eintrag in `menus.yml` **und** in der Liste von `MenuAndHotbarConfigTest`. Alle Menüs sind **6 Reihen** hoch
  (Test prüft das): Kopf-Icon auf 4, Inhalt in den Reihen 1–4 mit `center: true` (Listen mittig), Navigation unten
  (zurück auf 49). Die Spiel-Menüs (Unranked, Ranked, 2v2, Bot) tragen unten die Reiter von `PlayTabs`; Reiter und
  Profil-Knöpfe öffnen andere Menüs über deren Befehl (`performCommand`), nicht über direkte Verweise. Jeder Knopf gibt Feedback über
  `Click`: `feedback(Feedback.SUCCESS|ERROR|NAVIGATE|TOGGLE_ON|TOGGLE_OFF)`, `pulse()`, `deny(text)`; `quiet()`, wenn eine
  Nachricht mit eigenem Sound folgt. Ohne Angabe spielt der normale Klick-Sound.
- **Hotbar:** Lobby-Hotbar bewusst luftig: Kämpfe links (0–2), Party Mitte (4), Live-Matches 6, Eigenes rechts
  (Kit-Editor 7, Profil 8); Party-Hotbars halten Party auf 4 und Kit-Editor auf 7. Items kommen aus `hotbar.yml` (Texte `hotbar.<zustand>.<id>` in allen Sprachen, Test prüft das). Nach
  Zustandswechseln setzt `LobbyService#refreshHotbar` die passende Hotbar (läuft über `PlayerStateService#onChange`).
  Inventare, die zu Kits werden, nie ohne `HotbarService.isHotbarItem`-Filter übernehmen.
- **Kit-Regeln** (`KitRules`, `KitRule`): neue Regel = Feld in `KitRules` (+ `with…`), Eintrag in `KitRule` (Format,
  Anwenden, Menü-Typ), Zeile mit Kommentar in der Vorlage von `KitYaml`. Sonderregeln wirken in `MatchListener` und für
  Bots in `BotService`: `win-condition: hits` (Boxing, Treffer ohne Schaden), `soup` (Suppe heilt sofort), `spleef`
  (Schnee der Arena abbaubar, ohne Drops – sonst sind nur selbst gesetzte Blöcke abbaubar).
- **Was ein Spieler für ein Kit bekommt**, immer über `Loadouts#items` (Layout bzw. Kit-Raum-Anordnung + Trim) –
  Match-Ausrüstung und Vorschau nutzen denselben Weg.
- **Anzeige-Listener** (`PlayerStateService#onChange`, `SettingsService#onChange`) laufen mitten in Match- und
  Warteschlangen-Übergängen: nur Anzeige aktualisieren, Fehler abfangen (`KumiteRuntime#guarded`).
- **Spielerzustand:** Abstecher aus der Lobby (Kit-Editor, Arena-Test) nutzen `PlayerStateService.begin/end`
  (Snapshot, Wiederherstellung bei Quit/Stopp). Spielaktivitäten (Warteschlange, Match, Zuschauen) nutzen
  `enter/transfer/exit` ohne Snapshot und enden immer über `LobbyService.send` in der Lobby.
- **Matches:** jeder Weg endet in `MatchService#cleanup` (Lobby, Arena-Freigabe). Neue Abbruchgründe über
  `MatchCore` (`leave`, `timeout`, `abort`) führen, nie Spieler direkt teleportieren. Neue Match-Arten über
  `MatchService#start(teams, kit, origin, MatchMode, ranked)`; Startpositionen kommen aus `SpawnLayout`
  (`Match#spawnOf`), nie aus `arena.spawn(team)` direkt. Nur 1v1 ist ranked.
- **Clans:** Mitgliedschaft nur über `ClanService`; Clans sind unveränderliche Objekte in Concurrent-Maps (Lesen von
  jedem Thread: Chat, Web, Platzhalter), Änderungen auf dem Main-Thread, Schreiben im Hintergrund über `ClanRepository`.
  Clan-Farbe aus `ClanColor` (benannte Farben), den Tag im Clan-Farbton immer über `ClanService#tag` einsetzen;
  Tag über dem Kopf = Teams `kc_<tag>` in jedem Spieler-Scoreboard (`ScoreboardService#refreshNameTags`).
  Clan-Kriege über `ClanWarService`: Duelle sind normale ungewertete 1v1-Matches (`Match.Origin.CLAN_WAR`), das
  Ergebnis kommt über `MatchService#onEnd` (und `onCleanup`, falls ein Duell nie startet). Neue Kriegs-/Clan-Wege
  prüfen Party (nur gemeinsam) und `PlayerStateService#isBusy`.
- **Events** über `EventService` (eins zur Zeit): Wartende sind in `Activity.EVENT` (eigene Hotbar `event` mit
  Verlassen-Item), Kämpfe sind normale ungewertete Matches (`Match.Origin.EVENT`), Ergebnisse über
  `MatchService#onEnd`/`onCleanup`; nach jedem Kampf kommen alle noch Beteiligten zurück in `EVENT`. `/leave` erreicht
  das Event über `MatchCommands#addLeaveHandler`. Der Baum kommt aus `core.event.Bracket`, die Web-Daten aus dem
  Schnappschuss `EventService#live` bzw. der JSON-Spalte in `events`. King of the Hill startet mit
  `SpawnLayout.Shape.RING`.
- **Partys:** Mitgliedschaft nur über `PartyService`; Änderungen melden sich über `PartyService#onChange` (Hotbar,
  Seitenleiste, 2v2-Gruppen). Party-Mitglieder kämpfen nur gemeinsam – neue Warteschlangen/Duelle müssen das prüfen.
- **Match-Ergebnisse** (Record, Ratings, Stats) nur über `MatchRepository#save(MatchResult)`: eine Transaktion, und
  alle Ergebnisse strikt nacheinander. Ratings/Stats von Online-Spielern liegen im `RatingService`-Cache (Laden beim
  Join nach `MatchRepository#flushed`), Bestenlisten im `LeaderboardService` – Menüs und Platzhalter lesen nie direkt
  aus der DB.
- **Übungs-Bots** sind Match-Teilnehmer ohne Spieler (`Match#markBot`): Start über `MatchService#startBot`, Spawn und
  Aufräumen über die Hooks `onRoundStart`/`onCleanup`, Ausscheiden über `MatchService#eliminateBot`. `MatchMode.BOT`
  wird nie gespeichert und nie gewertet. Bot-Entities sind nicht persistent und tragen das Tag `kumite_bot`.
- **Web:** nur lesend (GET/HEAD); jeder Pfadteil und Parameter geht zuerst durch `WebInput` (Regex, nie
  „reparieren“). `WebData` wird von Web-Threads aufgerufen: nur Datenbank, Concurrent-Caches, Settings-Supplier oder
  Kopien vom Main-Thread (`PaperWebData#refresh`, `LiveSnapshots` jede Sekunde), die Lese-Methoden des `ClanService`
  (Concurrent-Cache) – nie direkt `KitService` o. Ä. Keine IPs/Config ins JSON. Texte der
  Seitenköpfe und Vorschaubilder als `web.*`-Nachrichten (ohne Small Caps), die Oberfläche selbst in
  `kumite-web/src/i18n.ts` (en/de). Neue API-Felder in `WebModel` **und** `kumite-web/src/api.ts`. Design der Seiten
  (D111): flach, 1-px-Linien, 4 px Ecken, kleine eckige Tags, Linien-Icons aus `lucide-react` über `<Icon>` (12–14 px),
  Farbquadrate (`.swatch`) für Kits und Gürtel – keine Verläufe, Glows, Unschärfe oder Pillen. Vorschaubilder im
  selben Stil.
- **Platzhalter/Admin-MiniMessage:** `MessageService.formatted` fügt den Wert als eigene Komponente ein (keine
  auslaufenden Farben). Für bereits gerenderte Teile `MessageService.component` nutzen.

## Stolperfallen

- **Paper-Versionen:** Seit 2026 versioniert Minecraft als `26.x`. Paper 26.x braucht **Java 25** zur Laufzeit,
  1.21.x läuft mit Java 21. Das Plugin wird mit Java 21 als Ziel kompiliert und läuft auf beiden.
- `api-version` in der `plugin.yml` ist `1.21.4` → Server unter 1.21.4 lehnen das Plugin bewusst ab.
- Paper bringt eigene sqlite-jdbc/mysql-Treiber mit (1.21.4: sqlite-jdbc 3.47.0.0, mysql-connector-j 9.1.0);
  der `libraries:`-Classloader fragt zuerst den Server (parent-first), also gewinnen diese. Welcher Treiber
  geladen wurde, zeigt die Debug-Kategorie `storage` beim Start (`debug.enabled: true` in der Config).
- Das JAR trägt `paperweight-mappings-namespace: mojang` im Manifest, sonst remappt Paper 1.21.x es beim Start.
- Die Windows-Konsole zeigt `·`/`–` in Logs evtl. als `?` – `logs/latest.log` ist korrekt UTF-8.
- `processResources` expandiert nur `plugin.yml` und `kumite-build.properties`. In anderen Ressourcen `${…}` ist
  also sicher (MiniMessage nutzt ohnehin `<…>`).
- Brigadier-`requires(...)` wird beim Senden des Befehlsbaums ausgewertet. Nach Rechte-Änderungen
  `player.updateCommands()` aufrufen.
- SQLite läuft mit genau einer Verbindung (Pool-Größe 1) und WAL. Kein paralleles Schreiben erwarten.
- MySQL führt DDL nicht transaktional aus: Eine fehlgeschlagene Migration kann halb angewendet sein.
  Migrationen deshalb klein halten (eine Änderung pro Datei, wo möglich).
- Unter Windows `core.autocrlf=true`: `.gitattributes` erzwingt LF im Repo, `gradlew.bat` bleibt CRLF.
  `gradlew` ist im Index als ausführbar markiert (`git update-index --chmod=+x`), sonst scheitert die CI.
- Git Bash wandelt Argumente wie `/c` in Pfade um (`cmd /c …` wird zu `cmd C:/ …`). Für Windows-Programme mit
  Schrägstrich-Optionen PowerShell nutzen oder `MSYS_NO_PATHCONV=1` setzen.
- Paper-Repo im Version-Catalog-Filter: neben `io.papermc` auch `com.mojang` (Brigadier) und `net.md-5` zulassen.
- **Gamerules** nie über `GameRule.XYZ`-Konstanten setzen: 1.21.11 hat sie umbenannt, auf 26.x fehlen manche
  (`SPAWN_CHUNK_RADIUS`). Immer `util.GameRules.set(world, wert, "neuer_name", "alterName")`.
- Die erste Nutzung mancher Paper-Pfade (Text-Umwandlung für Schilder) kostet ~50 ms – solche Pfade beim Start
  vorwärmen (`BlockEntityCodecs.warmUp`), sonst landet das in einem Tick.
- SnakeYAML liest unquotierte ISO-Zeitstempel als `Date`. In generierten YAML-Dateien Zeitstempel quoten.
- `TickBudget`-Futures werden im Tick abgeschlossen: Folgearbeit in `thenApply`/`whenComplete` zählt zum Tick. Teures
  mit `…Async(io)` auslagern.
- Mineflayer macht aus Papers Actionbar-Paket kein Event; die Bot-Skripte lesen das Paket `action_bar` selbst
  (Titel ebenso über `set_title_text`/`set_title_subtitle`).
- Spieler nie per `PlayerMoveEvent#setTo(from)` in der Luft festhalten – der Server kickt sie wegen „floating“.
  Grenzen nur seitlich bremsen, Fallen durchlassen.
- Menü-Icons zeigen Zahlen über `Items#amount` (setzt bei Nicht-Stapelbarem die Komponente `max_stack_size`).
- **Kein Legacy-Kampf** (auf Wunsch entfernt, D100): Spieler kämpfen immer mit Angriffs-Cooldown. Bots halten ihn
  über `AttackCooldown` ein (Schaden × (0,2 + 0,8 · Aufladung²), Schärfe × Aufladung, Angriffstempo je Waffe in
  `BotWeapons`). Attribute nie am Basiswert ändern (würde mit dem Spieler gespeichert);
  `AttributeInstance#getDefaultValue` ist ab 26.1 veraltet.
- Lokale Bot-Server brauchen `difficulty peaceful`, sonst töten Mobs wartende Bots in der Lobby.
- Ist Port 25565 belegt (z. B. ein eigener Server des Nutzers), den Testserver auf einen anderen Port legen und den
  Bots `KUMITE_PORT` mitgeben – fremde Prozesse nie beenden.
- PlaceholderAPI ruft Platzhalter teils von fremden Threads ab: Caches dafür sind `ConcurrentHashMap`s bzw. Schnappschüsse
  (`QueueService#counts`).
- `Material#isItem()`/`#isAir()` brauchen die Server-Registries (Unit-Tests und Config-Lesen haben keine) – dort nur nach
  Namen prüfen (`HotbarSettings.isAir`), `isItem()` erst zur Laufzeit.
- YAML 1.1: Schlüssel wie `on`, `off`, `yes`, `no` werden zu Booleans – nie als Pfad in Nachrichten-/Config-Dateien.
- Scores von Health-Objectives sind schreibgeschützt und erscheinen erst nach der ersten Lebensänderung → Leben unter
  dem Namen ist ein Dummy-Objective, das Kumite selbst füllt.
- `Scoreboard#clearSlot` entfernt das Objective beim Client komplett; der Bot sieht dann `scoreboard_objective` mit
  `action 1`, kein leeres Anzeige-Paket.
- Im Zuschauermodus zeigt der Client keine Hotbar – Hotbar-Items für Zuschauer wirken dort nicht.
- Void-Rettung per `PlayerMoveEvent#setTo(lobby)`, nicht per zusätzlichem Teleport im Move-Event.
- Neue Standard-Kits/-Arenen erreichen bestehende Installationen nur über `/kumite kit defaults` bzw.
  `/kumite arena defaults`; neue Kit-Regeln fehlen in alten Kit-Dateien und gelten dort mit dem Standardwert (`false`).
- Hologramm-Entities sind nicht persistent (`setPersistent(false)`): Sie verschwinden beim Chunk-Entladen und werden
  vom `HologramService` neu gespawnt – nie auf ihre dauerhafte Existenz verlassen.
- Verläufe zerlegen Text in eine Komponente pro Buchstabe – Tests und Bots vergleichen deshalb den Klartext
  (`PlainTextComponentSerializer` bzw. `plainText` im Bot), nie das rohe JSON. Bots laufen mit `theme.small-caps: false`.
- Der YamlMerger ergänzt nur fehlende Schlüssel; unveränderte alte Standardtexte, Layouts und Hotbar-Zustände ersetzt
  danach der `YamlUpgrader` (Historie). Was der Admin geändert hat, bleibt – auch wenn es zufällig einem sehr alten
  Standard gleicht, wird es ersetzt (in der Praxis nie).
- `<prefix>` ist in allen Nachrichten das Kumite-Präfix – eigene Platzhalter nie `prefix` nennen (Chat nutzt `<rank>`).
- `hotbar.yml`: Zustände sind *opaque* – ein neues Item in einem bestehenden Zustand erscheint bei bestehenden
  Installationen nur, wenn der Zustand dort unverändert ist (dann über die Historie); sonst von Hand ergänzen.
- Mannequins (Bots mit Spieler-Look) gibt es erst ab 1.21.9: Typ nur über
  `Registry.ENTITY_TYPE.get(NamespacedKey.minecraft("mannequin"))` holen, sonst Zombie mit `Mob#setAware(false)`.
  Treffer der Bots über `target.damage(schaden, body)` – so gibt es Vanilla-Rückstoß und das Event nennt den Bot.
- Gamerule-Namen ab 1.21.11: `advance_time`, `advance_weather`, `spawn_mobs` (vorher `doDaylightCycle`, `doWeatherCycle`,
  `doMobSpawning`) – im Bot-Test auf 1.21.11 geprüft.
- Paper-Chat mit eigenem Renderer: Mineflayer liefert im `message`-Event den signierten Rohtext; was Clients anzeigen,
  steht in `message.unsigned`.
- Mineflayer ab 1.21.9: `entity_velocity` ist ein `lpVec3`, Mineflayer teilt trotzdem durch 8000 – eigene
  Geschwindigkeit (Doppelsprung, Rückstoß) wirkt beim Bot nicht. Tests prüfen dort das Paket.
- JSON der Web-API mit `serializeNulls()`: sonst fehlen `null`-Felder und das Frontend bekommt `undefined`.
- Version-Catalog: ein Alias `node` neben `node-gradle` macht `libs.versions.node` zur Gruppe – deshalb `nodejs`.
- Playwright/Chrome meldet bei einer Seite mit Status 404 nie „networkidle“ – auf den Inhalt warten.
- Vorschaubilder brauchen eine Schrift: `Font.createFont` mit der Inter aus `og/`; auf Servern ohne Schrift-Support
  werden die Bilder ohne Text gezeichnet (Warnung im Log), nie ein Fehler.
- `sun.net.httpserver.maxReqTime/maxRspTime` setzt Kumite nur, wenn sie leer sind (gegen langsame Verbindungen).
- **Plugin-Chunk-Tickets** (`addPluginChunkTicket`, Level 31) halten einen Ring von ~13 Chunks teilweise erzeugter
  Chunks (je 24 Sektionen) geladen: ~27 MB pro Arena-Kopie bei 1024 Blöcken Abstand. Eng liegende Kopien teilen den Ring
  – deshalb `slot-spacing` 256. Einen kleineren Ticket-Level gibt die API nicht her.
- **Locator-Bar (ab 1.21.6):** jeder Spieler ist Wegpunkt für alle in derselben Welt, n² Updates pro Bewegung – mit 200
  Spielern in einer Welt stand der Server (Watchdog). In Kumite-Welten per Gamerule `locator_bar`/`locatorBar` aus.
- 1.21.11 setzt den Angriffs-Cooldown beim Schwung-Paket zurück: Clients/Tests schicken erst den Angriff, dann den
  Schwung (wie das Spiel).
- JDK-Werkzeuge (`jcmd`, `javap`, `jfr`) liegen nicht im PATH (nur der `javapath`-Shim): Pfad über
  `java -XshowSettings:properties -version` → `java.home`. Profile per JFR, nicht mit dem spark-Profiler (lädt hoch).
- `MatchService#onEnd` läuft nur für entschiedene Matches (auch Abbrüche mit `end`); ein Match, dessen Arena nie
  bereit wurde, geht direkt in `cleanup` – wer auf das Ende eines Matches wartet, hört auch auf `onCleanup`.
- `paper chunkinfo <welt>` zeigt geladene/tickende Chunks pro Welt – hilfreich bei Lastfragen.
- Alle-gegen-alle auf einer Arena mit zwei Spawns stellt die Spieler auf die Linie zwischen den Spawns – bei ungerader
  Zahl steht einer genau in der Mitte. Wo die Mitte etwas bedeutet (King of the Hill), `SpawnLayout.Shape.RING` nutzen.
- Beim Schreiben von Skripten über das Bash-Tool können `\n`-Escapes in Heredocs zu echten Zeilenumbrüchen werden – Skripte mit
  Backslashes per Write-Tool als Datei anlegen.
