# PROGRESS – Kumite

Stand pro Milestone, offene Punkte, Entscheidungen mit Begründung und Ideen für später.

| Milestone | Status |
|---|---|
| M0 – Fundament | ✅ fertig (2026-09-23), abgenommen |
| M1 – Kits und Arenen | ✅ fertig (2026-09-23), abgenommen |
| M2 – Matches und Warteschlangen | ✅ fertig (2026-09-24), abgenommen |
| M3 – Ranked, Stats und Saisons | ✅ fertig (2026-09-24), abgenommen |
| M4 – Lobby, Menüs, Scoreboard, Kosmetik | ✅ fertig (2026-09-26), abgenommen (Design gilt dauerhaft) |
| M5 – Partys und 2v2 | ✅ fertig (2026-09-26), Abnahme ausstehend |
| M5b – Public-Test-Paket (Bots, Chat, Lobby) | ✅ fertig (2026-09-26), Abnahme ausstehend |
| M6 – Web-Profile und Match-Seiten | ✅ fertig (2026-09-27), Abnahme ausstehend |
| M7 – Mehr Kits, Live, Rating-Verlauf, Spielerkarte | ✅ fertig (2026-09-27) |
| M8 – Lastprobe | ✅ fertig (2026-09-27) |
| M9 – Clans | ✅ fertig (2026-09-27), offene Punkte behoben |
| M10 – Events und Turniere | ✅ fertig (2026-09-30), Abnahme ausstehend |

---

## M0 – Fundament

### Aufgaben

- [x] Repo, `.gitignore`, `.gitattributes`, `.editorconfig`
- [x] `SPEC.md`, `CLAUDE.md`, `PROGRESS.md`
- [x] Gradle-Wrapper 9.7.1, Version-Catalog, Convention-Plugin, Module api/core/paper
- [x] Shadow (ein Plugin-JAR, Relocation-Prüfung `verifyPluginJar`), run-paper (`runServer` 1.21.4, `runServerLatest` 26.2)
- [x] core: `Scheduler`/`TaskHandle`, `KumiteLogger`/`DebugCategory`, `Durations`, `YamlMerger` + Tests
- [x] paper: Lifecycle (`KumitePlugin` → `KumiteRuntime`), Config mit Auto-Update, Messages (en/de), `BukkitTaskScheduler`
- [x] Storage: HikariCP (SQLite/MySQL/MariaDB), `MigrationRunner`, V1 (`players`), Tests inkl. Testcontainers
- [x] Befehle `/kumite`, `/kumite version|reload|debug [kategorie|all|off]`, Rechte in `plugin.yml`
- [x] CI-Workflow `.github/workflows/build.yml`
- [x] Abnahme auf Paper 1.21.4 (Java 21) und 26.2 (Java 25)

### Abnahme

| Kriterium | Ergebnis | Nachweis |
|---|---|---|
| `./gradlew build` grün, genau ein Plugin-JAR | ✅ | 67 Tests grün; einziges JAR mit `plugin.yml`: `kumite-paper/build/libs/Kumite-0.1.0-SNAPSHOT.jar` (≈100 KB, 53 Klassen, alle unter `gg/kumite/`) |
| Start ohne Warnungen, `/kumite version` + `reload` | ✅ | 1.21.4 und 26.2: keine Warnung von Kumite. Übrige Log-Warnungen stammen vom EULA-Flag der Testserver, von Paper selbst (joml `Unsafe` auf 26.2) und vom Terminal |
| Migrationen: 1. Start läuft, 2. Start nichts doppelt; MySQL umschaltbar | ✅ | SQLite: „1 migration(s) applied“ → „up to date“. MySQL 8.4 live per `storage.type: mysql` (Neustart: „up to date“, eine Zeile in `kumite_schema_migrations`). MySQL 8.4 + MariaDB 11.4 zusätzlich per Testcontainers |
| Fehlende Config-Option wird ergänzt, Werte bleiben | ✅ | Unit-Test + echter Neustart auf 26.2: `debug` und `storage.pool.max-lifetime` samt Kommentaren ergänzt, geänderte Werte/Kommentare unverändert (Diff enthält nur Zusätze). Gilt auch für Nachrichten-Dateien |
| CI baut bei jedem Push | ✅ | Repo https://github.com/yDulli/kumite (privat). Run #1 auf GitHub Actions grün (inkl. MySQL/MariaDB-Tests über Testcontainers) |

### Messwerte

| Messung | Wert |
|---|---|
| Plugin-Aktivierung, 1.21.4, erster Start (inkl. SQLite-Migration) | ≈ 325 ms |
| Plugin-Aktivierung, 26.2, erster Start | ≈ 195 ms |
| Plugin-Aktivierung mit MySQL 8.4 (erster / zweiter Start) | ≈ 600 / 400 ms |
| `/kumite reload` (Dateien async, Anwenden auf Main-Thread) | ≈ 100 ms |
| Plugin-JAR | ≈ 100 KB |

### Entscheidungen

| # | Entscheidung | Begründung |
|---|---|---|
| D1 | **Untergrenze Paper 1.21.4** (`api-version: '1.21.4'`, kompiliert gegen `paper-api:1.21.4-R0.1-SNAPSHOT`) | 1.21.3 hat Attribute umbenannt (`GENERIC_ATTACK_SPEED` → `ATTACK_SPEED`, Registry statt Enum) – das brauchen wir für Legacy-Kampf; 1.21.2+ hat das Item-Komponenten-System umgebaut; 1.21.4 war die langlebige 1.21-Version. Senken ginge später, kostet aber Kompatibilitäts-Code |
| D2 | **Neueste getestete Version: 26.2** (stabil) | 26.3 ist bei PaperMC noch ALPHA. Wird getestet, sobald stabil |
| D3 | **Eigener textbasierter `YamlMerger`** für Config-Updates statt `YamlConfiguration#save` oder BoostedYAML | Garantiert: Werte, Kommentare, Quotes, Reihenfolge und Einrückung des Nutzers bleiben byte-genau erhalten; keine geshadete Library; in `kumite-core` voll testbar. Nutzer-Sammlungen (z. B. Knockback-Profile) werden als *opaque* markiert, damit gelöschte Einträge nicht zurückkommen |
| D4 | **`messages/<sprache>.yml`** (en, de) statt einer `messages.yml`; `language:` in `config.yml` | Spec verlangt zwei Sprachen. Eigene Sprachen: `en.yml` kopieren; fehlende Keys werden aus Englisch ergänzt |
| D5 | **Theme-Farben in `config.yml`** (`theme:`), Nachrichten nutzen Tags `<primary>`, `<accent>`, `<text>`, `<muted>`, `<success>`, `<error>` | Eine Quelle für alle Sprachen und später das Web (M6); Farbwechsel ohne jede Nachricht anzufassen |
| D6 | Nachricht = Text **oder** Abschnitt mit `chat`/`actionbar`/`title`/`subtitle`/`sound` | „Premium-Gefühl“: Feedback-Kanal und Sound pro Nachricht konfigurierbar. Konsole bekommt Actionbar/Titel als Chat, wenn es keinen Chat-Teil gibt |
| D7 | **Tabellen-Präfix `kumite_`** (konfigurierbar) | Generische Namen wie `players`/`matches` kollidieren in geteilten MySQL-Datenbanken |
| D8 | Zeitstempel als `BIGINT` (Epoch-ms), UUID als `CHAR(36)` (MySQL: `ascii_bin`) | Portabel zwischen SQLite/MySQL, lesbar bei Admin-Abfragen; Größenunterschied zu `BINARY(16)` bei unserer Datenmenge vernachlässigbar |
| D9 | `schema_migrations` zusätzlich mit `name`, `checksum`, `execution_ms` | Geänderte Migrationen werden erkannt (Warnung), DB neuer als Build → Start wird verweigert (Schutz vor Downgrade-Schäden) |
| D10 | Migrationen als SQL-Dateien **pro Dialekt** (`sqlite`, `mysql`; MariaDB nutzt `mysql`) | Explizit statt generiertem SQL; Test prüft, dass jede Migration für jeden Dialekt existiert |
| D11 | V1 legt nur `players` an; weitere Tabellen kommen mit dem Milestone, der sie nutzt | Scope-Disziplin; Schema wird zusammen mit dem Feature entworfen |
| D12 | SQLite mit genau **einer Verbindung**, WAL, eigener DB-Thread | Kein `SQLITE_BUSY`, trotzdem nicht-blockierend für den Main-Thread |
| D13 | JDBC-Treiber und HikariCP über `libraries:`; MySQL → Connector/J, MariaDB → MariaDB Connector/J | Nicht shaden (Treiber mit Natives lassen sich nicht sauber relocaten). Paper liefert eigene sqlite/mysql-Treiber mit, die per parent-first-Classloading gewinnen – unsere sind Fallback |
| D14 | Config- und DB-Init **synchron in `onEnable`**, danach alles async (Reload liest Dateien async, wendet auf dem Main-Thread an) | Beim Serverstart läuft noch kein Tick und kein Spieler ist online; Kumite kann ohne Config/Schema nicht arbeiten |
| D15 | `Scheduler` (core) + `PaperScheduler` mit `runForEntity`/`runAtLocation`; `BukkitTaskScheduler` ist die einzige Klasse mit Bukkit-Scheduler-Zugriff | Folia-Vorbereitung: Entity-/Regions-gebundene Arbeit ist schon heute als solche gekennzeichnet |
| D16 | Manifest `paperweight-mappings-namespace: mojang` | Paper 1.21.x remappt das JAR sonst beim ersten Start (unnötig, da kein NMS). Empirisch geprüft: Remapping entfällt |
| D17 | `/kumite setlobby` noch nicht in M0 | Gehört zur Lobby-Logik (Spielerzustand, Teleports) – kommt mit M2/M4 |
| D18 | MySQL/MariaDB-Tests über Testcontainers (`disabledWithoutDocker`) | Echte Datenbanken statt Mocks; in der CI immer aktiv, lokal nur mit Docker |

### Abweichungen Spec ↔ echte API

- **Minecraft-Versionierung:** Seit 2026 heißen die Versionen `26.x`. Paper 26.x braucht **Java 25** zur Laufzeit, 1.21.x Java 21. Paper 1.21.x ist bei PaperMC seit 2026-06-15 „unsupported“, bleibt aber laut Spec Zielplattform.
- Ab 26.1 unterstützt Paper keine Spigot-gemappten (obfuskierten) Plugins mehr – für Kumite irrelevant (nur API), das Manifest-Attribut (D16) ist trotzdem gesetzt.
- `messages.yml` der Spec ist als `messages/<sprache>.yml` umgesetzt (D4).
- `schema_migrations` hat mehr Spalten als in der Spec (D9).
- Testcontainers 2.x: neue Pakete (`org.testcontainers.mysql.MySQLContainer`, `org.testcontainers.mariadb.MariaDBContainer`).

### Offene Punkte

- Paper **26.3** testen, sobald es stabil ist.
- HikariCP schreibt INFO-Zeilen („Starting…“, „Shutdown completed“) in die Konsole – keine Warnungen, aber Rauschen.
- Erster Start lädt ≈ 17 MB Libraries (u. a. protobuf für MySQL Connector/J); danach gecacht.
- MySQL/MariaDB führen DDL nicht transaktional aus → Migrationen klein halten.

---

## M1 – Kits und Arenen

### Aufgaben

- [x] core: `Kit`, `KitRules`, `KitRule` (typisierte Regeln inkl. Parsing), `KitLayout` (Permutation + Solver), `KnockbackProfile`
- [x] core: `ArenaTemplate` + `ArenaTemplateCodec` (Format „KMTA“ v1), `BlockJournal` + `LongHashSet`, `SlotGrid`, `ArenaPool`, `TickBudget`
- [x] Storage: Migration V2 `kit_layouts` (FK auf `players`), `PlayerRepository` (Upsert beim Join), `KitLayoutRepository`
- [x] Menü-Framework (`Menu`, `MenuListener`, `Items`), `PlayerSnapshot` + `PlayerStateService`
- [x] Kits: `/kumite kit create|edit|save|delete|list|rule|icon|preview`, Regel-Menü, `knockback.yml`, Dateien `kits/<id>.yml` + `.items`
- [x] Kit-Editor: `/kiteditor [kit]`, Auswahl-Menü, Editor (Speichern/Standard/Abbrechen), Vorschau, Layouts in der DB
- [x] Arenen: Entwurf mit Zauberstab, Spawns, Grenzen, Bauhöhe, Tags, Partikelvorschau, Aufnahme per Chunk-Snapshots, `arenas/<id>.yml` + `.blocks`
- [x] Instanzen: Void-Welt `kumite_arenas`, Slot-Raster, Pool (Wiederverwendung, Warm-up, Ersatz), Kopieren im Tick-Budget ohne Physik
- [x] Reset: Journal über alle Blockänderungs-Events, Entity-Aufräumen, Vollneubau bei Überlauf, Verifikation gegen die Vorlage
- [x] `/kumite arena create|pos1|pos2|spawn|bounds|buildlimit|tag|save|list|delete|info|pool` (+ `wand`, `cancel`, `try`, `verify`, `pool build`)
- [x] Build-Check gegen die neueste Paper-API (`compileAgainstLatestPaperApi`, Teil von `check`)
- [x] Bot-Szenarien (`tools/bot`, Mineflayer) für die Abnahme im Spiel

### Abnahme

| Kriterium | Ergebnis | Nachweis |
|---|---|---|
| Admin legt im Spiel in < 2 min ein Kit und eine Arena an | ✅ | Ablauf Arena: `create` → 2 Klicks mit dem Zauberstab → 2× `spawn` → `save` (6 Schritte); Kit: Inventar füllen → `kit create` → Regeln per Menü. Bot braucht 5,8 s (Arena) bzw. 0,3 s (Kit). Ein Mensch ist mit Laufen und Tippen deutlich unter 2 min – **bitte einmal selbst gegenprüfen** |
| `/kumite arena pool` zeigt Slots und Zustand | ✅ | Kopfzeile (belegt/max, bereit, belegt, im Aufbau, Budget, höchster Tick) + eine Zeile pro Slot (Zustand, Arena, Nutzungen) |
| 10 Instanzen ohne spürbaren Lag, Budget eingehalten und im Log messbar | ✅ | Pro Instanz eine Logzeile „Built slot #n … max x ms/tick (budget 3.00 ms)“ (Debug `arenas`) und eine Zusammenfassung. 1.21.4: 10 Instanzen in 4,6 s, max 2,08–2,36 ms/Tick. 26.2: 3,1 s, max 3,02 ms/Tick; Server-MSPT während des Baus Ø 1,2–2,0 ms |
| Slot nach Bauen, Abbauen, Lava und TNT exakt wie vorher | ✅ | Bot-Test: Turm gebaut, Boden + Fackel-Stütze abgebaut, Lava, 2× TNT. Reset stellte 76–80 journalisierte Blöcke her, **0 durch die Verifikation repariert**; `/kumite arena verify` danach: 8.463 Blöcke, 0 Abweichungen. Vollneubau-Pfad (Journal-Überlauf) ebenso: 0 Abweichungen |
| Kit-Layouts überleben einen Neustart | ✅ | Bot speichert Layout (Schwert Hotbar 0 → 8), Server-Neustart, Editor zeigt es wieder; „Standard“ setzt es zurück |
| Unit-Tests für Vorlagen-Format (Round-Trip) und Journal | ✅ | `ArenaTemplateCodecTest` (Round-Trip, 25 Zufallsvorlagen, Größe, Beschädigung/Version/Abschneiden), `BlockJournalTest` (Deduplikation, Spalten, Überlauf, Positionspacking weltweit, `LongHashSet` gegen `HashSet`) |

Zusätzlich: Arena und Kit vom 1.21.4-Server laufen unverändert auf 26.2 (Items per DataFixer hochgestuft, Instanzen 0 Abweichungen). 120 Tests grün (inkl. MySQL 8.4/MariaDB 11.4), 35/35 Bot-Checks.

### Messwerte

| Messung | Wert |
|---|---|
| 10 Instanzen einer 31×5×21-Arena (936 Blöcke), 1.21.4 | 4,6 s, max 2,1–2,4 ms Kumite-Arbeit pro Tick (Budget 3 ms) |
| dasselbe auf 26.2 | 3,1 s, max 3,02 ms/Tick; Server-MSPT Ø 1,2–2,0 ms (5-s-Fenster) |
| Reset nach Bau/Abbau/Lava/TNT (Journal) | 155–198 ms, 76–80 Blöcke, 0 Reparaturen |
| Reset per Vollneubau (Journal-Überlauf) | 238 ms |
| Verifikation einer Instanz (8.463 Blöcke) | 110–150 ms, verteilt im Tick-Budget |
| Arena speichern (Aufnahme + Schreiben) | 65–163 ms, Datei ≈ 1 KB |
| Plugin-Start inkl. Void-Welt | 1,0–2,0 s |
| Plugin-JAR | 335 KB |

