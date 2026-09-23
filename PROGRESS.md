# PROGRESS – Kumite

Stand pro Milestone, offene Punkte, Entscheidungen mit Begründung und Ideen für später.

| Milestone | Status |
|---|---|
| M0 – Fundament | ✅ fertig (2026-09-23), wartet auf OK |
| M1 – Kits und Arenen | ⏳ offen |
| M2 – Matches und Warteschlangen | ⏳ offen |
| M3 – Ranked, Stats und Saisons | ⏳ offen |
| M4 – Lobby, Menüs, Scoreboard, Kosmetik | ⏳ offen |
| M5 – Partys und 2v2 | ⏳ offen |
| M6 – Web-Profile und Match-Seiten | ⏳ offen |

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
| CI baut bei jedem Push | ⚠️ teilweise | Workflow steht und ist mit `actionlint` fehlerfrei; identischer Befehl lokal grün (inkl. Docker-Tests). **Ein echter Run braucht ein GitHub-Repo** – noch kein Remote |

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

- **CI-Run auf GitHub**: braucht ein Repository (Remote + Push). Danach prüfen, dass der Run grün ist.
- Paper **26.3** testen, sobald es stabil ist.
- HikariCP schreibt INFO-Zeilen („Starting…“, „Shutdown completed“) in die Konsole – keine Warnungen, aber Rauschen.
- Erster Start lädt ≈ 17 MB Libraries (u. a. protobuf für MySQL Connector/J); danach gecacht.
- MySQL/MariaDB führen DDL nicht transaktional aus → Migrationen klein halten.

---

## Ideen für später

- HikariCP-Logausgaben leiser stellen (Logger-Level per Log4j-API beim Start).
- Config-Migrationen über `config-version`, sobald ein Key umbenannt wird.
- Write-behind-Queue für gebündelte Stats-Schreibvorgänge (M2/M3).
- Smoke-Test mit echtem Paper-Server als Gradle-Task (`smokeTest`), auch in der CI.
- `kumite-api` per `maven-publish` veröffentlichen.
- Debug-Ausgabe optional an Admins im Spiel spiegeln.
- Folia-Implementierung von `PaperScheduler` (`ServerBuildInfo#isBrandCompatible` zur Erkennung).
