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
| Abhängigkeits-Updates prüfen | Versionen stehen zentral in `gradle/libs.versions.toml` |

- Das **einzige Plugin-JAR** liegt nach dem Build unter `kumite-paper/build/libs/Kumite-<version>.jar`.
- Testserver-Verzeichnisse: `run/` (1.21.4) und `run-latest/` (26.2), beide in `.gitignore`.
- Die MySQL/MariaDB-Migrationstests laufen über Testcontainers und brauchen Docker. Ohne Docker werden sie
  übersprungen (lokal), in der CI laufen sie immer.
- Windows: `gradlew.bat` statt `./gradlew`, wenn nicht in Git Bash.

## Projektstruktur

```
build-logic/        Convention-Plugin kumite.java-conventions (Toolchain, Encoding, JUnit)
gradle/             Wrapper und libs.versions.toml (einzige Quelle für Versionen)
kumite-api/         Öffentliche API für andere Plugins (nur Interfaces/Events)
kumite-core/        Reines Java, keine Bukkit-Imports, voll unit-getestet
kumite-paper/       Paper-Plugin: Lifecycle, Befehle, Listener, Storage (JDBC), Config, Messages
  src/main/resources/
    plugin.yml              Versionen/Libraries werden beim Build eingesetzt
    config.yml              Jede Option mit Kommentar
    messages/en.yml, de.yml Alle Texte (MiniMessage)
    db/migration/<dialect>/V<n>__<name>.sql   dialect = sqlite | mysql
.github/workflows/  CI (Build bei jedem Push)
```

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
- **Texte nur über `MessageService`** und `MessageKey`-Konstanten. Keine hartkodierten Strings an Spieler.
  Neuer Text = Key in `MessageKey` + Eintrag in `messages/en.yml` **und** `messages/de.yml` (Test prüft das).
- **Theme-Tags** in Nachrichten statt Hex-Farben: `<primary>`, `<accent>`, `<text>`, `<muted>`, `<success>`, `<error>`.
- **Configs:** Jede Option in der YAML kommentieren. Neue Keys einfach in die Default-Datei im JAR schreiben –
  `YamlMerger` ergänzt sie beim Nutzer. Umbenennungen brauchen eine Config-Migration (`config-version`).
  Nutzerdefinierte Sammlungen (z. B. Knockback-Profile) als *opaque* markieren, damit gelöschte Einträge nicht zurückkommen.
- **Datenbank:** Schemaänderungen nur als neue Migration (`V<n+1>__…sql`) **für beide Dialekte**; bestehende Migrationen
  nie ändern (Checksumme wird geprüft). Neue Migration in `Migrations.ALL` eintragen.
- **Libraries:** Große Libraries (JDBC-Treiber, HikariCP) über `libraries:` in der `plugin.yml`, nicht shaden.
  Alles, was doch geshadet wird, **muss relocated** werden (`gg.kumite.libs.*`) – `verifyPluginJar` bricht sonst den Build.
- **Nur Paper-API**, kein NMS, keine Reflection-Hacks. Kompiliert wird gegen die niedrigste unterstützte API (1.21.4).
  Neuere API nur mit Laufzeit-Prüfung und Fallback.

## Stolperfallen

- **Paper-Versionen:** Seit 2026 versioniert Minecraft als `26.x`. Paper 26.x braucht **Java 25** zur Laufzeit,
  1.21.x läuft mit Java 21. Das Plugin wird mit Java 21 als Ziel kompiliert und läuft auf beiden.
- `api-version` in der `plugin.yml` ist `1.21.4` → Server unter 1.21.4 lehnen das Plugin bewusst ab.
- Paper bringt eigene sqlite-jdbc/mysql-Treiber mit; der `libraries:`-Classloader fragt zuerst den Server
  (parent-first). Welche Treiberversion geladen wird, zeigt `/kumite debug storage` beim Start.
- `processResources` expandiert nur `plugin.yml` und `kumite-build.properties`. In anderen Ressourcen `${…}` ist
  also sicher (MiniMessage nutzt ohnehin `<…>`).
- Brigadier-`requires(...)` wird beim Senden des Befehlsbaums ausgewertet. Nach Rechte-Änderungen
  `player.updateCommands()` aufrufen.
- SQLite läuft mit genau einer Verbindung (Pool-Größe 1) und WAL. Kein paralleles Schreiben erwarten.
- MySQL führt DDL nicht transaktional aus: Eine fehlgeschlagene Migration kann halb angewendet sein.
  Migrationen deshalb klein halten (eine Änderung pro Datei, wo möglich).
- Unter Windows `core.autocrlf=true`: `.gitattributes` erzwingt LF im Repo, `gradlew.bat` bleibt CRLF.