### Entscheidungen

| # | Entscheidung | Begründung |
|---|---|---|
| D19 | **Kit-Layouts sind Permutationen** der Kit-Slots, gespeichert pro Kit-Revision (Hash der Items) | Ein Layout kann nie Items hinzufügen oder duplizieren. Ändert ein Admin die Items, verfallen alte Layouts automatisch; der Spieler bekommt einen Hinweis |
| D20 | Kit-Items als `ItemStack.serializeItemsAsBytes` in `kits/<id>.items`, Einstellungen als kommentiertes YAML | Papers Format ist versioniert und wird auf neueren Versionen per DataFixer hochgestuft (getestet 1.21.4 → 26.2). Das YAML bleibt lesbar und von Hand editierbar |
| D21 | **`kumite_arenas` wird bei jedem Start gelöscht und leer neu erzeugt**, nie gespeichert | Kein veralteter oder halb zurückgesetzter Zustand nach Abstürzen. Kopien entstehen beim Start neu (`warm-instances`, Standard 2 pro Arena) |
| D22 | Eigenes Vorlagen-Format „KMTA“ v1: Palette + RLE-Varints + GZIP + Hash | Kompakt (936 Blöcke ≈ 1 KB), schnell, prüfbar (Hash erkennt Beschädigung). Blöcke mit Zusatzdaten: Schilder, Banner, Köpfe. Kisteninhalte und Entities (Rahmen, Rüstungsständer) werden nicht übernommen |
| D23 | Reset = Journal + **Verifikation gegen die Vorlage** (Standard an) + Vollneubau ab 20.000 Änderungen | Das Journal deckt alle Events ab; die Verifikation fängt exotische Physik ab und meldet im Log, wenn sie etwas reparieren musste (bisher nie) |
| D24 | Ein gemeinsames Tick-Budget (FIFO) für alle Arena-Jobs, Deadline-Prüfung vor jedem geschriebenen Block | Die Gesamtlast pro Tick bleibt begrenzt, egal wie viele Kopien parallel entstehen |
| D25 | Arena-Welt geschützt: Blöcke ändern sich nur in aufzeichnenden Instanzen, Spieler bauen nur innerhalb der Grenzen und unter der Bauhöhe; Flüssigkeiten und Explosionen bleiben in der Instanz | Nichts kann aus einer Instanz herauswachsen oder unbemerkt verändert werden |
| D26 | Zusätzliche Admin-Befehle: `/kumite arena wand|cancel|try|verify`, `pool build`, `bounds 1|2|reset`; `/kumite kit rule <kit>` ohne Regel öffnet das Menü | `try` und `verify` machen den Reset von Hand prüfbar, `pool build` misst das Budget; `bounds` per Ecke ist mit dem Zauberstab eindeutiger als eine zweite Auswahl |
| D27 | **Kompatibilitäts-Build gegen die neueste Paper-API** in `check` | Fand sofort einen echten Absturz auf 26.2 (`GameRule.SPAWN_CHUNK_RADIUS` entfernt, Gamerules umbenannt). Gamerules werden jetzt per Name gesetzt (neuer Name, sonst alter) |
| D28 | Beim Start werden Schild-/Banner-Codecs einmal an einem Hilfsblock durchlaufen | Die erste Nutzung kostet ~50 ms und landete sonst in einem einzigen Tick der ersten Kopie |
| D29 | Menü-Texte kommen aus den Nachrichten-Dateien (Zeile 1 = Name, Rest = Lore) | Übersetzbar und anpassbar ab sofort; frei konfigurierbare Menü-Layouts folgen mit M4 |
| D30 | Bot-Abnahmetests mit Mineflayer in `tools/bot` (nur lokal, offline-mode) | Echte Spieleraktionen (Klicks, Bauen, Lava, TNT, GUI) statt Mocks; reproduzierbar für jeden Milestone |
| D31 | `players`-Zeile wird beim Join geschrieben (asynchron) | Nötig für den Fremdschlüssel von `kit_layouts`; das Layout-Speichern legt sie zur Sicherheit ebenfalls an |

### Abweichungen Spec ↔ echte API

- Minecraft 1.21.11 hat alle Gamerules umbenannt (`doDaylightCycle` → `advance_time` …), `spawnChunkRadius` gibt es auf 26.x nicht mehr. Die alten `GameRule`-Konstanten und `GameRule.getByName` sind auf 26.2 zum Entfernen markiert; 1.21.4 kennt die neue Registry noch nicht. Lösung: `GameRules`-Helfer mit Namenssuche (siehe D27).
- Auf 26.2 veraltet (noch funktionsfähig): `Skull#get/setPlayerProfile`, `ItemFlag.HIDE_ADDITIONAL_TOOLTIP`. `ItemFlag.HIDE_ITEM_SPECIFICS` fehlt auf 26.2 (wird nicht benutzt).
- Mineflayer unterstützt Minecraft bis 26.1: Bot-Tests laufen auf 1.21.4, 26.2 wird per Konsole geprüft.
- Die Spec nennt „Grenzen“ ohne Details: umgesetzt als eigener Quader (Standard = Arena + 8 Blöcke nach oben), in dem Spieler sich bewegen und bauen dürfen.

### Offene Punkte

- **Knockback-Profil und Legacy-Kampf** sind pro Kit setzbar und gespeichert; angewendet werden sie mit den Matches (M2). → in M2 umgesetzt.
- Die allererste Kopie nach Start oder Speichern kann einmalig ~6 ms in einem Tick brauchen (kalte JVM); alle folgenden Ticks bleiben im Budget.
- Kisteninhalte, Item-Rahmen, Rüstungsständer und Gemälde werden nicht in Vorlagen übernommen.
- Regel-Fehlermeldungen aus dem Core (z. B. „Use true or false“) sind englisch (nur für Admins sichtbar).
- Der Kit-Editor ordnet Hotbar und Inventar um; Rüstung und Zweithand bleiben wie im Kit.
- Das Performance-Ziel „100 parallele Matches“ wird mit spark gemessen, sobald es Matches gibt (M2/M3).

---

## M2 – Matches und Warteschlangen

### Aufgaben

- [x] core: `MatchCore` (Zustandsmaschine, Best-of-N, Aufgabe, Zeitlimit, Abbruch), `CombatStats`, `UnrankedQueue`, `DuelRequests`, `Ulid` + Tests
- [x] **Standard-Inhalte:** 7 Kits (NoDebuff, Debuff, BuildUHC, Sumo, Gapple, Archer, Classic) und 3 Arenen (Dojo, Sumo-Ring, Build-Feld), beim ersten Start installiert; `/kumite kit defaults`, `/kumite arena defaults`
- [x] Storage: Migration V3 `matches` + `match_players` (beide Dialekte), `MatchRepository` (eine Transaktion pro Match)
- [x] Lobby: `lobby.yml`, `/kumite setlobby`, Lobby-Zustand, Teleport beim Join
- [x] Spielerzustand: Aktivitäten Warteschlange/Match/Zuschauen (`enter/transfer/exit`), Legacy-Kampf als transienter Modifier
- [x] `MatchService`: Arena-Wahl nach Tags (bevorzugt fertige Kopie), Kit im eigenen Layout, Countdown mit Einfrieren, „Hajime!“/„Yame!“, Runden mit Arena-Wiederherstellung, Aufgabe, Zeitlimit, Abbruch beim Stopp, Aufräumen
- [x] `MatchListener`: Kit-Regeln (Hunger, Regeneration, Fallschaden, Bauen nur eigener Blöcke, Perlen-Cooldown, Sweep aus, Knockback-Profile), Ausscheiden (tödlicher Treffer, Void, Sumo-Fall), Statistiken
- [x] Warteschlange: `/queue [kit]` mit Live-Menü, Ping-Limit, Suchanzeige; `/leave`
- [x] Duelle: `/duel <spieler> [kit]` (Kit-Menü), `accept`/`deny`, Ablauf, Rematch
- [x] Zusammenfassung (eine Nachricht) mit Inventar-Knopf (`/matchinv`), Match-Link, Rematch-Knopf; Zuschauen per `/spectate`
- [x] Texte en/de, Config-Abschnitte `lobby` und `matches`
- [x] Bot-Szenario `tools/bot/m2-acceptance.mjs` (3 Bots)

### Abnahme

| Kriterium | Ergebnis | Nachweis |
|---|---|---|
| Zwei Spieler über die Warteschlange in < 1 s im Kampf (warmer Pool) | ✅ | Bot-Test, 1.21.4: vom `/queue` des zweiten Spielers bis beide in der Arena stehen **63 ms** bzw. **94 ms** (zwei Läufe). Danach folgt der Countdown (3 s, konfigurierbar) |
| Alle Abbruchfälle enden sauber, niemand hängt, Slot wird immer zurückgesetzt | ✅ | Bot-Test: Disconnect im Kampf (Sieg durch Aufgabe, Rejoin landet in der Lobby), `/leave` im Countdown (zählt als Niederlage), Zeitlimit (Unentschieden), `/stop` während eines Matches (als `aborted` gespeichert, nach Neustart beide in der Lobby). Jeder Slot danach zurückgesetzt (100–350 ms, 0 Reparaturen); `/kumite arena pool` am Ende: 6/6 bereit, 0 belegt |
| Zusammenfassung mit korrekten Zahlen, Record in der DB | ✅ | Echter Kampf zweier Bots, automatisch gegengeprüft: Treffer des Siegers = vom Verlierer gespürte Treffer + finaler Schlag (11 = 10 + 1), Treffer des Verlierers = vom Sieger gespürte (10 = 10), ausgeteilter Schaden des einen = erhaltener des anderen, Rest-Leben = Client-Anzeige. DB nach dem Lauf: 8 Matches mit den richtigen Gründen (victory, forfeit, timeout, aborted), je 2 Spieler mit Stats-JSON und Inventar. **Bitte einmal selbst im Spiel mit Tränken/Bogen gegenprüfen** (die Bots nutzen nur das Schwert) |
| Unit-Tests für Zustandsmaschine und Matchmaking grün | ✅ | `MatchCoreTest`, `UnrankedQueueTest`, `DuelRequestsTest`, `CombatStatsTest`, `MatchRepositoryTest` (SQLite + MySQL 8.4 + MariaDB 11.4) |

Zusätzlich: 153 Tests grün (0 übersprungen), 47/47 + 2/2 Bot-Checks auf 1.21.4. Upgrade-Test auf 26.2 mit M1-Daten:
Config und `de.yml` ergänzt, V3 angewendet, vorhandenes Kit/Arena unverändert, `defaults` installiert nur Fehlendes.

### Messwerte

| Messung | Wert |
|---|---|
| Warteschlange → beide in der Arena (fertige Kopie) | 63–94 ms |
| Arena-Reset nach einem Match (Journal + Verifikation) | 100–350 ms, 0 Reparaturen |
| Erster Start inkl. Installation der Standard-Inhalte (1.21.4) | 2,4 s; danach 6 Kopien in ≈ 4,2 s bei max 3,0 ms/Tick |
| Ein einmaliger Ausreißer | 6,3 ms Arena-Arbeit in einem Tick bei der allerersten Verifikation nach dem Start (kalte JVM, siehe M1) |
| Plugin-JAR | 476 KB |

### Entscheidungen

| # | Entscheidung | Begründung |
|---|---|---|
| D32 | **Standard-Kits und -Arenen** werden installiert, wenn `kits/` bzw. `arenas/` beim Start fehlen; `defaults` ergänzt nur fehlende IDs | Ein neuer Server ist sofort spielbar (Wunsch des Owners). Bestehendes wird nie überschrieben; Owner können alles ändern oder löschen. Die Arenen sind im Code generiert (keine Binärdateien im Repo) |
| D33 | **Lobby = Normalzustand:** Warteschlange, Match und Zuschauen nehmen keinen Snapshot, danach geht es immer in die Lobby (Inventar leer, volles Leben, Spielmodus aus der Config) | Spec-Annahme V1 (dedizierter Practice-Server). Kit-Editor und Arena-Test bleiben Abstecher mit Snapshot |
| D34 | Legacy-Kampf = **transienter** Attribut-Modifier auf Angriffstempo (+1020), Sweep-Schaden wird abgebrochen | Wird nie mit dem Spieler gespeichert, kann nach einem Absturz nicht hängen bleiben; kein veraltetes `getDefaultValue` |
| D35 | Tödlicher Treffer wird **abgebrochen** und zählt als Ausscheiden (kein Todesbildschirm, keine Drops); Totem funktioniert normal. Void/unter die Grenzen = ausgeschieden. `fall`-Kits (Sumo): Treffer machen 0 Schaden (Rückstoß bleibt), verloren 1,5 Blöcke unter dem tiefsten Spawn | Kein Respawn-Umweg, Inventar bleibt für die Zusammenfassung erhalten. Sumo entscheidet nur der Ring |
| D36 | Grenzen bremsen nur **seitlich und nach oben**, Fallen geht weiter | Erster Bot-Lauf: Festhalten in der Luft führte zum Kick („floating“). Der Sumo-Ring hat deshalb großzügige Grenzen |
| D37 | Runden (Best-of-N): Arena wird **zwischen den Runden** aus dem Journal wiederhergestellt, Zeitlimit gilt für das ganze Match | Gleiche Bedingungen in jeder Runde, ohne neue Instanz |
| D38 | **Rematch = gegenseitiges `/duel`:** Der Rematch-Knopf schickt eine Herausforderung; klicken beide, startet das Match sofort | Kein eigener Befehl und kein zweiter Anfrage-Typ; funktioniert auch als normale Gegen-Herausforderung |
| D39 | Zusätzliche Spielerbefehle **`/queue [kit]`** und **`/matchinv <match> <spieler>`** | Die Spec nennt Warteschlangen, aber keinen Befehl (Hotbar-Items kommen mit M4). `/matchinv` ist das Ziel des Inventar-Knopfs der Zusammenfassung |
| D40 | Spalte **`match_id`** statt `match` in `match_players` | `MATCH` ist in MySQL ein reserviertes Wort |
| D41 | Endgesundheit im Stats-JSON (`finalHealth`), Inventar als Paper-Item-Bytes (BLOB) | Kein Schemawechsel nötig; das Web (M6) liest dasselbe JSON |
| D42 | Zusammenfassung zeigt Leben und Schaden in **Herzen**; „verfehlter Trank“ = Heiltrank mit < 50 % Wirkung beim Werfer bzw. Schadenstrank ohne Gegner mit ≥ 50 % | So denken Spieler; die Regel ist einfach und nachvollziehbar |
| D43 | Die letzten 200 Matches liegen im Speicher (Inventar-Ansicht sofort), ältere kommen aus der DB | Kein DB-Zugriff beim Klick direkt nach dem Match |
| D44 | Zuschauer: Spielmodus Zuschauer + `hidePlayer` für die Kämpfer, auf Arena-Grenzen + 24 Blöcke begrenzt | „Für Kämpfer unsichtbar, ohne Interaktion“ mit Bordmitteln |
| D45 | Gespeichert wird jedes Match, das einen Gegner gefunden hat – auch aufgegebene und beim Stopp abgebrochene; Matches ohne Arena (Pool voll) nicht | Vollständige Historie; ein nie begonnenes Match hat kein Ergebnis |
| D46 | Ping-Limit nur beim Beitritt zur Warteschlange, nicht für Duelle | Duelle sind bewusste Absprachen |

### Abweichungen Spec ↔ echte API

- `match_players.match` heißt `match_id` (D40).
- `/queue` und `/matchinv` sind zusätzliche Befehle (D39).
- Der Teleport-Grund für Chorus-Früchte heißt auf 1.21.4 anders als auf 26.x; geprüft werden nur Enderperlen (Chorus-Früchte sind in keinem Standard-Kit).
- Mineflayer kennt keine Zuschauer-Physik: ausgeschiedene Bots „fallen“ im Void, Paper meldet „moved too quickly“ (nur im Bot-Test, echte Clients schweben).

### Offene Punkte

- ~~Lobby-Schutz kommt mit M4~~ – erledigt (D64). Mobs spawnen weiter nach den Welt-Einstellungen, richten in der Lobby aber keinen Schaden an.
- ~~Match-Scoreboard, Leben unter dem Namen und Hotbar-Items folgen mit M4~~ – erledigt (D62–D67).
- API-Events (`MatchStartEvent`, `MatchEndEvent`, `QueueJoinEvent`, `QueueLeaveEvent`) sind noch nicht gefeuert – Vorschlag: mit M3 zusammen mit `RatingChangeEvent`.
- Die Warteschlange ist unranked für alle Kits; `ranked: true` wirkt ab M3.
- Wer in der Warteschlange steht, kann den Kit-Editor nicht öffnen (erst `/leave`).
- Klick auf „Rematch“ in den 3 s nach „Yame!“ schickt die Anfrage; annehmen geht erst in der Lobby.
- Matches mit Bots nur auf 1.21.4 geprüft (Mineflayer bis 26.1); 26.2 per Konsole und Kompatibilitäts-Build.
- Performance-Ziel „100 parallele 1v1-Matches“ (spark) ist noch nicht gemessen – braucht einen Lasttest mit vielen Bots.

---

## M3 – Ranked, Stats und Saisons

### Aufgaben

- [x] core: `Glicko2` (Test gegen Glickmans Rechenbeispiel), `RatingCalculator` (Platzierungen, Peak, Inaktivität, Faktor), `BeltLadder`/`Belt` (Dan-Grade), `SoftReset`, `OpponentHistory`, `RankedQueue` + `SearchWindow`, `KitStats`
- [x] Storage: V4 `seasons`, V5 `ratings` (Index für Bestenlisten), V6 `player_kit_stats`; Match-Ergebnis (Record + Ratings + Stats) in einer Transaktion, strikt nacheinander
- [x] `ranked.yml` (Rating, Gürtel, Dan, Suchfenster, Sperre, Faktoren, Soft-Reset, Belohnungen, Bestenlisten-Cache)
- [x] Ranked-Warteschlange `/ranked [kit]` mit Menü (eigener Stand), wachsendem Suchfenster und Wiederbegegnungs-Sperre
- [x] Nach Ranked-Matches: Rating-Zeile, Platzierungsfortschritt, „Platziert“ und Aufstieg als Titel
- [x] Saisons: erste automatisch, `/kumite season info|start|end` mit Bestätigung, Soft-Reset, Belohnungs-Befehle
- [x] `/stats [spieler]` (Gesamt, pro Kit mit Rang, letzte 7 Matches → Inventar), `/leaderboard [kit]` (Top 21, eigener Platz, Saisons blättern)
- [x] API-Events `MatchStart/End`, `QueueJoin/Leave`, `RatingChange` (aus M2 nachgeholt)
- [x] PlaceholderAPI-Expansion (optional, `softdepend`)
- [x] Bot-Szenario `tools/bot/m3-acceptance.mjs`

### Abnahme

| Kriterium | Ergebnis | Nachweis |
|---|---|---|
| Glicko-2 gegen das Rechenbeispiel aus Glickmans Paper getestet | ✅ | `Glicko2Test`: 1500/200/0,06 gegen 1400/30 (Sieg), 1550/100, 1700/300 (Niederlagen), τ = 0,5 → **1464,06 / 151,52 / 0,05999** wie im Paper |
| Nach jedem Ranked-Match Rating-Änderung, neuer Gürtel und Platzierungsfortschritt sichtbar | ✅ | Bot-Test: „Placement 1/5 … 4/5“, nach dem 5. Spiel „Placed: Green Belt · 1736“ plus Titel, danach „Rating 1736 → 1741 (+5) · Green Belt (25% – same opponent again)“. Vorher und nachher passen zusammen, Summe stimmt. Aufgeben im Countdown kostet Rating. Der Titel bei Aufstieg innerhalb der Saison nutzt denselben Weg, kam im Test aber nicht vor (Abschlag bei gleichem Gegner) |
| Saisonwechsel per Befehl mit korrektem Soft-Reset, alte Saisons abrufbar | ✅ | `/kumite season start Season 2` + Bestätigung: Datenbank danach 1500 + (1745,70 − 1500) × 0,5 = **1622,85** und 1377,15, Unsicherheit auf 250, wieder 5 Platzierungen; Saison 1 unverändert. Bestenliste der neuen Saison leer, die alte über „Vorherige Saison“ weiter abrufbar (Bot-Test). Belohnungen beim Saisonende: 3 Befehle korrekt ersetzt (Top 1 + Gurt) |
| Bestenlisten auch mit 10.000 Spielern schnell (Index und Cache) | ✅ | `RankedRepositoryTest` mit 10.000 bewerteten Spielern: langsamste Abfrage (Top 100, Position, Anzahl) **SQLite 2 ms, MySQL 8.4 27 ms, MariaDB 11.4 27 ms**. Menüs und Platzhalter lesen nur aus dem Cache (Top 100 pro Kit und Saison, Neuladen nach 60 s bzw. nach Ranked-Ergebnis) |

Zusätzlich: 190 Tests grün (0 übersprungen), Bot-Tests 29/29 + 2/2 (nach Neustart) auf 1.21.4, Upgrade von M2-Daten
(v3 → v6) auf 1.21.4 und 26.2, Saison-Befehle und Reload auf 26.2 per Konsole. Alle fünf API-Events mit einem
Test-Plugin im Log nachgewiesen. PlaceholderAPI 2.12.3: `%kumite_rating_sumo%`, `_wins_`, `_dan_`, `_top_sumo_1_name`,
`_season` liefern die erwarteten Werte.

### Messwerte

| Messung | Wert |
|---|---|
| Bestenliste mit 10.000 Spielern, langsamste Abfrage | SQLite 2 ms · MySQL 27 ms · MariaDB 27 ms |
| Ranked-Paarung | alle 0,5 s; Match-Start wie unranked (fertige Kopie) |
| Plugin-Start (26.2, Upgrade v3 → v6 inkl. erster Saison) | 953 ms |
| Plugin-JAR | 638 KB |

### Entscheidungen

| # | Entscheidung | Begründung |
|---|---|---|
| D47 | **Ein Glicko-2-Ratingzeitraum pro Ranked-Match**; Inaktivität: ein leerer Zeitraum pro Tag ohne Ranked in dem Kit; Unsicherheit zwischen 50 und 350 | Sofortiges Feedback nach jedem Match; wer lange weg war, bewegt sich danach schneller; niemand friert ein |
| D48 | **5 Platzierungsspiele** (einstellbar); währenddessen zeigt Kumite den Fortschritt statt des Ratings; Gürtel, Bestenliste und Peak erst danach | Die ersten Spiele schwanken stark (Unsicherheit 350) – ein angezeigtes Rating wäre irreführend |
| D49 | Abschlag bei **wiederholten Gegnern** (24 h: 100/75/50/25 %) wirkt nur auf die Rating-Änderung, nicht auf die Unsicherheit; **Wiederbegegnungs-Sperre** 2 min beim Matchmaking; der Verlauf wird beim Start aus der DB geladen | Boosting lohnt sich nicht, ohne Glicko-2 zu verfälschen; übersteht Neustarts |
| D50 | Verlassen in Vorbereitung und Countdown = volle Niederlage (Rating); Abbruch durch Server-Stopp = keine Wertung; Zeitlimit = Remis (0,5) | Spec-Missbrauchsschutz; niemand verliert Rating durch einen Absturz |
| D51 | **Saisons:** die erste wird automatisch angelegt; `start` beendet die laufende, kopiert alle Ratings mit Soft-Reset (50 % Abstand behalten, Unsicherheit ≥ 250, neue Platzierungen) **in einer Transaktion**; `end` pausiert Ranked; beides erst nach Bestätigung (30 s) | Ranked läuft sofort; ein Saisonwechsel ist schwer umkehrbar – deshalb Bestätigung und atomar |
| D52 | **Belohnungen** als Konsolen-Befehle pro Kit: `belt: X` (mindestens dieser Gürtel) oder `top: N`; Platzhalter `{player} {uuid} {kit} {belt} {rank} {rating} {season}`; 20 Befehle pro Tick | Keine eigene Economy (Spec §9), passt zu jedem Belohnungs-Plugin, kein Lag bei vielen Spielern |
| D53 | **Stats** (`player_kit_stats`) über alle Zeiten, ranked und unranked; zusätzlich Spalte `draws`; Kill = wer zuletzt getroffen hat (15 s), sonst der einzige Gegner | Siegquote braucht Remis; Sumo-Stöße zählen als Kill |
| D54 | Ratings und Stats online Spieler im Speicher (Laden beim Join, **nach** ausstehenden Match-Ergebnissen); Match-Ergebnisse strikt nacheinander geschrieben | Kein DB-Zugriff im Spiel, kein verlorenes Update – auch mit MySQL-Pool |
| D55 | **Bestenlisten:** Top 100 pro Kit und Saison im Speicher, Neuladen nach 60 s oder Ranked-Ergebnis; Positionen außerhalb per indiziertem `COUNT`; Menü zeigt Top 21 mit Köpfen (Online-Spieler mit Skin, sonst ohne Profil-Abfrage) | Schnell auch bei vielen Spielern, keine blockierenden Mojang-Anfragen |
| D56 | API-Events in `kumite-api` (Paper-API nur `compileOnly`), synchron auf dem Main-Thread; `QueueJoinEvent` abbrechbar | Spec §4.1; andere Plugins können Warteschlangen sperren |
| D57 | **PlaceholderAPI** optional (`softdepend`, `compileOnly`); Werte nur aus Caches, threadsicher; die Expansion-Klasse wird nur geladen, wenn PlaceholderAPI läuft | Keine Pflicht-Abhängigkeit (Spec 1.5); Scoreboard-Plugins fragen teils asynchron |
| D58 | Zusätzlicher Befehl **`/ranked [kit]`** | Wie `/queue` in M2: Hotbar-Items kommen mit M4 |
| D59 | `formatted()`-Platzhalter werden separat geparst und als Komponente eingefügt | Ein nicht geschlossener Farb-Tag in Kit-Namen färbte vorher den Rest der Zeile |

### Abweichungen Spec ↔ echte API

- `ratings` hat zusätzlich `last_played` (für die Inaktivität), `player_kit_stats` zusätzlich `draws` (D53).
- Das Maven-Artefakt `me.clip:placeholderapi:2.12.3` ist nur zum Kompilieren gedacht (ohne bStats) – auf Testservern das Release-JAR von GitHub verwenden.
- `/ranked`, `/kumite season confirm` sind zusätzliche Befehle (D51, D58).
- Während der Abnahme lief auf Port 25565 ein fremder Paper-1.21.11-Server (Java 25) – die Testserver liefen deshalb auf 25590/25591, der fremde Prozess blieb unangetastet.

### Offene Punkte

- ~~Matchmaking beachtet die Unsicherheit (RD) noch nicht~~ – erledigt in M4 (D60).
- Deutsche Gürtelnamen: `ranked.yml` enthält englische Namen; deutsche Server benennen sie um (Weiß, Gelb, …) – `de.yml` zeigt „<Name>-Gurt“.
- Belohnungen für Spieler, die nie online kommen, hängen vom Befehl ab (Name statt UUID) – `{uuid}` steht zur Verfügung.
- Aufstiegs-Titel innerhalb einer Saison (ohne Platzierung) im Spiel nicht ausgelöst (gleicher Codeweg wie „Platziert“).
- Performance-Ziel „100 parallele Matches“ weiter offen (Lasttest).

---

## M4 – Lobby, Menüs, Scoreboard, Kosmetik

### Aufgaben

- [x] Nachtrag M3: Suchfenster berücksichtigt die Rating-Unsicherheit (`ranked.yml` → `matchmaking.uncertainty-share`)
- [x] Hotbar je nach Zustand aus `hotbar.yml` (Lobby, Warteschlange); Aktionen sind Befehle, Items geschützt
- [x] Alle Menüs über `menus.yml` (Reihen, Füll-Item, Plätze inkl. Bereichen); Texte weiter in den Nachrichten-Dateien
- [x] Scoreboard je Zustand (Lobby, Warteschlange, Match, Zuschauer), flackerfrei; Tab-Liste; Leben unter dem Namen
- [x] `/settings`: Duell-Anfragen, Zuschauer erlauben, Scoreboard, Spieler in der Lobby (Spalte `players.settings`)
- [x] Lobby-Schutz (`lobby.protect`): kein Schaden/Hunger, keine Block- und Inventaränderungen, Void-Rettung (`lobby.void-y`)
- [x] Kit-Raum: Regel `kit-room`, Pool pro Kit (`/kumite kit room <kit> edit|save|clear`), Anordnung der Spieler mit Prüfung (V7 `kit_layouts.items`)
- [x] Rüstungs-Trims pro Spieler und Kit (Kit-Editor → Trim-Menü), nur Optik
- [x] Bestenlisten-Hologramme (Text-Displays, `/kumite hologram create|move|delete|list`, `holograms.yml`)
- [x] Bot-Szenario `tools/bot/m4-acceptance.mjs`; M2/M3-Szenarien an die Lobby-Hotbar angepasst
- [x] Nachtrag Look & Feel (Wunsch nach der M4-Vorstellung): Small-Caps-Schrift, Verlaufs-Tags, neues Design für
  Menüs, Scoreboard, Tab-Liste, Hologramme und Hotbar, Klick-Feedback in allen Menüs

### Abnahme

| Kriterium | Ergebnis | Nachweis |
|---|---|---|
| Jemand, der Kumite nicht kennt, startet ohne Erklärung in unter 30 s ein Ranked-Match | ✅ (Bot) | Neuer Spieler (`KumiteNew…`, nie auf dem Server gewesen): Hotbar-Item „Ranked · right-click“ → Menü zeigt Sumo mit „Placement 0/5 … Click to search an opponent“ → Klick. **6,2 s bzw. 6,5 s** vom Betreten bis „Opponent found“, 2 Klicks, kein Befehl. Ein Test mit einem echten Menschen steht noch aus |
| Alles lässt sich über Config und Nachrichten-Dateien umgestalten | ✅ | Menüs: `menus.yml` (Bot: Warteschlangen-Menü auf 3 Reihen, Füll-Item und Plätze 10–16 umgestellt → nach `/kumite reload` so angezeigt). Hotbar: `hotbar.yml` (Item, Platz, Befehl pro Zustand). Scoreboard-Zeilen, Tab-Liste, Hologramm-Texte, Hotbar- und Menütexte: Nachrichten-Dateien (en/de). Schalter in `config.yml` (`scoreboard`, `tablist`, `lobby.protect`, `lobby.void-y`, Standardwerte der Einstellungen) |

Zusätzlich: 204 Tests grün (lokal 2 übersprungen: MySQL/MariaDB-Migrationen ohne Docker – in der CI grün, inkl. V7).
Bot-Kette auf frischem Plugin-Ordner (1.21.4): **M2 47/47 + 2/2, M3 29/29 + 2/2, M4 49/49**, keine `WARN`/`ERROR`
von Kumite im Log. Nach dem Look-&-Feel-Nachtrag erneut: **M2 47/47 + 2/2, M3 29/29 + 2/2, M4 52/52** (mit Check der
Small-Caps-Schrift: Hotbar „ʀᴀɴᴋᴇᴅ · ʀɪɢʜᴛ-ᴄʟɪᴄᴋ“, Chat „ᴄʜᴀʟʟᴇɴɢᴇᴅ KumiteRival ᴛᴏ ꜱᴜᴍᴏ“, Admin-Meldungen normal), 215 Tests. 26.2 (Java 25) per Konsole: Upgrade v6 → v7, `kumite version`, `reload`, `hologram list`, keine
Warnungen. Kompilieren gegen die neueste API: nur die bekannte `GameRule.getByName`-Warnung (D27).

### Messwerte

| Messung | Wert |
|---|---|
| Neuer Spieler → Ranked-Match über Hotbar und Menü (Bot) | 6,2–6,5 s, 2 Klicks |
| Seitenleiste | 1× pro Sekunde, nur geänderte Zeilen werden gesendet |
| Leben unter dem Namen | alle 2 Ticks, nur geänderte Werte |
| Plugin-Start (1.21.4, Upgrade v6 → v7) · (26.2) | 2.214 ms · 1.068 ms |
| Plugin-JAR | 726 KB (mit Look-&-Feel-Nachtrag 745 KB) |

### Entscheidungen

| # | Entscheidung | Begründung |
|---|---|---|
| D60 | **Suchfenster + Unsicherheit:** zusätzliche Reichweite = (RD − min. RD) × `uncertainty-share` (Standard 1,0) | Offener Punkt aus M3: zwei neue Spieler lagen nach einem Platzierungsspiel ~320 Punkte auseinander und warteten bis ~50 s |
| D61 | **Einstellungen** als JSON in der vorhandenen Spalte `players.settings`; Standardwerte aus `config.yml` (`player-settings`); Trims gehören dazu | Keine Migration nötig, ein Lese-/Schreibvorgang pro Spieler; Server wählen die Voreinstellungen |
| D62 | **Hotbar nur für Lobby und Warteschlange.** Keine Zuschauer-Hotbar: Im Zuschauermodus zeigt Minecraft keine Hotbar. Zuschauer verlassen mit `/leave` (steht im Chat und in der Seitenleiste). Party-Hotbar kommt mit M5 | Zuschauen im Abenteuermodus bräuchte geprüfte Garantien (Pfeile, Tränke, Blöcke gegen versteckte Spieler) – der Zuschauermodus liefert sie von Haus aus |
| D63 | Hotbar-Items tragen die Markierung `kumite:hotbar`; Aktion = beliebiger Befehl; nicht verschieb-/droppbar, fallen beim Tod nicht, landen nie in Kits (`kit create/save/room save` filtern sie) | Server hängen eigene Befehle an (`spawn`, `warp …`); Admins müssen ihr Inventar vor dem Kit-Speichern nicht leeren |
| D64 | **Lobby-Schutz** gilt für alle ohne Aktivität (und in der Warteschlange); Ausnahme: Kreativmodus + `kumite.admin` (Bauen). Void: die Bewegung endet per `PlayerMoveEvent#setTo` in der Lobby, Void-Schaden als Rückfall | Kein separater Teleport, der mit der Bewegung konkurriert |
| D65 | **Spieler ausblenden** nur Lobby ↔ Lobby; Kumite hebt nur auf, was es selbst versteckt hat | Zuschauer, die ein Match vor den Kämpfern versteckt, werden nie versehentlich sichtbar |
| D66 | **Scoreboard:** eigenes Scoreboard pro Spieler, feste Einträge mit `customName`, leeres Zahlenformat, nur geänderte Zeilen; Zeilen mit Platzhalter ohne Wert (Tränke bei Kits ohne Wurftränke, Bereich bei Unranked, Stand bei einer Runde) fallen weg | Flackerfrei, Texte frei in den Nachrichten-Dateien, keine leeren Zeilen |
| D67 | **Leben unter dem Namen** über ein eigenes Dummy-Objective, alle 2 Ticks gefüllt (nur Änderungen), für Kämpfer und Zuschauer | Das Health-Kriterium des Servers ist schreibgeschützt und zeigt bis zum ersten Schaden 0 |
| D68 | `menus.yml`: pro Menü `rows` (0 = automatisch), `filler` (Tooltip ausgeblendet) und benannte `slots` (Zahl, Bereich „10-16“, Liste, −1 blendet aus). Unbekannte Menüs füllen ab Platz 0 | Umgestalten ohne Code; Texte bleiben übersetzbar in den Nachrichten-Dateien |
| D69 | **Kit-Raum:** Pool pro Kit in `kits/<id>.room`; Spieler dürfen Kit-Items höchstens in Kit-Menge behalten und Pool-Items beliebig oft nehmen; Rüstung und Zweithand kommen immer aus dem Kit. Gespeichert als Items in `kit_layouts` (V7) mit Kit-Revision; ungültige Anordnungen (Pool verkleinert) fallen aufs Kit zurück. Identität eines Items = Hash ohne Menge | Keine Duplikate über den Kit-Raum hinaus; eine Admin-Änderung macht keine gespeicherten Kits kaputt |
| D70 | **Trims** pro Spieler und Kit (`muster|material`, Registry-Schlüssel), aus den Registries des Servers (Datapack-Trims funktionieren), angelegt auf Rüstungsteile beim Ausrüsten und in Vorschauen | Reine Kosmetik, keine Kampfwirkung; neue Minecraft-Trims ohne Update |
| D71 | **Hologramme:** ein Text-Display pro Hologramm, **nicht persistent** (nie mit der Welt gespeichert), gespawnt, solange der Chunk geladen ist (Prüfung alle 2 s); Positionen in `holograms.yml`; Inhalt aus dem Bestenlisten-Cache | Keine verwaisten Entities nach Absturz oder Deinstallation; keine DB-Abfragen pro Update |
| D72 | Kit-Editor als Sitzung: Kit-Raum und Trim-Menü führen zurück zum Editor, Schließen des Editors bricht ab, ein Item auf dem Cursor wird zurückgelegt (nie gedroppt) | Kit-Items können den Editor nicht verlassen |
| D73 | Anzeige-Listener (Hotbar, Sichtbarkeit, Scoreboard) laufen abgesichert: Fehler werden geloggt, Match- und Warteschlangen-Übergänge laufen weiter | Ein Anzeigefehler hat im Test einen Match-Start abgebrochen |
| D74 | Duell-Anfragen aus: Herausforderungen werden abgelehnt, außer der Spieler hat selbst herausgefordert. Zuschauer aus: gesperrt, wenn **ein** Kämpfer es nicht erlaubt; Admins dürfen immer | Wer selbst fordert, will antworten können; Privatsphäre beider Kämpfer |
| D75 | **Small Caps beim Rendern** statt in den Dateien: Texte stehen normal in den Nachrichten-Dateien, `theme.small-caps` (Standard an) wandelt sie beim Anzeigen um. Ausgenommen: Text in Tags, Platzhalter-Werte (Spielernamen, Zahlen), Wörter mit `/` (Befehle) und `admin.*`-Meldungen; das Präfix gehört zum Branding. Kit-Namen (Admin-MiniMessage) werden mit umgewandelt | Übersetzbar und lesbar in den Dateien, abschaltbar; Befehle bleiben abtippbar, die Konsole lesbar |
| D76 | **Verlaufs-Tags** (`<brand>`, `<shine>`, `<victory>`, `<defeat>`, `<frost>`) aus `config.yml` → `theme.gradients` (eigene erweiterbar, *opaque*), werden vor dem Parsen zu `<gradient:…>`; Namen von MiniMessage-Tags sind gesperrt | Einheitliche Verläufe an einer Stelle änderbar; kein Nachbau der Gradient-Logik |
| D77 | **Menü-Rahmen:** `border` (äußerer Ring) zusätzlich zu `filler`; bei automatischer Höhe bekommt ein gerahmtes Menü eine Reihe unter dem Inhalt; Kit-Menüs zentriert (Plätze 10–16, 19–25 …) mit Info-Item oben | Aufgeräumter Look ohne Code-Änderung |
| D78 | **Klick-Feedback** über `Menu.Click`: Sound je Art (Klick, Navigieren, Erfolg, Fehler, An/Aus; in `menus.yml` → `sounds`), kurzes Aufleuchten des Items (`pulse`), Barriere mit Grund bei Fehlern (`deny`), Actionbar-Bestätigung bei Einstellungen. Folgt eine Nachricht mit eigenem Sound, bleibt der Menü-Sound weg (`quiet`) | Jede Aktion gibt sofort Feedback (Spec 1.1), ohne doppelte Sounds |

### Abweichungen Spec ↔ echte API

- `Material#isItem()`/`#isAir()` brauchen in der 1.21.4-API die Server-Registries – beim Config-Lesen (auch in Tests)
  wird deshalb nur nach Namen geprüft, ob es ein Item ist, erst zur Laufzeit.
- YAML 1.1 liest die Schlüssel `on`/`off` als Boolean – die Texte heißen `settings.enabled`/`settings.disabled`.
- `Scoreboard#clearSlot` entfernt das Objective beim Client (kein leeres Anzeige-Paket); beim Wiedereinschalten schickt
  der Server alles neu.
- Scores eines Health-Objectives lassen sich nicht setzen („Cannot modify read-only score“) – siehe D67.
- Spec nennt eine Zuschauer- und eine Party-Hotbar – siehe D62.

### Offene Punkte

- Test des 30-Sekunden-Kriteriums mit einem echten Menschen, der Kumite nicht kennt (Bot: 6,5 s).
- Beim Void-Test loggt der Server bei Bots 2× „moved too quickly“ (Paper-Warnung, nicht Kumite; die Rettung klappt).
- Lasttest für Scoreboards mit vielen Spielern steht aus (Ziel „100 parallele Matches“, siehe M3).
- Kit-Raum ohne Mengenlimit pro Pool-Item (ganzes Inventar mit Tränken füllen ist gewollt); Limits pro Item wären eine Erweiterung.
- Datapack-Trims zeigen im Menü ein Papier-Icon (kein Schmiedevorlagen-Item bekannt).
- **Bestehende Installationen behalten ihre alten Texte und Menü-Layouts** (der Merger ergänzt nur fehlende Schlüssel).
  Für das neue Design `plugins/Kumite/messages/` und `menus.yml` löschen – Kumite legt sie neu an. Vor dem ersten
  Release ohne Nutzer unkritisch; danach bräuchte es eine Text-Migration, die nur unveränderte Texte ersetzt.
- Das Aussehen im echten Client ist nicht automatisiert geprüft (Bots lesen Texte und Plätze, keine Farben) –
  Sichtprüfung im Spiel steht aus.
- Umlaute (ä, ö, ü, ß) haben keine Small-Caps-Form und bleiben normal.

---

## M5 – Partys und 2v2

### Aufgaben

- [x] core: `Party`/`Parties` (Anführer, Einladungen mit Ablauf, Größenlimit, Anführerwechsel), `TeamQueue` (2v2 aus
  Einzelspielern und Duos, Gruppen werden nie getrennt), `SpawnLayout` (Team-Spawns nebeneinander, FFA verteilt),
  `TeamSplit` (zufällige gleich große Teams), `MatchMode`
- [x] `/party create|invite|accept|deny|leave|kick|promote|disband|info|chat|fight|split|ffa`, Party-Chat mit `@`
- [x] Party-Menüs: Party (Mitglieder, Einladen, Kämpfen, Verlassen/Auflösen), ohne Party (Erstellen, Einladungen),
  Einladen aus der Online-Liste, Kampfmodi, Kit-Wahl, Party-Herausforderung
- [x] Hotbar-Zustände `party-leader`/`party-member`; Lobby-Hotbar mit „2v2“ und „Party“; Party-Zeile in der Seitenleiste
- [x] Matches mit beliebigen Teams: 2v2 (Warteschlange), Party gegen Party (`/duel` zwischen Anführern), Party-Split,
  Party-FFA; eigene Startpositionen, Scoreboard für Team und FFA, Ankündigungen je Modus
- [x] `/2v2 [kit]`: allein oder als Zweier-Party (Anführer), unranked
- [x] V8 `matches.mode`; `/stats` zeigt den Modus im Verlauf
- [x] Bot-Szenario `tools/bot/m5-acceptance.mjs` mit vier Clients

### Abnahme

| Kriterium | Ergebnis | Nachweis |
|---|---|---|
| Alle Modi mit vier Test-Clients durchgespielt | ✅ (Bots) | `m5-acceptance.mjs` mit vier Bots: 2v2 aus zwei Zweier-Partys und aus vier Einzelspielern, Party gegen Party, Party-Split (2 gegen 2, zufällig), Party-FFA (4 Spieler, jeder an eigener Position), Party-Chat, Einladen/Annehmen, Kick, Anführerwechsel, Auflösen – **51/51**. In der Datenbank: je Modus ein Match mit 4 Teilnehmern (`2v2`, `party`, `split`, `ffa`) |
| Disconnects mitten im Match sauber behandelt | ✅ | Party gegen Party: ein Spieler trennt die Verbindung im Kampf → „KumiteFour left the match“, das Match läuft mit seinem Team weiter („Opponents left: 1“), das andere Team gewinnt, der Spieler verlässt die Party („left the party (1/8)“) und landet nach dem Wiederverbinden in der Lobby ohne Party. 2v2-Warteschlange: der Partner geht offline → das Duo fällt aus der Warteschlange, der Anführer wird informiert |

Zusätzlich: 234 Tests grün (lokal 2 übersprungen: MySQL/MariaDB ohne Docker, in der CI). Bot-Kette auf frischem
Plugin-Ordner (1.21.4): **M2 47/47 + 2/2, M3 29/29 + 2/2, M4 52/52, M5 51/51**, keine `WARN`/`ERROR` von Kumite.
26.2 per Konsole: Upgrade auf Schema v8, Reload, keine Warnungen.

### Messwerte

| Messung | Wert |
|---|---|
| 2v2-Paarung | sofort beim Beitreten (Suche über die 24 ältesten Gruppen) |
| Plugin-Start (1.21.4) · (26.2, Upgrade v7 → v8) | 2.324 ms · 1.153 ms |
| Plugin-JAR | 832 KB |

### Entscheidungen

| # | Entscheidung | Begründung |
|---|---|---|
| D79 | **Partys nur im Speicher**; wer offline geht, verlässt die Party; geht der Anführer, führt das älteste Mitglied; allein Übriggebliebene behalten ihre Party | Keine veralteten Partys nach Neustarts; niemand bleibt ohne Anführer |
| D80 | **Party-Mitglieder kämpfen nur gemeinsam:** Solo-Warteschlangen und Solo-Duelle sind gesperrt; Kämpfe startet nur der Anführer, und nur wenn alle Mitglieder frei sind | Keine halben Partys in Matches; klare Zuständigkeit |
| D81 | **Party gegen Party über `/duel`** zwischen zwei Anführern (Herausforderung trägt ein Party-Kennzeichen); Einzelspieler können Party-Mitglieder nicht herausfordern | Ein Befehl für beides; Anfragen passen zum Zustand beim Senden |
| D82 | **2v2 aus Einzelspielern und Duos** (`TeamQueue`): die ältesten Gruppen zuerst, Gruppen werden nie getrennt, Suche mit Backtracking statt „der Reihe nach auffüllen“ | Ein Greedy-Füllen blockiert Duos hinter drei Einzelspielern (Test) |
| D83 | **Startpositionen:** Teams am Team-Spawn nebeneinander (1,2 Blöcke quer zur Blickrichtung); FFA gleichmäßig auf der Linie zwischen den Spawns, alle Blick zur Mitte; die Position gilt für jede Runde, den Respawn und die Countdown-Sperre | Funktioniert mit allen bestehenden Arenen (zwei Spawns), keine Überlappung |
| D84 | **Nur 1v1 kann ranked sein**; 2v2 und Party-Modi zählen für die Allzeit-Statistik (Siege/Niederlagen/Kills), nicht fürs Rating | Spec: 2v2 unranked; Stats zeigen alle Kämpfe |
| D85 | **`matches.mode`** (V8) statt die Art aus Herkunft und Teamgrößen abzuleiten | Verlauf und später die Match-Seiten (M6) zeigen den Modus direkt |
| D86 | Party-Chat mit `@` am Nachrichtenanfang (einstellbar, `party.chat-prefix`) und `/party chat`; Prüfung im Chat-Thread nur über eine threadsichere Mitgliedsliste, Versand auf dem Main-Thread | Schnell zu tippen, ohne Race Conditions |

### Abweichungen Spec ↔ echte API

- Zusätzliche Befehle: `/2v2 [kit]`, `/party deny|promote|fight|split|ffa` (Menüs und Hotbar nutzen sie).
- Datenmodell: `matches.mode` zusätzlich zur Spec (D85).

### Offene Punkte

- „Mit vier Test-Clients“ wurde mit vier Bots erfüllt; ein Durchlauf mit vier echten Clients steht noch aus.
- Party-FFA in Arenen mit genau zwei Spawns verteilt die Spieler auf der Linie dazwischen – bei sehr schmalen
  Plattformen können Spieler nah am Rand starten. Eigene FFA-Spawns pro Arena wären eine Erweiterung.
- Revanche-Knopf nur nach 1v1; für Party-Matches startet der Anführer neu über das Menü.
- Lasttest weiter offen (siehe M3/M4).

---

## M5b – Public-Test-Paket (Bots, Chat, Lobby)

Auf Wunsch für einen ersten öffentlichen Test vorgezogen (Übungs-Bots standen in der Spec unter „Nicht in V1“, D87).

### Aufgaben

- [x] core: `BotDifficulty` (Reichweite, Schläge/s, Treffsicherheit, Tempo, Seitwärtslaufen, Heilen, Jump-Reset,
  Schaden), `BotMovement` (Annähern, Abstand halten, Umkreisen, Blickrichtung) + Tests
- [x] `BotService`: Bot-Körper (Mannequin ab 1.21.9, sonst Zombie), Steuerung pro Tick, Treffer mit Waffenschaden,
  Rückstoß-Pause, Jump-Reset, Heilen mit Heiltränken/Goldäpfeln aus dem Kit, Sturz/Void, Aufräumen
- [x] Match-Ablauf für Bots: `MatchMode.BOT`, `MatchService#startBot`/`eliminateBot`, Hooks für Rundenstart und
  Aufräumen, Revanche-Befehl pro Match, Stats der Bot-Treffer in der Zusammenfassung; nie gespeichert oder gewertet
- [x] `/bot [kit] [schwierigkeit]`, Menüs (Schwierigkeit → Kit), Lobby-Item (Slot 5), `bots`-Abschnitt in der Config
- [x] Chat-Format (`chat.format` mit `<rank>` aus PlaceholderAPI), Join/Quit/Erst-Join-Nachrichten, Willkommen (Titel,
  Tipps, Sound)
- [x] Lobby: Kisten/Türen/Knöpfe, Rahmen, Rüstungsständer, Bilder, Aufheben, Farmland geschützt; Monster-Spawns aus;
  immer Mittag, kein Regen/Gewitter (Gamerules der Lobby-Welt); Doppelsprung
- [x] Bot-Szenario `tools/bot/m6-acceptance.mjs` (1.21.4 und 1.21.11)
- [x] Paket für den Public-Test in `C:\Users\meyer\Desktop\1.21`

### Abnahme

| Kriterium | Ergebnis | Nachweis |
|---|---|---|
| Sofort gegen einen Bot kämpfen (Hotbar-Item oder `/bot`), 1.21.4 und 1.21.11 | ✅ (Bots) | `m6-acceptance.mjs` **46/46** auf 1.21.4 (Zombie) und **46/46** auf 1.21.11 (Mannequin, „Practice bots use mannequins“): Lobby-Item → Schwierigkeit → Kit → Kampf; Sumo durch Herunterfallen verloren; Experte besiegt einen untätigen Spieler (NoDebuff) in 13 s; Spieler besiegt einen harmlosen Bot (Treffer in der Zusammenfassung); Revanche-Knopf `/bot nodebuff expert`; keine Rating-Zeile; Disconnect im Kampf entfernt den Bot (`@e[tag=kumite_bot]` leer) |
| Chat, Join-Nachrichten und Lobby-Schutz ohne weitere Plugins | ✅ (Bots) | Chat „KumiteRival » …“, `[+]`/`[-]`, Erst-Join, Willkommen mit Titel; Gamerules `doDaylightCycle`/`doWeatherCycle`/`doMobSpawning` (1.21.4) bzw. `advance_time`/`advance_weather`/`spawn_mobs` (1.21.11) aus, Zeit bleibt 6000, `/weather rain` bleibt trocken; Kiste öffnet nicht, Rüstungsständer bleibt, kein Aufheben, Doppelsprung (1.21.4: 5,6 Blöcke hoch; 1.21.11: Server schickt 0,85 Blöcke/Tick nach oben) |

Zusätzlich: 240 Tests grün (lokal 2 übersprungen: MySQL/MariaDB ohne Docker, in der CI). Bot-Kette auf frischem Plugin-Ordner (1.21.4): **M2 47/47 + 2/2, M3 29/29 + 2/2, M4 52/52, M5 51/51, M6 45/46** (der Zeit-Check erwartete 6000, die Kette setzt vorher per Konsole `time set day` – Kumite hielt 1000 korrekt fest; Check auf „bleibt Tag“ angepasst), keine `WARN`/`ERROR` von Kumite. Endgültiges JAR: m6 **46/46** auf 1.21.4 und 1.21.11. Konsolen-Start des Public-Test-Servers (1.21.11, eigene Daten): Schema v8 up to date, Reload, Gamerules der Lobby-Welt aus, Zeit 6000, keine Warnungen.

### Messwerte

| Messung | Wert |
|---|---|
| Experte gegen untätigen Spieler (NoDebuff, Diamant Prot II) | 13,0 s (1.21.4) · 13,1 s (1.21.11) |
| Spieler gegen harmlosen Bot (Mineflayer, ~1,5 Schläge/s) | 16 bzw. 12 Schläge |
| Plugin-Start (1.21.4) · (1.21.11) | 3.335 ms · 1.346 ms |
| Plugin-JAR | 880 KB |

Tick-Kosten der Bots sind nicht gemessen (ein Bot = ein Richtungs-/Abstands-Update pro Tick, keine Wegsuche).

### Entscheidungen

| # | Entscheidung | Begründung |
|---|---|---|
| D87 | **Übungs-Bots vorgezogen** (Spec §9 → M5b), aber nur gegen einzelne Spieler, nie in Warteschlangen, Partys oder Ranked | Nutzerwunsch für den Public-Test; Ranglisten bleiben echte Spieler |
| D88 | **Bot-Körper:** Mannequin (Spieler-Look) ab 1.21.9 über `Registry.ENTITY_TYPE` + `NamespacedKey`, sonst Zombie mit `setAware(false)`; kein Fake-Player | Nur Paper-API, kein NMS; 1.21.4 bleibt unterstützt |
| D89 | **Kumite steuert den Bot pro Tick** (Geschwindigkeit, Blick, Sprung) statt Vanilla-KI; Treffer über `LivingEntity#damage(schaden, bot)` mit Waffenschaden wie ein voll aufgeladener Schlag (+ Schärfe) × Schwierigkeitsfaktor | Echte Physik (Rückstoß, Rüstung, Resistenz) ohne Wegsuche; vorhersagbar und billig |
| D90 | **Bot-Matches laufen durch den normalen Match-Ablauf** (Arena-Pool, Countdown, Runden, Zusammenfassung, Revanche), `MatchMode.BOT` wird aber nie gespeichert, gewertet oder als API-Event gemeldet | Gleiches Gefühl wie ein echtes Match; Übung verfälscht keine Stats |
| D91 | **Schwierigkeiten komplett in `config.yml`** (opaque), vier Standards (leicht bis Experte); eigene erscheinen mit ihrer ID im Menü | Serverbesitzer stimmen die Stärke selbst ab |
| D92 | **Chat über Papers `ChatRenderer`**; `<rank>` = PlaceholderAPI-Text (auch `&`-Farben), unaufgelöste Platzhalter → leer; Party-Chat (`@`) läuft vorher | Signierter Chat bleibt gültig; ohne LuckPerms kein „%luckperms_prefix%“ im Chat |
| D93 | **Lobby-Welt:** eingeschaltete Optionen setzen die Gamerules der Lobby-Welt (Start, Reload, `/kumite setlobby`); Regen/Gewitter-Events dort werden abgebrochen; Ausschalten setzt nichts zurück | Keine Tick-Arbeit; Admins behalten die Hoheit über die Welt |
| D94 | **Doppelsprung** über `allowFlight` am Boden + `PlayerToggleFlightEvent` (0,85 nach oben, 1,1 nach vorn), nur Abenteuer/Überleben in der Lobby | Übliche Technik ohne Pakete; keine Kicks, weil die Flugerlaubnis beim Sprung endet |
| D95 | **Blöcke benutzen:** `setUseInteractedBlock(DENY)` statt Abbruch des Klicks | Hotbar-Items in der Hand funktionieren weiter, Kisten/Türen nicht |
| D96 | **Public-Test-Server mit `online-mode=true`** | Mit `false` kann jeder als „yDulliTV“ (OP) joinen |

### Abweichungen Spec ↔ echte API

- Übungs-Bots und Chat/Join-Nachrichten zusätzlich zur Spec (M5b); `/bot` als neuer Befehl.
- `hotbar.yml`: Zustände sind opaque – bestehende Installationen bekommen das Bot-Item nicht von selbst (Datei löschen
  oder `bot: { slot: 5, material: zombie_head, action: bot }` unter `lobby:` ergänzen).

### Offene Punkte

- Bots kämpfen nur im Nahkampf: keine Perlen, Bögen, Blöcke oder Lava (BuildUHC/Archer: Archer ist gesperrt, BuildUHC
  nur mit Schwert); über Hindernisse nur per Sprung.
- Rückstoß und Treffergefühl sind mit Bots geprüft, nicht mit einem echten Client – beim Public-Test darauf achten.
  Mineflayer wendet ab 1.21.9 keine Geschwindigkeit an (siehe CLAUDE.md).
- Tick-Kosten vieler gleichzeitiger Bot-Kämpfe (spark) offen.
- Rang im Chat braucht LuckPerms + PlaceholderAPI-Erweiterung (`/papi ecloud download LuckPerms`).

### Nachtrag: aufgeräumte Hotbar und große Menüs (2026-09-26)

Nutzerwunsch: Die Lobby-Hotbar war zu voll, die kleinen 3-Reihen-Menüs passten nicht zu den großen.

- [x] Lobby-Hotbar 9 → 6 Items, gruppiert: `0 Unranked · 1 Ranked · 2 Bot` | `4 Party` | `7 Kit-Editor · 8 Profil`;
  Party-Hotbars mit Party auf 4 und Kit-Editor auf 7
- [x] Profil = eigene Statistiken mit Knöpfen zu Bestenlisten (48) und Einstellungen (50); Einstellungen und
  Bestenlisten führen zurück zum Profil
- [x] Reiter unten in den Spiel-Menüs (`PlayTabs`: Unranked 46, Ranked 48, 2v2 50, Bot 52) – 2v2 ist nicht mehr in der
  Hotbar, aber von jedem Spiel-Menü einen Klick entfernt
- [x] Alle 20 Menüs 6 Reihen (Test prüft das); `center: true` in `menus.yml` zentriert Listen (`MenuLayout#content`:
  mittlere Reihen, kurze Reihe mittig, gerade Anzahl lässt die Mitte frei) + `MenuLayoutTest`
- [x] Einstellungen mit Kopf-Icon und farbiger An/Aus-Scheibe unter jeder Einstellung (schaltet ebenfalls)
- [x] Szenarien angepasst; frische Kette (1.21.4): **M2 47/47 + 2/2, M3 29/29 + 2/2, M4 54/54, M5 51/51**,
  m6 **51/51** auf 1.21.4 und 1.21.11 (neu: Hotbar-Anordnung, 6-Reihen-Menü, Schwierigkeiten mittig, Reiter
  Bot → Unranked → 2v2, sechs Kits zentriert `19,20,21,23,24,25`, Profil → Einstellungen, rote/grüne Scheiben)
- [x] Public-Test-Server: alte `menus.yml`, `hotbar.yml`, `messages/` (unverändert gegenüber den alten Standards) nach
  `backups\kumite-before-big-menus-20260926-1929` verschoben, neue Standards beim Start geschrieben; Konsolen-Start ok

| # | Entscheidung | Begründung |
|---|---|---|
| D97 | **Lobby-Hotbar mit 6 Items in drei Gruppen**; Statistiken, Bestenlisten und Einstellungen hinter dem Profil-Kopf, 2v2 als Reiter | Weniger Items, feste Orte; nichts ist mehr als einen Klick weiter weg |
| D98 | **Alle Menüs 6 Reihen**, Listen per `center: true` mittig | Einheitliches Bild; wenige Einträge wirken nicht verloren |
| D99 | **Reiter und Profil-Knöpfe öffnen Menüs über deren Befehl** (`performCommand`) | Menüs bleiben unabhängig voneinander; Prüfungen der Befehle (Party, Bots aus) greifen automatisch |

Hinweis für bestehende Installationen: Der YamlMerger ergänzt nur fehlende Schlüssel – alte `menus.yml`/`hotbar.yml`
behalten ihre kleinen Layouts und die volle Hotbar. Zum Umstellen beide Dateien löschen (werden neu geschrieben).

### Nachtrag: normaler Kampf statt Legacy-Kampf (2026-09-26)

Nutzerwunsch: kein Legacy-Kampf, weder in Matches noch gegen Bots – überall normaler Kampf mit Angriffs-Cooldown, und
die Bots halten ihn ein.

- [x] Kit-Regel `legacy-combat`, `LegacyCombat` (Attribut-Modifier) und die Sweep-Sperre entfernt; `KitYaml` schreibt
  die Regel nicht mehr, alte Kit-Dateien mit der Zeile werden ohne Warnung gelesen
- [x] core: `AttackCooldown` (Aufladung wie beim Server: `20 / Angriffstempo` Ticks, Schaden × (0,2 + 0,8·Aufladung²),
  Schärfe × Aufladung) + Test; `BotWeapons` mit Angriffstempo je Waffe (Schwert 1,6, Axt 0,8–1,0, Dreizack 1,1, Faust 4)
- [x] Bots schlagen erst, wenn ihre Waffe so weit aufgeladen ist wie die Schwierigkeit verlangt (`charge` statt
  `hits-per-second`: leicht 0,6 · mittel 0,8 · schwer 0,92 · Experte 1,0), plus 0–2 Ticks Reaktionszeit; alte
  Konfigurationen ohne `charge` nehmen den Wert der gleichnamigen Standard-Schwierigkeit
- [x] Admin-Regelmenü (`/kumite kit rule <kit>`) ebenfalls 6 Reihen, Regeln mittig
- [x] Abnahme: frische Kette (1.21.4) **M2 47/47 + 2/2, M3 29/29 + 2/2, M4 54/54, M5 51/51, M6 51/51**; danach m6 mit
  neuer Messung **52/52** auf 1.21.4 und 1.21.11: Treffer des Experten-Bots (Diamantschwert) kommen frühestens nach
  646 ms, im Median alle 700–750 ms (Schwert-Cooldown 625 ms); Experte gegen untätigen Spieler jetzt 15,7–17,3 s
  (vorher 13 s). `m1` wurde nur angepasst (Regelmenü-Slot), nicht erneut ausgeführt.
- [x] Public-Test-Server: `legacy-combat`-Zeilen aus den 7 Kits entfernt, `config.yml` (unverändert gegenüber dem alten
  Standard) neu geschrieben; Sicherung in `backups\kumite-before-modern-combat-20260926-2237`

| # | Entscheidung | Begründung |
|---|---|---|
| D100 | **Legacy-Kampf entfernt** (Spec-Änderung auf Wunsch des Auftraggebers): immer Kampf ab 1.9 mit Cooldown und Sweep | Einheitliches Kampfgefühl; weniger Sonderfälle |
| D101 | **Bots halten den Angriffs-Cooldown ein** und rechnen Schaden wie der Server für Spieler; die Stärke steckt in `charge`, Treffsicherheit, Reichweite und Bewegung | Faire Übung: ein Bot kann nicht schneller zuschlagen als ein Spieler |

---

## M6 – Web-Profile und Match-Seiten

### Aufgaben

- [x] Modul `kumite-web`: Vite 8 + React 19 + TypeScript 7, eigener kleiner Router (vier Seiten), Texte en/de nach der
  Server-Sprache; Gradle baut es über node-gradle (lädt Node 24 LTS selbst) und packt es als `web/` ins Plugin-JAR
- [x] `WebServer` (JDK-HttpServer, eigene Threads): nur GET/HEAD, Eingaben über `WebInput` (Bukkit-frei, getestet),
  Rate-Limit pro Besucher (`RateLimiter`, Token-Bucket, 429 + Retry-After), Antwort-Cache, gzip, CSP/nosniff/
  X-Frame-Options, Grenzen für langsame Verbindungen
- [x] JSON-API `/api/server`, `/api/players/<name|uuid>`, `/api/matches/<id>`, `/api/leaderboards/<kit>?season=`
  (`PaperWebData`: Datenbank, Saisons, Bestenlisten-Cache; Kits als Kopie vom Main-Thread)
- [x] Seiten: Start (Kits, Suche), Profil (Gürtel, Rating, Platzierung, Siegquote, Kits, letzte 20 Matches), Match
  (Ergebnis, Teams, Stats je Spieler, Rating-Änderung), Bestenlisten (Kit-Reiter, Saisonwahl, Dan-Grade), 404
- [x] Köpfe aus den Skins (Mojang, nur `textures.minecraft.net`, 6 h Cache), sonst Pixel-Gesicht aus der UUID
- [x] Discord-Vorschau: `<head>` je Seite serverseitig (Titel, Beschreibung, OpenGraph, Twitter-Card, Theme-Farbe),
  Vorschaubilder 1200×630 per Java2D mit mitgelieferter Inter (OFL, auf Latein gekürzt)
- [x] Match-Link im Chat: ohne eigenes `matches.link` automatisch `<web.public-url>/match/<id>`; Bot-Kämpfe ohne Link
- [x] Tests: `WebServerTest` (echter Server: API, 404/405/429, HEAD, Pfad-Traversal, HTML-Escaping, gzip, Bilder),
  `WebInputTest`, `MatchRepository#find`; m6 um die Web-Abnahme erweitert

### Abnahme

| Kriterium | Ergebnis | Nachweis |
|---|---|---|
| Der Match-Link aus dem Chat führt auf die echte Seite | ✅ (Bots) | m6 mit `KUMITE_WEB`: Duell → „[Match page] http://localhost:8091/match/01M3FS5Z…“ in der Zusammenfassung → Seite 200 mit Titel „Sumo · KumiteBot vs KumiteRival“, API mit beiden Spielern und dem Sieger, Vorschaubild 200, Match im Profil – **58/58** auf 1.21.4 und 1.21.11 |
| Beim Posten in Discord erscheint eine schöne Vorschau | ⚠️ technisch geprüft, Discord selbst nicht | Jede Seite liefert `og:title/description/image/url`, `twitter:card=summary_large_image` und `theme-color` im HTML (ohne JavaScript lesbar, `WebServerTest`); Vorschaubilder für Server, Profil, 1v1, Team-Match und Bestenliste gerendert und angesehen. Discord kann nur öffentliche Adressen abrufen – der echte Post steht aus, sobald `web.public-url` erreichbar ist |
| Die Seiten sehen auf dem Handy gut aus | ✅ (Screenshots) | Chrome headless, 390×844 (2×) und 1280×860: Start, Profil, 1v1-Match, Team-Match, Bestenliste (leer und mit Einträgen), 404 – kein horizontales Überlaufen, keine Script-Fehler, Klick Profil → Match ohne Neuladen. Zwei Runden: gefundene Fehler (s. u.) behoben und erneut fotografiert |

Gefunden und behoben beim Anschauen: Gson ließ `null`-Felder weg (ungewertete Matches zeigten „Rating → ±0“) →
`serializeNulls`; „vs“ überlappte auf dem Desktop die erste Karte; „Season · Season 2“ doppelt; „WINNER“ überlappte im
Team-Vorschaubild den Kit-Namen; der Bestenlisten-Link führte auf ein leeres Kit → jetzt auf das Kit mit den meisten
Platzierten. Beim Deploy aufgefallen: Ein Server-Stopp direkt nach dem Start meldete die abgebrochenen
Arena-Aufbauten als `ERROR` mit Stacktrace → jetzt nur noch Debug (wie schon bei Resets).

Zusätzlich: 257 Tests grün (lokal 2 übersprungen: MySQL/MariaDB ohne Docker). Bot-Kette auf frischem Plugin-Ordner (1.21.4, Web aus): **M2 47/47 + 2/2, M3 29/29 + 2/2, M4 54/54, M5 51/51, M6 52/52**, keine `WARN`/`ERROR` von Kumite; m6 mit Web **58/58** auf 1.21.4 und 1.21.11.

### Messwerte

| Messung | Wert |
|---|---|
| JavaScript · CSS (gzip) | 241 KB (75 KB) · 15 KB (3,9 KB); Schrift für lateinische Namen 48 KB |
| Plugin-JAR | 1,35 MB (davon Webseiten, Schriften und Bilder 0,76 MB) |
| API-Antwort (lokal, warm) | 11–17 ms; erste Spielerabfrage 70 ms |
| Erstes Vorschaubild | ~0,4 s (inklusive Laden der Schrift), danach aus dem Cache |
| Plugin-Start (1.21.4) · (1.21.11) | 2.440 ms · 1.424 ms |

### Entscheidungen

| # | Entscheidung | Begründung |
|---|---|---|
| D102 | **JDK-HttpServer mit eigenem Thread-Pool** (2–8 Threads, Warteschlange 256, bei Überlast bremst der Annahme-Thread) | Keine Bibliothek, kein Main-Thread; reicht für Profil- und Match-Seiten |
| D103 | **Eigener Mini-Router statt React Router** | Vier Seiten, ~60 Zeilen; React Router ist bei v8 mit geänderter API – weniger Abhängigkeiten, nichts zum Nachziehen |
| D104 | **Standardmäßig aus** (`web.enabled: false`); Links nur mit `web.public-url` | Kein offener Port ohne Zustimmung; `localhost`-Links wären für Spieler nutzlos |
| D105 | **Preview-Tags serverseitig** in die ausgelieferte `index.html`, Seiten unbekannter Spieler/Matches mit Status 404 | Discord und Suchmaschinen führen kein JavaScript aus; keine „Soft-404“ |
| D106 | **Vorschaubilder mit Java2D und mitgelieferter Inter** (OFL, Latein-Teilmenge ~55 KB je Schnitt); ohne Schrift-Unterstützung Bilder ohne Text | Keine Abhängigkeit von Systemschriften auf Linux-Servern |
| D107 | **Köpfe über den Server** (Mojang-Skin, nur `textures.minecraft.net`, Cache), sonst Pixel-Gesicht aus der UUID | Keine Fremd-Tracker im Browser; kein SSRF über manipulierte Profile; Offline-Server bekommen trotzdem Gesichter |
| D108 | **Rate-Limit pro Besucher** (Standard 120/min; Dateien der Seite zählen nicht), `X-Forwarded-For` nur mit `trust-proxy` | Schutz vor Abfrage-Fluten, ohne normale Seitenaufrufe auszubremsen; gefälschte Adressen nur hinter einem Proxy vertrauenswürdig |
| D109 | **Web-Texte in den Nachrichten-Dateien** (`web.*`, ohne Small Caps), Oberfläche en/de im Frontend | Vorschau-Texte anpassbar wie alles andere; Small Caps gehören ins Spiel, nicht in Suchergebnisse |
| D110 | **Bot-Kämpfe ohne Match-Link** (`FinishedMatch#stored`) | Sie werden nicht gespeichert (D90) – der Link führte ins Leere |

### Nachtrag: schlichteres Design (2026-09-27)

Nutzerwunsch: Die Seiten sahen „zu sehr nach KI“ aus – schlichter, weniger rund, mehr Mini-Icons, trotzdem modern.
Gewählt (Rückfrage): feine Linien-Icons und 4 px Ecken.

- Weg: Verläufe, Glüh-Flächen, Glas-Unschärfe, Pillen-Badges, 16-px-Rundungen, Verlaufs-Schrift, Hover-Hüpfer.
- Neu: flache Flächen (`#0e0f11`/`#141518`), 1-px-Linien, 4 px Ecken, kleine eckige Tags, Tabellen und Raster-Zeilen,
  Farbquadrate für Kits und Gürtel, 12–14-px-Linien-Icons (`lucide-react` 1.48.0, ISC) an Überschriften, Kennzahlen,
  Fakten und Stats; Match-Liste auf dem Handy als Raster (kürzt mit „…“), kurze Ergebnis-Labels (Sieg/Niederlage/Remis/
  Abbruch); flaches Logo und Favicon.
- Vorschaubilder im selben Stil: kein Leuchten, dünne rote Linie oben, Trennlinie unter dem Kopf, 8-px-Rahmen.
- Geprüft mit Screenshots (390 px und 1280 px): kein Überlaufen, keine Script-Fehler; zwei Runden Nachbesserung
  (Match-Liste auf dem Handy abgeschnitten, Dauer und Zeit ohne Abstand).

| # | Entscheidung | Begründung |
|---|---|---|
| D111 | **Flaches Design mit Linien-Icons** (Lucide), 4 px Ecken, Tabellen statt Kachel-Stapeln | Nutzerwunsch; wirkt ruhiger und professioneller als Verläufe und Glows |

### Abweichungen Spec ↔ echte API

- Spec: „Rate-Limit und Caching“ – umgesetzt als Token-Bucket pro Besucher und Antwort-Cache mit Laufzeiten je Inhalt
  (Server 30 s, Profile/Bestenlisten 30 s, Matches 10 min, Bilder 5 min – 1 h, Köpfe 6 h).
- `WebService` aus der Spec heißt `WebService` (Lebenszyklus) + `WebServer` (HTTP) + `PaperWebData` (Daten).

### Offene Punkte

- Echter Discord-Post mit öffentlicher Adresse steht aus (lokal nicht möglich).
- Ohne Reverse-Proxy läuft die Seite nur über HTTP; für HTTPS einen Proxy (Caddy/nginx/Cloudflare) davor setzen und
  `trust-proxy: true`.
- Bestenlisten zeigen die Top 21 (wie im Spiel); Blättern und eine Spielersuche mit Vorschlägen wären Erweiterungen.
- Das Inventar am Match-Ende wird im Web nicht gezeigt (nur im Spiel über den Chat-Knopf).

---

## M7 – Mehr Kits, Live, Rating-Verlauf, Spielerkarte

Auf Wunsch (2026-09-27): die Vorschläge 1, 2, 6, 7, 8, 9, 10 nach M6 und mehr Standard-Kits. Aufgeteilt in M7–M11
(SPEC §7): M7 Kits + Live + Verlauf/Vergleich + Karte, M8 Lastprobe, M9 Clans, M10 Events/Turniere, M11 Bots/Training.

### Aufgaben

- [x] Kit-Regeln `win-condition: hits` mit `hits-to-win` (Boxing: Treffer machen keinen Schaden, N Treffer gewinnen die
  Runde), `soup` (Suppe heilt sofort 3,5 Herzen, Schüssel bleibt), `spleef` (Schnee der Arena abbaubar, ohne Drops);
  im Regel-Menü (Zahlen ±10, mit Shift ±50) und per `/kumite kit rule`
- [x] Sieben neue Standard-Kits, jetzt 14: Boxing, Soup, Axe (Axt, Schild, Armbrust), Mace (Streitkolben,
  Windladungen), Crystal (Kristalle, Anker, Totems), Spleef, Vanilla (Netherite, Totems, Perlen); neue Standard-Arena
  „Spleef“ (runde Schneefläche über dem Nichts, Rand aus Packeis)
- [x] Bots können Boxing (zählen Treffer), Soup (essen Suppen zuerst), Axe und Vanilla; Streitkolben in `BotWeapons`
- [x] Zuschauer-Menü (`LiveMenu`): `/spectate` ohne Namen und neues Lobby-Item (Slot 6) listen alle laufenden Matches
  mit Kit, Modus, Spielern, Zeit, Stand und Zuschauerzahl; aktualisiert sich jede Sekunde, Klick = zuschauen
- [x] `LiveSnapshots`: jede Sekunde ein Schnappschuss auf dem Main-Thread (Matches, Warteschlangen je Kit und Art,
  Spielerzahl) für `/api/live` – Web-Threads lesen nur die fertige Kopie
- [x] Webseiten: `/live` (laufende Matches, Warteschlangen, lädt alle 5 s neu, Link von der Startseite); Rating-Verlauf
  im Profil (Diagramm je Kit, Sparkline in der Kit-Tabelle); Vergleich `/vs/<A>/<B>` (Bilanz, letzte 20 Begegnungen,
  eigenes Vorschaubild), erreichbar über „Vergleichen mit …“ im Profil und „Direkter Vergleich“ auf 1v1-Match-Seiten
- [x] Spielerkarte `/card/<name>.png` (1200×400, Stil der Vorschaubilder), Knopf im Profil; `/profile [spieler]`
  schickt Profil- und Karten-Link in den Chat (nur mit `web.public-url`)
- [x] Daten ohne neue Migration: `MatchRepository#ratingHistory` (aus `rating_before/after`), `#versus`; Tests dazu
- [x] Bot-Szenario m7; m2/m3/m4/m6 an 14 Kits, 4 Arenen und das Live-Item angepasst

### Abnahme

| Kriterium | Ergebnis | Nachweis |
|---|---|---|
| Alle neuen Kits starten auf 1.21.4 und 1.21.11, ihre Sonderregel greift | ✅ | m7: Boxing – fünf Treffer gewinnen, Leben bleibt bei 20; Soup – 13,3 → 20 Leben und Schüssel in der Hand; Spleef – Schnee unter den Füßen abgebaut, keine Drops, Durchfallen verliert; Axe/Mace/Crystal/Vanilla starten mit ihren Items – **25/25** auf 1.21.4 und 1.21.11 |
| Ein laufendes Match erscheint im Menü und auf `/live`, Zuschauen von dort | ✅ | m7: ein dritter Spieler öffnet das Live-Menü, findet „KumiteBot vs KumiteRival“, Klick → Zuschauermodus; `/api/live` zeigt das Match mit beiden Spielern und ≥ 3 online |
| Diagramm, Vergleich und Karte sehen auf Handy und Desktop sauber aus | ✅ (Screenshots) | Chrome headless 390 px und 1280 px: Live, Profil mit Verlauf, Vergleich; Bilder Karte und Vergleichs-Vorschau – alle 200, kein Überlaufen, keine Script-Fehler |

Gefunden und behoben: Im Spleef-Kit war der Schnee nicht abbaubar (nur selbst gesetzte Blöcke) → neue Regel `spleef`;
„1 Draws“ auf Vergleichsseite und Vorschaubild → „Unentschieden: 1“; m2 prüfte noch 7 Kits/3 Arenen; in der CI sah
der Ranked-Test auf MySQL/MariaDB (eine gemeinsame Datenbank für alle Repository-Tests) das Ranked-Match des neuen
Verlauf-Tests → zählt jetzt nur die eigenen Spieler.

Zusätzlich: 261 Tests grün (lokal 2 übersprungen: MySQL/MariaDB ohne Docker). Bot-Kette auf frischem Plugin-Ordner (1.21.4, Web aus): **M2 47/47 + 2/2, M3 29/29 + 2/2, M4 54/54, M5 51/51, M6 52/52**, keine `WARN`/`ERROR` von Kumite.

### Messwerte

| Messung | Wert |
|---|---|
| JavaScript · CSS (gzip) | 265 KB (81 KB) · 15 KB (3,8 KB); M6: 241 KB (75 KB) – der Zuwachs sind Live, Vergleich und Diagramme |
| Plugin-JAR | 1,39 MB |
| Plugin-Start (1.21.4) · (1.21.11) | 2.273 ms · 1.285 ms (14 Kits, 4 Arenen) |
| Live-Schnappschuss | einmal pro Sekunde, nur Listen kopieren (keine DB, keine Blöcke); `/api/live` 2 s im Cache |

### Entscheidungen

| # | Entscheidung | Begründung |
|---|---|---|
| D112 | **Boxing als Sieg-Bedingung `hits`**: Treffer richten keinen Schaden an, gezählt werden die normalen Treffer-Stats | Kein zweiter Zähler; Kombos, Treffer und Zusammenfassung stimmen automatisch |
| D113 | **Suppe heilt sofort 3,5 Herzen** (Rechtsklick, auch ohne Hunger), die Schüssel bleibt im Slot; nur mit Regel `soup` | So kennen es Soup-Spieler; ohne Regel bleibt Suppe normales Essen |
| D114 | **Spleef über eine Regel statt über `build`**: nur Schnee/Schneeschicht der Arena, ohne Drops; der Journal-Reset stellt ihn wieder her | `build` bleibt „nur selbst Gesetztes“ – kein Kit kann versehentlich die Arena abreißen |
| D115 | **Live-Daten als Schnappschuss je Sekunde** (`LiveSnapshots`, `volatile`) statt Abfragen aus Web-Threads | Matches und Warteschlangen gehören dem Main-Thread; die Seite braucht keine Echtzeit |
| D116 | **Rating-Verlauf aus den gespeicherten Matches** (`rating_before/after` je Saison, max. 5.000 Punkte) | Keine neue Tabelle/Migration; Daten waren seit M3 da |
| D117 | **Vergleich zählt alle Matches mit beiden in verschiedenen Teams** (auch 2v2/Party, nie Bots), Bilanz über die letzten 500, Liste 20 | Einfach zu erklären; Bot-Kämpfe werden ohnehin nicht gespeichert |
| D118 | **Crystal, Mace und Spleef nicht in `bots.kits`** | Die Bots können Kristalle, Windladungen und Graben noch nicht – kommt mit M11 |
| D119 | **Live-Item auf Slot 6** (Kämpfe 0–2, Party 4, Eigenes 7–8) | Luftige Hotbar bleibt; Zuschauen ist „Spielen light“ und steht zwischen Party und Eigenem |

### Abweichungen Spec ↔ echte API

- Keine. Streitkolben (1.21) und Windladungen gibt es auf allen unterstützten Versionen.

### Offene Punkte

- Bestehende Installationen bekommen die neuen Kits/Arena über `/kumite kit defaults` und `/kumite arena defaults`,
  das Live-Item nur mit neuer `hotbar.yml` (Zustände sind *opaque*).
- Soup ohne Nachfüllen (Suppen aus einer Kiste o. Ä.) – eine Runde endet, wenn die Suppen leer sind.
- Die Live-Seite fragt alle 5 s neu, kein Push (SSE/WebSocket) – für die Anzeige genügt das.
- Die Spielerkarte zeigt Matches, Siege und Siegquote; Gürtel/Rating je Kit wären eine Erweiterung.

---

## M8 – Lastprobe

Ziel aus SPEC §8: 100 parallele 1v1-Matches auf einem 8-GB-Server ohne spürbaren Tick-Einbruch durch Kumite, gemessen
mit spark. Gemessen auf dem Entwicklungsrechner (Ryzen 5 5500, 6 Kerne/12 Threads, 16 GB): Server und 200 Clients
teilen sich die Kerne, die Werte sind also eher zu hoch als zu niedrig.

### Aufgaben

- [x] Lastclients `tools/bot/load/swarm.mjs`: 200 schlanke Clients (minecraft-protocol, ohne Mineflayer-Welt und
  -Physik) in 4 Node-Prozessen – anstellen (`/queue classic`), zum Gegner laufen, mit voller Aufladung schlagen (etwa
  jeder zweite Schwung trifft), nach dem Match neu anstellen
- [x] `load-test.mjs` startet den Server selbst und misst drei Phasen à 60 s (Leerlauf, 200 Spieler in der Lobby,
  alle im Kampf) mit `spark tps`/`spark health`, `paper chunkinfo` und einer Java-Flight-Recorder-Aufnahme;
  `JfrShare.java` wertet sie aus (Kumite-Anteil am Main-Thread, Einstiegspunkte, GC-Pausen). Nichts wird hochgeladen
- [x] Seitenleiste: Aktualisierung über 20 Ticks verteilt, gerenderte Zeilen werden pro Runde für alle mit gleichen
  Werten wiederverwendet (vorher alle Spieler in einem Tick)
- [x] Arena-Welt: eigene Sichtweite (`arenas.view-distance: 6`) und Simulationsdistanz (`arenas.simulation-distance: 4`)
- [x] Enges Arena-Raster: `arenas.slot-spacing` 256 statt 1024, Rand 64 statt 128 Blöcke (Arenen bis 128 Blöcke breit);
  Warnung beim Start, wenn sich Kopien bei der eingestellten Sichtweite sehen könnten
- [x] Locator-Bar (1.21.6+) aus: in der Arena-Welt immer, in der Lobby über `lobby.no-locator-bar` (Standard an)
- [x] `kumite arena pool build` erlaubt bis `max-instances` Kopien (vorher höchstens 64)
- [x] Tests: Config (Sicht-/Simulationsdistanz, Abstand), Standard-Arenen passen ins neue Raster

### Abnahme

| Kriterium | Ergebnis | Nachweis |
|---|---|---|
| 100 parallele 1v1-Matches ohne spürbaren Tick-Einbruch durch Kumite, gemessen mit spark | ✅ mit Einschränkung (s. u.) | 1.21.4, 200 Clients, 6 GB Heap mit Aikar-Flags, laufende Match-Wechsel (Ø 92, min 77 Matches gleichzeitig, 800 Anmeldungen zur Warteschlange im Lauf): **TPS 20,0**, Tick Median 14,2 ms · 95 % 31,3 ms · max 103 ms; **Kumite 2,7 ms pro Tick** (14 % des Main-Threads). Dauerkampf ohne Wechsel (100 Matches): Median 9,7 ms · 95 % 17,5 ms, Kumite 1,5 ms. 1.21.11: TPS 19,8–20, Median 16,8 ms · 95 % 58,5 ms, Kumite 3,1 ms |

Einschränkung: Einzelne Ticks bis ~150 ms entstehen durch G1-Pausen (Young GC bei 3–4 GB belegtem Heap), nicht durch
Kumite. Ohne die Änderungen dieses Milestones lief der Heap voll (GC-Pausen bis 1,3 s) und auf 1.21.11 blieb der Server
ganz stehen (Watchdog „has not responded for 25 seconds“, s. Locator-Bar).

Zusätzlich: 262 Tests grün (lokal 2 übersprungen: MySQL/MariaDB ohne Docker). Bot-Kette auf frischem Plugin-Ordner (1.21.4, Web aus): **M2 47/47 + 2/2, M3 29/29 + 2/2, M4 54/54, M5 51/51, M6 52/52, M7 20/20**, keine `WARN`/`ERROR` von Kumite.

### Messwerte

Kampfphase, je 60 s, 200 Clients auf 1.21.4 (außer letzte Zeile):

| Lauf | Stand | Tick Median / 95 % / max | Heap (spark) | längste GC-Pause | Kumite ms/Tick |
|---|---|---|---|---|---|
| 1 | M7-Stand (Pool nicht vorgebaut: `pool build` erlaubte nur 64) | 4,0 / 43,9 / 145 ms | 4,5 / 5 GB | – | 2,4 (Seitenleiste allein 31 % des Main-Threads) |
| A | Seitenleiste verteilt, Arena-Sichtweite 10 | 9,8 / 42,5 / 1.336 ms | voll | 1.242 ms | 1,7 |
| B | + Arena-Sichtweite 6 | 7,6 / 11,5 / 101 ms | 4,7 / 5 GB | 1.059 ms | 1,3 |
| C | + 6 GB Heap, Aikar-Flags | 6,8 / 11,1 / 139 ms | 5,2 / 6 GB | 130 ms | 1,3 |
| E | + Raster 256, Simulation 4 | 9,7 / 17,5 / 138 ms | 2,5 / 6 GB | 126 ms | 1,5 |
| F | wie E, Schwarm mit Match-Wechseln | 14,2 / 31,3 / 103 ms | 3,5 / 6 GB | 119 ms | 2,7 |
| 1.21.11 | wie F, Locator-Bar aus | 16,8 / 58,5 / 155 ms | 4,4 / 6 GB | 137 ms | 3,1 |

- B–E: Der Schwarm schickte den Schwung vor dem Angriff; die Treffer waren dadurch schwach, Matches endeten kaum (Dauerkampf).
  F und 1.21.11 mit korrigierter Reihenfolge – realistischer Wechsel aus Start, Kampf, Ende, Neu-Anstellen.
- Lobby mit 200 Spielern an einem Punkt: Median 8 ms (1.21.4) bzw. 14 ms (1.21.11), Kumite 0,05–0,7 ms – der Rest ist
  Vanilla-Entity-Tracking. 95 % vorher 32,7 ms (Seitenleiste in einem Tick), nachher 8,6 ms.
- Speicher nach dem Bau von 110 Kopien: vorher ~3,2 GB nach GC (≈ 96.000 geladene Chunks: jede Kopie hält über ihr
  Plugin-Ticket einen Ring von ~29×29 teilweise erzeugten Chunks mit je 24 Sektionen), mit Raster 256 ~2 GB belegt.
- Tickende Chunks im Kampf: 18.464 (Simulation 6) → 9.264 (Simulation 4).
- 110 Kopien der Dojo-Arena bauen: 64–89 s, höchstens 1,6–2,1 ms Arena-Arbeit pro Tick (Budget 3 ms).
- Kumite im Kampf verteilt sich auf Seitenleiste (~5 %), `/queue` (~2 %), Treffer (~2 %), Match-Ende (~2 %),
  Arena-Reset/-Prüfung (~1 %), Sichtbarkeit (~1 %) – kein einzelner großer Posten mehr.

### Entscheidungen

| # | Entscheidung | Begründung |
|---|---|---|
| D120 | **Lastclients auf Protokollebene** statt Mineflayer, Lasttest startet den Server selbst | 200 Mineflayer-Bots mit Welt und Physik bräuchten mehrere GB und Kerne; so bleibt die Last beim Server |
| D121 | **Profil per Java Flight Recorder**, spark für TPS/Tick-Zeiten | Der spark-Profiler lädt Profile auf spark.lucko.me hoch, und async-profiler gibt es unter Windows nicht; JFR bleibt lokal und ist im JDK |
| D122 | **Seitenleiste über 20 Ticks verteilt** + Zeilen-Cache pro Runde | Gleiche Arbeit, aber kein 40-ms-Tick pro Sekunde; gleiche Zeilen (Online, Saison, Kit) werden einmal gerendert |
| D123 | **Eigene Sicht- (6) und Simulationsdistanz (4) für die Arena-Welt** | Arenen sind klein; weniger Chunks pro Match (Erzeugen, Senden, Ticken) – bei Sichtweite 10 lief der Speicher voll |
| D124 | **Raster 256 statt 1024 Blöcke, Rand 64** | Plugin-Tickets halten einen Ring von ~13 Chunks um jede Kopie geladen; eng liegende Kopien teilen ihn (Speicher im Kampf 5,2 → 2,5 GB). Mit Sichtweite 6 bleiben sie außer Sicht; Warnung, falls nicht |
| D125 | **Locator-Bar aus** (Arena-Welt immer, Lobby abschaltbar) | Ab 1.21.6 ist jeder Spieler ein Wegpunkt für alle in derselben Welt: n² Updates pro Bewegung, und in der Arena würde sie Spieler anderer Arenen zeigen |
| D126 | **Maßstab „8-GB-Server“ = 6 GB Heap mit Aikar-Flags** | So empfiehlt Paper Server einzurichten; mit Standard-Flags und 5 GB lief der Heap bei 100 Matches voll |

### Abweichungen Spec ↔ echte API

- Spec: „gemessen mit spark“ – Tick-Zeiten, CPU und Speicher mit spark; das Profil per JFR (D121).
- Paper-Plugin-Tickets haben einen festen Level (31); einen kleineren Ring um Arena-Chunks gibt die API nicht her.

### Offene Punkte

- G1-Pausen bis ~150 ms bei 100 Matches. Weiter senken ließe sich der Speicher, indem leere Kopien nach Leerlauf
  freigegeben (Pool schrumpft nach Spitzen) oder die Arena-Welt gespeichert und leere Kopien entladen werden –
  eine Architekturentscheidung für später.
- 1.21.11: Papers Ticket-Aufräumen (`purgeStaleTickets`) kostet bei vielen Teleports ~17 % des Main-Threads – nicht Kumite.
- 200 Spieler an einem Punkt der Lobby kosten 8–14 ms (Vanilla-Entity-Tracking); verteilte Lobby-Spawns wären eine Idee.
- Clients und Server auf derselben Maschine; ein Test auf echter Server-Hardware steht aus.
- Bestehende Installationen behalten `slot-spacing: 1024` (der Merger ändert keine Werte) – von Hand auf 256 setzen,
  wenn alle Arenen höchstens 128 Blöcke breit sind.
- Im Offline-Mode fragt Paper für das Kopf-Item der Hotbar Skins bei Mojang an (429 im Log) – nur Testserver.

---

## M9 – Clans

### Aufgaben

- [x] Core (`gg.kumite.core.clan`, getestet): `Clan` (unveränderlich, genau ein Leiter), `ClanMember`, `ClanRole`
  (Rechte), `ClanNames` (Tag 2–5 Buchstaben/Ziffern, Name 3–24, eindeutig ohne Groß/klein), `ClanRecord`,
  `ClanWarRating` (Elo, K 32), `ClanWarTally` (Duelle zählen)
- [x] Datenbank: Migrationen V9 `clans`, V10 `clan_members`, V11 `clan_wars` (SQLite und MySQL), `ClanRepository`
  (Laden, Gründen mit Eindeutigkeit in einer Transaktion, Mitglieder, Rollen, Übergabe, Auflösen, Krieg + beide
  Clan-Stände in einer Transaktion, Kriegsliste, beste Ratings je Mitglied); Tests auch gegen MySQL/MariaDB
- [x] `ClanService`: alle Clans im Speicher (Lesen von jedem Thread), gründen, einladen (mit Knöpfen, 60 s),
  annehmen/ablehnen, verlassen, entfernen, befördern/zurückstufen, Leitung übergeben, auflösen mit Bestätigung,
  Clan-Chat (`/clan chat`, Präfix `#`), `/clan info`, Rangliste und Stärke (alle 5 min und nach Saisonwechsel)
- [x] Clan-Kriege (`ClanWarService`): `/clan war [tag] [kit] [anzahl]` → Annehmen/Ablehnen (Leitung/Offiziere) →
  Anmelden per Knopf (`/clan war join`) → alle Duelle gleichzeitig als normale 1v1-Matches → Auswertung, Elo für beide
  Clans, Speichern, Nachricht an beide Clans und an den Server
- [x] Anzeige: Tag im Chat (`<clan>` im Format, ältere Formate bekommen ihn vor den Namen), in der Tab-Liste
  (`clans.tab-list-tag`), in der Seitenleiste (Zeile „Clan“), PlaceholderAPI `%kumite_clan_tag|name|role|rating|rank%`
- [x] Menüs `clan`, `clan-none`, `clan-top` (6 Reihen): Kopf mit Rating/Rang/Stärke, Mitglieder mit Rolle und Status
  (Leitung: Klick befördert/stuft zurück, Shift-Klick entfernt), Rangliste, Kriegs-Info, Verlassen/Auflösen
- [x] Web: `/api/clans`, `/api/clans/<tag>`, Seiten `/clans` und `/clan/<tag>` (Mitglieder, Kriege mit Duellen und
  Rating-Änderung), Vorschaubild `/og/clan/<tag>.png`, Clan-Tag im Profil, Link „Clans“ im Kopf
- [x] Config `clans` (an/aus, Größe, Einladungszeit, Chat-Präfix, Tab-Liste, Kriegs-Zeiten, Anzahl, K, Ansage),
  alle Texte en/de, Bot-Szenario m9

### Abnahme

| Kriterium | Ergebnis | Nachweis |
|---|---|---|
| Zwei Clans tragen mit Test-Clients einen Clan-Krieg aus, das Ergebnis erscheint im Spiel und im Web | ✅ | m9 mit 4 Clients: Clans KBT und RVL gegründet, Einladung/Annahme, Beförderung; Krieg in Sumo mit 2 Duellen gleichzeitig → „Clan war won! KBT 2–0 RVL · rating 1016 (+16)“, Verlierer 984 (−16), Ansage an alle; Rangliste im Menü und `/clan info` („Rating 984 (#2)“); Web: `/api/clans` mit KBT 1016 vor RVL 984, Clan-Seite mit Krieg 2–0 und beiden Duellen, Vorschaubild, Clan im Profil – **44/44 auf 1.21.4 und 1.21.11** |

Zusätzlich: Tag in Chat, Tab-Liste und Seitenleiste, Clan-Chat bleibt im Clan, Rechte (Mitglieder laden nicht ein,
Offiziere entfernen die Leitung nicht, nur die Leitung löst auf), Verlassen/Entfernen/Auflösen samt Web-Rangliste
wieder leer – alles in m9. Screenshots der Clan-Seiten (390 px und 1280 px): kein Überlaufen, keine Script-Fehler;
dabei behoben: die Spalte „Seit“ erschien auf dem Handy trotz Ausblendung, und Daten zeigten die Uhrzeit mit.
269 Tests grün (lokal 2 übersprungen). Bot-Kette auf frischem Plugin-Ordner (1.21.4, Web aus): **M2 47/47 + 2/2, M3 29/29 + 2/2, M4 54/54, M5 51/51, M6 52/52, M7 20/20, M9 39/39**, keine `WARN`/`ERROR` von Kumite.

### Messwerte

| Messung | Wert |
|---|---|
| Plugin-JAR | 1,51 MB |
| JavaScript · CSS (gzip) | 272 KB (82 KB) · 16 KB (4,0 KB) |
| Plugin-Start (1.21.4) · (1.21.11) | 2.955 ms · 1.520 ms (Clans werden danach im Hintergrund geladen) |
| Clan-Krieg mit 2 Duellen | Start sofort, sobald beide Seiten voll sind; Ergebnis direkt nach dem letzten Duell |

### Entscheidungen

| # | Entscheidung | Begründung |
|---|---|---|
| D127 | **Clans im Speicher als unveränderliche Objekte**, Änderungen im Hintergrund in die Datenbank; nur das Gründen wartet auf sie (Id, Eindeutigkeit) | Chat, Tab-Liste, Web und Platzhalter lesen von fremden Threads – ohne Sperren und ohne Datenbank im Tick |
| D128 | **Rangliste nach Clan-Rating (Elo aus Kriegen, Start 1000, K 32)**, die Stärke (Durchschnitt der besten platzierten Ratings der fünf stärksten Mitglieder) steht daneben und entscheidet bei Gleichstand | Kriege sollen zählen (Spec); die Stärke ordnet neue Clans ohne Kriege und zeigt, wie gut die Mitglieder sind. Präzisierung der Spec („aus den Ratings der Mitglieder“) |
| D129 | **Krieg = N gleichzeitige 1v1-Duelle als normale, ungewertete Matches** (`Match.Origin.CLAN_WAR`); mehr Siege gewinnen, Unentschieden und abgebrochene Duelle zählen für niemanden | Nutzt Arenen, Zuschauen, Zusammenfassung und Match-Seiten; alle kämpfen gleichzeitig statt nacheinander zu warten |
| D130 | **Anmeldung per Knopf** statt Aufstellung durch die Leitung; Start, sobald beide Seiten voll sind, sonst nach 60 s mit so vielen Paaren wie die kleinere Seite hat | Wer online und bereit ist, kämpft; kein Warten auf Abwesende |
| D131 | **Party-Mitglieder und Spieler in Warteschlange oder Match können sich nicht anmelden** | Party-Mitglieder kämpfen nur gemeinsam; niemand wird aus einem laufenden Kampf gezogen |
| D132 | **Kriege behalten Tag und Name beider Clans**, die Clan-Id wird beim Auflösen leer | Die Kriegs-Historie des anderen Clans bleibt lesbar |
| D133 | **Chat-Tag über `<clan>` im Format**, ältere Formate ohne `<clan>` bekommen ihn vor den Namen; Tab-Liste per `playerListName` (abschaltbar) | Bestehende Installationen zeigen den Tag ohne Handarbeit |
| D134 | **Clan-Chat mit `#`** (wie `@` für Partys) | Gleiches Muster, beide gleichzeitig nutzbar |

### Abweichungen Spec ↔ echte API

- Keine. Match-Ende über einen neuen Hook `MatchService#onEnd`; Duelle, deren Arena nie bereit wurde, beendet
  `onCleanup` (ohne Ergebnis).

### Offene Punkte

- Kein Tag über dem Kopf (Nametag): bräuchte Scoreboard-Teams in jedem Spieler-Scoreboard.
- Clans haben keine Farbe/kein Banner; der Tag ist Text in `<accent>`.
- Kein Schutz gegen abgesprochene Kriege (immer dieselben zwei Clans) wie beim Ranked-Schutz – bei Bedarf später.
- Tags wie `JOIN` oder `DENY` kollidieren mit `/clan war join|deny`; solche Clans lassen sich nur nicht per Befehl
  herausfordern (sehr selten).
- Bestehende Installationen: die neue Seitenleisten-Zeile und `<clan>` im Chat-Format kommen nur mit neuen Texten
  (Merger); der Chat-Tag erscheint trotzdem vor dem Namen.


### Nachtrag: offene Punkte behoben (2026-09-27)

Auf Wunsch vor M10: alles, was in den Berichten als Fehler oder Risiko offen war.

| Offener Punkt (aus) | Lösung |
|---|---|
| Geänderte Standardtexte/Layouts erreichen bestehende Installationen nicht (M4, M7 Hotbar, M9 Seitenleiste/Chat-Format) | `defaults-history.json`: jeder frühere Standardwert von `messages/*.yml`, `menus.yml`, `hotbar.yml` (aus der Git-Historie, 1.770 Werte); `YamlUpgrader` ersetzt beim Laden Werte, die noch einem früheren Standard gleichen, durch den aktuellen – geänderte bleiben, Kommentare und Formatierung auch. `updateDefaultsHistory` + Test halten die Historie aktuell |
| Speicher/GC-Pausen durch Arena-Kopien nach Spitzen (M8) | `arenas.idle-release: 10m`: Kopien über `warm-instances`, die so lange ungenutzt waren, geben ihre Chunk-Tickets ab; der Slot wird bei Bedarf neu gebaut (Test: 14 Kopien → nach 1 min 8, je Arena 2 bleiben) |
| Alte Installationen behalten `slot-spacing: 1024` (M8) | Hinweis im Log, wenn alle Arenen in 256 passen (Einstellungen werden nie automatisch geändert) |
| Mojang-Anfragen (429) für Kopf-Items im Offline-Mode (M8) | Köpfe ohne Skin-Daten bekommen kein Profil mehr (Standardkopf), wenn der Server offline läuft |
| Kein Tag über dem Kopf (M9) | Teams `kc_<tag>` in jedem Spieler-Scoreboard, Präfix = Clan-Tag; `clans.name-tag` (abschaltbar, falls ein anderes Plugin Namensschilder verwaltet) |
| Keine Clan-Farbe/kein Banner (M9) | `/clan color <farbe|none>` (Leitung): 14 benannte Farben, Tag in Chat, Tab-Liste, über dem Kopf und im Web in der Farbe, Menü-Symbol = Banner in der Farbe; Migration V12 |
| Abgesprochene Kriege (M9) | `clans.war.repeat-window: 24h`: der 2. Krieg derselben Clans zählt 1/2, der 3. 1/3 …; beide Clans werden beim Annehmen informiert |
| Tags wie `JOIN`/`DENY` kollidieren mit Befehlen (M9) | Reservierte Tags (`join`, `deny`, `top`, `info`, `chat`) werden abgelehnt |

Bewusst nicht geändert: Suppen ohne Nachfüllen (so ist Soup gedacht), die Live-Seite fragt weiter alle 5 s (genügt),
der echte Discord-Post braucht eine öffentliche Adresse, Papers Ticket-Aufräumen auf 1.21.11 ist nicht Kumite, und die
Lastprobe auf echter Server-Hardware steht aus.

Abnahme: m9 erweitert (reservierte Tags, Farbe in Tab-Liste und Web, Tag über dem Kopf, zweiter Krieg zählt 50 % →
„rating 1023 (+7)“) – **60/60 auf 1.21.4 und 1.21.11**; `ConfigServiceTest` prüft das Aktualisieren alter Standards
(Hotbar ohne Live-Item, Chat-Format ohne `<clan>`) mit echten Dateien; Pool-Test für die Freigabe. Bot-Kette auf frischem Plugin-Ordner (1.21.4, Web aus): **M2 47/47 + 2/2, M3 29/29 + 2/2, M4 54/54, M5 51/51, M6 52/52, M7 20/20, M9 55/55**.

| # | Entscheidung | Begründung |
|---|---|---|
| D135 | **Historie aller früheren Standardwerte statt Versionsnummern pro Text** | Funktioniert rückwirkend für jede ältere Installation; ein Test verhindert, dass ein geänderter Standard fehlt |
| D136 | **Nur Texte, Menüs und Hotbar werden aktualisiert, nie `config.yml`** | Einstellungen sind Entscheidungen des Admins, Texte und Layouts sind Aussehen |
| D137 | **Leere Kopien nach Leerlauf freigeben** statt sie dauerhaft zu halten | Der Speicher einer Spitze ist später wieder frei; neu bauen kostet ~0,6 s pro Kopie im Tick-Budget |
| D138 | **Clan-Farben aus den benannten Minecraft-Farben** (ohne Schwarz/Dunkelgrau) | Lesbar auf dunklem Chat, passen zu Bannern, gehen durch Chat, Tab-Liste, Teams und Web |
| D139 | **Wiederholte Kriege zählen 1/(1+n)** statt verboten | Revanchen bleiben möglich und machen Spaß, Rating-Farmen lohnt nicht |

## M10 – Events und Turniere

### Aufgaben

- [x] Core (`gg.kumite.core.event`, getestet): `Bracket` (K.-o.-Baum, Setzliste 1 gegen N, Freilose für die besten
  Setzplätze, Ergebnisse, Sieger, Rundennamen), `KingOfTheHill` (Punkte pro Sekunde allein auf dem Hügel)
- [x] `EventService`: ein Event zur Zeit, `/event host <tournament|sumo|koth> <kit> [punkte]` (Recht
  `kumite.event.host`), Ansage an alle mit [Mitmachen]-Knopf, Erinnerung nach 30 s/10 s, Start nach
  `events.signup-time` oder mit `/event start`, `/event cancel`, `/event` (Stand), `/event join|leave`
- [x] Turnier: Setzliste nach Rating (Ranked-Kits), sonst zufällig; jede Paarung startet als normales ungewertetes
  1v1, sobald beide frei sind; Rundenansage, Gegner-Nachricht, Freilos-Nachricht, kampflos weiter bei Verlassen/Quit,
  Unentschieden werden bis zu dreimal wiederholt; ein Kampf ohne Ergebnis (Arena nie bereit) zählt wie ein
  Unentschieden, ein Sumo-Kampf ohne Ergebnis wird neu ausgelost, King of the Hill endet mit den meisten Punkten;
  verliert das Kit seine Arena (z. B. per Reload), wird das Event abgebrochen statt ewig zu warten
- [x] Sumo-Event: zwei zufällige Spieler kämpfen, alle anderen schauen zu, Verlierer scheidet aus, 3 s Pause
- [x] King of the Hill: ein Alle-gegen-alle-Match, alle starten auf einem Ring um den Hügel (`SpawnLayout.Shape.RING`),
  Hügel = Mitte der Spawns, Punkte in der Actionbar, Ziel erreicht oder letzter Stehender gewinnt, bei Zeitablauf die
  meisten Punkte
- [x] Wartende Spieler im Zustand `Activity.EVENT` (eigene Hotbar `event` mit Verlassen-Item, keine
  Warteschlangen/Duelle/Bots), Party-Mitglieder
  und Spieler in Warteschlange oder Match können nicht mitmachen, `/leave` verlässt das Event
- [x] Datenbank: Migration V13 `events` (SQLite und MySQL, Details als JSON), `EventRepository`; Tests auch gegen
  MySQL/MariaDB
- [x] Web: `/api/events`, `/api/events/<id>`, Seiten `/events` (laufendes Event + letzte 20) und `/event/<id>`
  (Turnierbaum, Sumo-Kämpfe, Hügel-Punkte, Spieler; aktualisiert sich alle 3 s, bis das Event vorbei ist), laufendes
  Event auch auf `/live`, Link „Events“ im Kopf, Meta-Tags
- [x] Config `events` (Anmeldezeit, min./max. Spieler, Sumo-Pause, Hügel-Radius und -Punkte), alle Texte en/de,
  Bot-Szenario m10

### Abnahme

| Kriterium | Ergebnis | Nachweis |
|---|---|---|
| Ein Turnier mit mindestens acht Test-Clients läuft bis zum Sieger durch, die Webseite zeigt den Baum | ✅ | m10 mit 10 Clients: Turnier mit **9 Spielern** in Sumo (Baum 16, 7 Freilose, 8 Kämpfe) → „★ KumiteBot wins the Tournament in Sumo!“ an alle, Champion-Titel, jeder Verlierer genau einmal „You're out“; Web: `/api/events/<id>` mit 4 Runden, 7 Freilosen, 8 Kämpfen mit Match-Id und Sieger im Finale, Seite `/event/<id>` mit Titel „Tournament · Sumo · Kumite“ – **65/65 auf 1.21.4 und 1.21.11** |

Zusätzlich in m10: Rechte, unbekannte Arten/Kits, zweites Event wartet, Anmeldung/Verlassen per `/leave` samt
Hotbar-Wechsel, `/event start` mit zu wenigen hält die Anmeldung offen, Abbruch an alle, Party und Warteschlange können
nicht mitmachen; Turnier zu dritt mit kampflosem Finale (Freilos-Spieler verlässt), Sumo-Event zu viert startet von
selbst, die anderen schauen zu, ein Zuschauer verlässt den Server, das Event läuft weiter und er ist danach frei;
King of the Hill zu dritt: niemand startet auf dem Hügel, zwei darauf = umkämpft, einer allein gewinnt mit 5 Punkten;
alle Web-Daten. Screenshots der Event-Seiten und von `/live` mit laufender Anmeldung (390 px und 1280 px): kein
Überlaufen, keine Script-Fehler; dabei ergänzt: kampflose Paarungen tragen ein „Walkover“-Schild. Wartende hatten
zuerst die Warteschlangen-Hotbar („Leave the queue“) – jetzt eine eigene Hotbar `event` („Leave the event“); bestehende
Installationen bekommen sie beim Start ergänzt (Log: „hotbar.yml: added 1 new option(s): event“, m6 52/52). 281 Tests grün
(lokal 2 übersprungen). Bot-Kette auf frischem Plugin-Ordner (1.21.4, Web aus): **M2 47/47 + 2/2, M3 29/29 + 2/2, M4 54/54,
M5 51/51, M6 52/52, M7 20/20, M9 55/55, M10 58/58**, keine `WARN`/`ERROR` von Kumite.

### Messwerte

| Messung | Wert |
|---|---|
| Plugin-JAR | 1,56 MB |
| JavaScript · CSS (gzip) | 281 KB (85 KB) · 19 KB (4,4 KB) |
| Plugin-Start (1.21.4) · (1.21.11) | 2,0–2,9 s · 1,5–1,6 s (mehrere Läufe) |
| Turnier mit 9 Spielern (8 Kämpfe in Sumo), Ansage bis Sieger | ≈ 33 s inkl. Anmeldung der Bots (1.21.4 und 1.21.11), Paarungen laufen parallel |
| Sumo-Event mit 4 Spielern (2 Kämpfe) · King of the Hill (5 Punkte) | ≈ 18 s nach 60 s Anmeldung · ≈ 10 s ab der Ansage |

### Entscheidungen

| # | Entscheidung | Begründung |
|---|---|---|
| D140 | **Ein Event zur Zeit**, veranstaltet mit `kumite.event.host` (Standard: OP) | Die Ansage an alle und die Wartenden bleiben übersichtlich; mehrere parallele Events brauchen erst ein Menü |
| D141 | **Jede Paarung startet, sobald beide frei sind**, statt Runde für Runde | Niemand wartet auf den langsamsten Kampf; ein Baum mit Freilosen ist so schneller durch |
| D142 | **Setzliste nach Rating in Ranked-Kits, sonst zufällig; Freilose für die besten Setzplätze** (Standard-Reihenfolge 1–16, 8–9 …) | Die Besten treffen sich spät; so kennt man es von echten Turnieren |
| D143 | **Unentschieden bis zu dreimal wiederholen, dann kommt der besser Gesetzte weiter** | Ein Turnier endet immer, auch wenn zwei nur stehen |
| D144 | **Verlassen oder Quit = kampflos für den Gegner**; wer geht, bekommt keine „ausgeschieden“-Nachricht | Kein Warten auf Abwesende, und der Baum zeigt den Grund (Walkover) |
| D145 | **Sumo-Event = zwei zufällige Spieler nacheinander, die anderen schauen zu** | So läuft ein Sumo-Event auf Practice-Servern; Präzisierung von „alle gegen alle in Runden“ |
| D146 | **King of the Hill als ein Alle-gegen-alle-Match mit Ring-Aufstellung**; Hügel = Mitte der Spawns, Radius höchstens halber Ring-Radius | Mit zwei Spawns stellte die normale Aufstellung bei ungerader Zahl einen Spieler genau auf den Hügel; so startet niemand darauf, auch im kleinen Sumo-Ring |
| D147 | **Event-Kämpfe sind normale, ungewertete Matches** (`Match.Origin.EVENT`) | Arenen, Zuschauen, Zusammenfassung, Stats und Match-Seiten gelten automatisch; Events verändern kein Rating |
| D148 | **Ein Event = eine Zeile mit JSON-Details**; die Seite liest dasselbe Modell live (Schnappschuss) und danach aus der Datenbank | Baum, Kämpfe und Punkte je Art ohne weitere Tabellen; abgebrochene Events werden nicht gespeichert |

### Abweichungen Spec ↔ echte API

- Keine. Match-Ende über die Hooks `MatchService#onEnd`/`onCleanup` (wie bei Clan-Kriegen), `/leave` über einen neuen
  Hook `MatchCommands#addLeaveHandler`.

### Offene Punkte

- Nur ein Event zur Zeit und kein Event-Menü: Beitreten per Chat-Knopf oder `/event join`.
- Turniere nur 1v1 und einfaches K.-o. (kein Best-of, keine Doppel-K.-o., keine 2v2-Turniere).
- Ein laufendes Event endet beim Server-Stopp ohne Eintrag (die Kämpfe darin sind als Matches gespeichert).
- King of the Hill nimmt die Mitte der Spawns; in eigenen Arenen mit Hindernissen in der Mitte oder auf dem Ring
  muss der Admin passende Spawns setzen. Die Match-Seite nennt den Modus „Party FFA“.
- Auf dem Handy scrollt ein Baum mit drei oder mehr Runden seitlich innerhalb seines Kastens.
- Kein eigenes Vorschaubild für Events (Server-Bild).
- Nicht per Bot geprüft: wartende Turnier-Spieler, die per `/spectate` zuschauen, werden für ihren Kampf zurückgeholt;
  Kämpfe ohne Ergebnis (Arena nie bereit) – beides nur im Code und per Durchsicht.

---

## Ideen für später

- HikariCP-Logausgaben leiser stellen (Logger-Level per Log4j-API beim Start).
- Config-Migrationen über `config-version`, sobald ein Key umbenannt wird.
- Write-behind-Queue für gebündelte Stats-Schreibvorgänge (M2/M3).
- Smoke-Test mit echtem Paper-Server als Gradle-Task (`smokeTest`), auch in der CI.
- `kumite-api` per `maven-publish` veröffentlichen.
- Debug-Ausgabe optional an Admins im Spiel spiegeln.
- Folia-Implementierung von `PaperScheduler` (`ServerBuildInfo#isBrandCompatible` zur Erkennung).
- Kisteninhalte und Entities (Rüstungsständer, Rahmen) in Arena-Vorlagen.
- Gamerules über `Registry.GAME_RULE`/`GameRules`, sobald die Untergrenze ≥ 1.21.11 ist.
- Arena-Vorschau als Menü mit Karten-Icon; Arena-Rotation/Gewichtung pro Kit.
- Bot-Szenarien in der CI (Paper-Server im Container, Mineflayer) statt nur lokal.
- Bot-Tests auf der neuesten Version über ViaVersion/ViaBackwards (nur lokal), bis Mineflayer 26.x kann.
- Zuschauer-Hotbar über Abenteuermodus, sobald Kollisionen mit versteckten Spielern geprüft sind (D62).
- Warteschlangen-Schätzung („~20 s“) im Menü.
