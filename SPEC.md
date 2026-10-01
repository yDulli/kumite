# Kumite – Spezifikation

> **Kumite – Practice, perfected.**
> Practice-PvP-Plugin für Paper. Ziel: das beste Practice-Plugin auf dem Markt, spürbar besser als StrikePractice.
> Qualität, Performance und Premium-Gefühl gehen vor Tempo.

Diese Datei ist die verbindliche Spezifikation. Abweichungen durch die echte API werden in `PROGRESS.md` notiert.
Arbeitsweise und Konventionen stehen in `CLAUDE.md`.

---

## 1. Produkt

Kumite ist ein Practice-Plugin für **dedizierte PvP-Server**. Es schlägt StrikePractice in fünf Punkten:

1. **Alles eingebaut**, wofür man dort Addons kauft: Kit-Raum, Rüstungs-Trims, Tablist, Menüs, Bestenlisten, Hologramme.
2. **Echtes Saison-Ranked** mit Glicko-2, Platzierungsspielen und Gürtel-Ligen.
3. **Web-Profile und Match-Seiten**, direkt vom Plugin ausgeliefert, inklusive Discord-Vorschau.
4. **Arenen ohne Engpass:** Instanzen aus Vorlagen, die sich automatisch zurücksetzen.
5. **Keine Pflicht-Abhängigkeiten:** kein Citizens, kein WorldEdit, kein Hologramm-Plugin.

### 1.1 Premium-Gefühl (konkret)

- Jede Aktion gibt **sofort Feedback**: Sound plus Titel oder Actionbar.
- **Kein Chat-Spam.** Zusammengehörige Infos kommen gebündelt in einer Nachricht.
- Farben und Tonalität sind einheitlich; alles ist über die Nachrichten-Dateien anpassbar.
- **Match-Scoreboard:** Gegner, beide Pings, eigene Treffer, aktuelle Combo, verbleibende Tränke (bei Pot-Kits), Timer. Das Leben des Gegners steht unter seinem Namen.
- **Menüs** sind aufgeräumt und zeigen live Spieler in Warteschlange und im Kampf, dazu eigenes Rating und eigenen Gürtel.

---

## 2. Marke

| Aspekt | Festlegung |
|---|---|
| Name | **Kumite** (jap. „Sparring“, freier Übungskampf im Karate) |
| Tagline | „Kumite – Practice, perfected.“ |
| Stimme | kurz, selbstbewusst, ein Hauch Dojo, nie albern |
| Sprachen | Englisch (Standard), Deutsch als zweite Sprachdatei |
| Namensraum | Package `gg.kumite` (Platzhalter), Admin-Befehl `/kumite`, Rechte `kumite.*` |

### 2.1 Dojo-Flair (alles konfigurierbar)

- Countdown: „3 · 2 · 1 · Hajime!“
- Match-Ende: „Yame!“
- Die Lobby heißt „Dojo“.

### 2.2 Gürtel und Dan-Grade

- Gürtel statt Bronze/Silber/Gold: **Weiß, Gelb, Orange, Grün, Blau, Braun, Schwarz**, mit konfigurierbaren Schwellen.
- Die **Top 10 pro Kit** tragen zusätzlich Dan-Grade: Platz 1 = 10. Dan, Platz 10 = 1. Dan.

### 2.3 Farben (MiniMessage-Standards und Web)

| Farbe | Hex | Einsatz |
|---|---|---|
| Rot | `#E5484D` | Primärfarbe |
| Gold | `#F5C542` | Highlights, Champions |
| Weiß | `#F2F2F2` | Text |
| Anthrazit | `#111214` | Hintergründe im Web |
| Grau | `#8B8B8B` | gedämpfter Text |

---

## 3. Technischer Rahmen

| Thema | Vorgabe |
|---|---|
| Build | Java 21 als Toolchain, Gradle mit Kotlin DSL, Multi-Modul, Shadow (**relocaten!**), run-paper |
| Versionen | Paper 1.21.x und neuer. Kompiliert gegen die niedrigste unterstützte API; getestet auf niedrigster und neuester Version. Laufzeit-Java der neuesten Paper-Version prüfen. |
| API | **Nur Paper-API:** kein NMS, keine Reflection-Hacks |
| Kampf | Immer der normale Kampf ab 1.9 mit Angriffs-Cooldown und Sweep-Angriffen – auch für Übungs-Bots. Der früher geplante Legacy-Kampf (Kit-Regel `legacy-combat`) wurde auf Wunsch des Auftraggebers entfernt (2026-09-26) |
| Threads | Main-Thread wird **nie** blockiert. DB- und Datei-I/O asynchron, Schreibvorgänge gebündelt |
| Folia | kommt später. Scheduling läuft nur über ein eigenes `Scheduler`-Interface (vorerst Bukkit-Implementierung) |
| Befehle | Papers native Brigadier-API |
| Texte | MiniMessage überall |
| Configs | YAML. Neue Keys werden bei Updates automatisch ergänzt, ohne Werte und Kommentare der Nutzer zu zerstören |
| Speicher | SQLite (Standard), MySQL/MariaDB über HikariCP, eigene versionierte Migrations. Große Libraries über `libraries:` in der `plugin.yml` |
| Annahme V1 | Kumite läuft auf einem dedizierten Practice-Server und kontrolliert Lobby-Inventar und Spielerzustand komplett |
| Lokal testen | `./gradlew runServer`. Für Tests mit zwei Clients darf der lokale Testserver im offline-mode laufen – nur lokal, nie für Releases |

---

## 4. Architektur

### 4.1 Module

| Modul | Inhalt |
|---|---|
| `kumite-api` | Öffentliche API: Interfaces und Events (`MatchStartEvent`, `MatchEndEvent`, `QueueJoinEvent`, `QueueLeaveEvent`, `RatingChangeEvent`) |
| `kumite-core` | Reines Java **ohne Bukkit**, voll unit-getestet: Kit-Modell, Match-Zustandsmaschine, Matchmaking, Glicko-2, Gürtel und Saisons, Stats-Aggregation, Repository-Interfaces |
| `kumite-paper` | Paper-Implementierung: Befehle und Listener, Arenen und Welten, Menüs, Scoreboard und Tablist, Hologramme, Storage (JDBC), Webserver |
| `kumite-web` | Frontend (Vite + React + TypeScript), erst ab M6 |

### 4.2 Zentrale Services

Verdrahtung per Konstruktor, **keine statischen Singletons**.

`KitService`, `ArenaService` (Instanz holen/freigeben), `QueueService`, `MatchService`, `RatingService`, `SeasonService`, `StatsService`, `PartyService`, `PlayerStateService`, `MessageService`, `MenuService`, `ScoreboardService`, `WebService`

### 4.3 Datenmodell

| Tabelle | Felder |
|---|---|
| `players` | uuid, name, first_seen, last_seen, settings |
| `kit_layouts` | player, kit, layout |
| `seasons` | id, name, starts_at, ends_at, active |
| `ratings` | player, kit, season, rating, rd, volatility, games, wins, losses, placements_left, peak |
| `player_kit_stats` | player, kit, wins, losses, kills, deaths, current_streak, best_streak |
| `matches` | id (ULID), kit, arena, ranked, season, started_at, ended_at, duration_ms, winner_team, end_reason |
| `match_players` | match, player, team, rating_before, rating_after, stats, final_inventory |
| `schema_migrations` | version, applied_at |

---

## 5. Befehle und Rechte (V1)

### 5.1 Spieler – Recht `kumite.use` (standardmäßig an)

| Befehl | Zweck |
|---|---|
| `/duel <spieler> [kit]` | Duell anfragen |
| `/duel accept\|deny <spieler>` | Anfrage annehmen/ablehnen |
| `/spectate <spieler>` | zuschauen |
| `/leave` | Warteschlange/Match/Zuschauen verlassen |
| `/party …` | Partys (ab M5) |
| `/kiteditor [kit]` | Kit-Layout bearbeiten |
| `/stats [spieler]` | Statistiken |
| `/leaderboard [kit]` | Bestenliste |
| `/settings` | Spieler-Einstellungen |

### 5.2 Admin – Recht `kumite.admin`

- `/kumite reload|version|debug|setlobby`
- `/kumite kit create|edit|save|delete|list|rule|icon|preview`
- `/kumite arena create|pos1|pos2|spawn|bounds|buildlimit|tag|save|list|delete|info|pool`
- `/kumite season start|end|info`

### 5.3 Weitere Rechte

`kumite.queue.ranked`, `kumite.bypass.pinglimit`

---

## 6. Config-Formate (Richtschnur)

```yaml
# kits/nodebuff.yml – den Inventarinhalt speichert das Plugin selbst
id: nodebuff
display-name: "<#E5484D>NoDebuff"
icon: SPLASH_POTION
ranked: true
arena-tags: [classic]
win-condition: death          # death | fall (Sumo)
rules:
  build: false
  hunger: true
  natural-regen: true
  fall-damage: true
  pearl-cooldown: 15s
  max-duration: 10m
  knockback: default          # Profil aus knockback.yml
```

```yaml
# knockback.yml – Multiplikatoren auf das Vanilla-Knockback
profiles:
  default: { horizontal: 1.0, vertical: 1.0, sprint-bonus: 1.0 }
  sumo:    { horizontal: 0.9, vertical: 0.85, sprint-bonus: 1.1 }
```

```yaml
# ranked.yml – Startrating 1500
placements: 5
belts:
  - { name: White,  color: "#F2F2F2", min-rating: 0 }
  - { name: Yellow, color: "#F5D547", min-rating: 1350 }
  - { name: Orange, color: "#F59E0B", min-rating: 1500 }
  - { name: Green,  color: "#22C55E", min-rating: 1650 }
  - { name: Blue,   color: "#3B82F6", min-rating: 1800 }
  - { name: Brown,  color: "#A16207", min-rating: 1950 }
  - { name: Black,  color: "#52525B", min-rating: 2100 }
dan-ranks-top: 10
```

---

## 7. Milestones und Abnahmekriterien

### M0 – Fundament

**Umfang:** Gradle-Multi-Modul mit Shadow, run-paper und CI-Build (GitHub Actions) · Plugin-Lifecycle · Config und Messages mit Auto-Update · Storage für SQLite und MySQL mit Migrations-Runner · `Scheduler`-Abstraktion · Logging und Debug-Modus · `SPEC.md`, `CLAUDE.md`, `PROGRESS.md`

**Fertig, wenn:**
- [ ] `./gradlew build` grün ist und genau ein Plugin-JAR entsteht.
- [ ] Der Server mit Kumite ohne Warnungen startet; `/kumite version` und `/kumite reload` funktionieren.
- [ ] Migrationen laufen beim ersten Start auf SQLite; beim zweiten Start wird nichts doppelt ausgeführt. MySQL ist per Config umschaltbar.
- [ ] Eine nach einem Update fehlende Config-Option wird automatisch ergänzt, ohne bestehende Werte zu ändern.
- [ ] Die CI führt den Build bei jedem Push aus.

### M1 – Kits und Arenen

**Kits**
- Kit-Modell und Verwaltung: Admins legen ein Kit aus dem eigenen Inventar an und setzen Regeln per Befehl oder Menü, inkl. Knockback-Profil und Legacy-Kampf.
- Kit-Editor für Spieler: eigene Layouts pro Kit speichern, auf Standard zurücksetzen, Vorschau.

**Arena-Vorlagen**
- Admins markieren zwei Ecken mit einem Auswahlwerkzeug und setzen Spawns, Grenzen, Bauhöhe und Tags.
- Speicherung in eigenem kompakten Format: Palette plus Blockdaten, komprimiert und versioniert.

**Instanzen**
- Alle Instanzen liegen in der Void-Welt `kumite_arenas`, in einem Raster aus Slots mit großem Abstand.
- Freie Slots werden wiederverwendet.
- Neue Slots entstehen durch Kopieren der Vorlage – verteilt über mehrere Ticks, mit Zeitbudget pro Tick, ohne Physik-Updates.
- Begründung Pool statt Welt pro Match: Welten laden kostet Sekunden und RAM, ein Slot-Raster ist sofort bereit.

**Reset**
- Ein Journal protokolliert jede Blockänderung im Match: Platzieren, Abbauen, Explosionen, Flüssigkeiten, Feuer, Blockbildung.
- Liegengebliebene Entities (Items, Pfeile, TNT) werden aufgeräumt.
- Bei zu vielen Änderungen wird der Slot komplett neu aufgebaut.

**Fertig, wenn:**
- [ ] Ein Admin im Spiel in unter zwei Minuten ein Kit und eine Arena anlegen kann.
- [ ] `/kumite arena pool` Slots und ihren Zustand zeigt.
- [ ] Zehn Instanzen nacheinander ohne spürbaren Lag entstehen; Zeitbudget pro Tick wird eingehalten und ist im Log messbar.
- [ ] Nach einem Test mit Bauen, Abbauen, Lava und TNT der Slot exakt wie vorher ist.
- [ ] Kit-Layouts einen Server-Neustart überleben.
- [ ] Unit-Tests den Round-Trip des Vorlagen-Formats und das Journal abdecken.

### M2 – Matches und Warteschlangen

**Umfang**
- Zustandsmaschine: VORBEREITUNG → COUNTDOWN → KAMPF → ENDE → AUFRÄUMEN
- Siegbedingungen: Tod oder (Sumo) Runterfallen, optional Best-of-N
- Unranked-1v1-Warteschlange pro Kit
- `/duel` mit Anfrage, Annehmen, Ablehnen und Rematch
- Regeln: Verlassen/Aufgeben = Niederlage · Ping-Limit konfigurierbar · maximale Matchdauer erreicht = Unentschieden
- Kampf-Tracking: Treffer und längste Combo · Schaden ausgeteilt/erhalten · kritische Treffer · geworfene und verfehlte Tränke · Perlen und Goldäpfel · Bogen-Trefferquote
- Match-Zusammenfassung im Chat mit klickbarem „Inventar ansehen“ für beide Spieler und Match-Link (URL-Vorlage aus Config)
- Zuschauer über `/spectate`: für Kämpfer unsichtbar, ohne Interaktion
- Jedes Match wird als `MatchRecord` gespeichert.

**Fertig, wenn:**
- [ ] Zwei Spieler über die Warteschlange in unter einer Sekunde im Kampf sind (warmer Pool).
- [ ] Alle Abbruchfälle sauber enden: Disconnect, `/leave`, Server-Stop, Zeitlimit. Niemand bleibt hängen, der Slot wird immer zurückgesetzt.
- [ ] Die Zusammenfassung korrekte Zahlen zeigt (manuell gegengeprüft) und der Record in der DB steht.
- [ ] Unit-Tests für Zustandsmaschine und Matchmaking grün sind.

### M3 – Ranked, Stats und Saisons

**Umfang**
- Ranked-1v1 pro Kit mit Glicko-2: Startrating 1500, Rating-Unsicherheit (RD) und Volatilität
- Suchfenster weitet sich mit der Wartezeit
- Platzierungsspiele, danach Gürtel und Dan-Grade
- Saisons mit Soft-Reset und konfigurierbaren Belohnungs-Befehlen
- Missbrauchsschutz: weniger Rating bei wiederholten Gegnern · Wiederbegegnungs-Sperre · Verlassen im Countdown = Niederlage
- Stats und Match-Historie
- Bestenlisten pro Kit und Saison als Menü
- PlaceholderAPI-Expansion als optionale Abhängigkeit

**Fertig, wenn:**
- [ ] Glicko-2 gegen das Rechenbeispiel aus Glickmans Glicko-2-Paper getestet ist.
- [ ] Nach jedem Ranked-Match Rating-Änderung, neuer Gürtel und Platzierungsfortschritt sichtbar sind.
- [ ] Ein Saisonwechsel per Befehl den Soft-Reset korrekt ausführt und alte Saisons abrufbar bleiben.
- [ ] Bestenlisten auch mit 10.000 Spielern in der DB schnell laden (Index und Cache).

### M4 – Lobby, Menüs, Scoreboard, Kosmetik

**Umfang**
- Hotbar je nach Zustand: Lobby, Warteschlange, Party, Zuschauer
- Alle Menüs konfigurierbar
- Scoreboard und Tablist je nach Zustand, flackerfrei
- Leben unter dem Namen
- Spieler-Einstellungen: Duell-Anfragen, Zuschauer erlauben, Scoreboard
- Lobby-Schutz: kein Schaden, Void-Teleport, optional Spieler ausblenden
- Kit-Raum: Bei freigegebenen Kits wählen Spieler Extra-Items aus einem Pool
- Rüstungs-Trims pro Kit als reine Kosmetik
- Bestenlisten-Hologramme über Text-Display-Entities

**Fertig, wenn:**
- [ ] Jemand, der Kumite nicht kennt, ohne Erklärung in unter 30 Sekunden ein Ranked-Match startet.
- [ ] Sich alles über Config und Nachrichten-Dateien umgestalten lässt.

### M5 – Partys und 2v2

**Umfang**
- `/party create|invite|accept|leave|kick|disband|info` und Party-Chat
- Party gegen Party
- 2v2-Warteschlange (unranked)
- Party-Split und Party-FFA

**Fertig, wenn:**
- [ ] Alle Modi mit vier Test-Clients durchgespielt sind.
- [ ] Disconnects mitten im Match sauber behandelt werden.

### M5b – Public-Test-Paket (auf Wunsch vorgezogen, 2026-09-26)

Für einen ersten öffentlichen Test gewünscht; Übungs-Bots standen vorher unter „Nicht in V1“.

**Umfang**
- Übungs-Bots: `/bot [kit] [schwierigkeit]`, Menü und Lobby-Item; Schwierigkeiten (Reichweite, Schläge/s, Treffsicherheit,
  Tempo, Seitwärtslaufen, Heilen, Jump-Reset, Schaden) in der Config; ab 1.21.9 als Mannequin (Spieler-Look), davor als
  Zombie; normaler Match-Ablauf, aber nie ranked und nie gespeichert
- Chat-Format mit Rang aus PlaceholderAPI (z. B. `%luckperms_prefix%`), eigene Join-/Quit-/Erst-Join-Nachrichten,
  Willkommens-Titel mit Tipps – alles in den Nachrichten-Dateien
- Lobby: keine Türen/Kisten/Rahmen/Rüstungsständer, kein Aufheben, keine Mobs, immer Tag, kein Regen, Doppelsprung –
  alles abschaltbar

**Fertig, wenn:**
- [ ] Ein Spieler ohne Gegner über Hotbar-Item oder `/bot` sofort gegen einen Bot kämpfen kann – auf 1.21.4 und 1.21.11.
- [ ] Chat, Join-Nachrichten und Lobby-Schutz ohne weitere Plugins funktionieren.

### M6 – Web-Profile und Match-Seiten

**Umfang**
- Eingebauter, schreibgeschützter Webserver (JDK HttpServer). Port, Bind-Adresse und öffentliche URL konfigurierbar, dazu Rate-Limit und Caching.
- JSON-API und Single-Page-App (Vite + React + TypeScript), deren Build im Plugin-JAR steckt
- Seiten: Spielerprofil (Gürtel, Ratings, Siegquote, letzte Matches) · Match-Seite (Zusammenfassung, Stats pro Spieler) · Bestenlisten
- Discord-Vorschau über serverseitig gerendertes OpenGraph-Bild
- Design in Markenfarben, dunkel und mobilfreundlich

**Fertig, wenn:**
- [ ] Der Match-Link aus dem Chat auf die echte Seite führt.
- [ ] Beim Posten in Discord eine schöne Vorschau erscheint.
- [ ] Die Seiten auf dem Handy gut aussehen.

### Erweiterungen nach M6 (auf Wunsch, 2026-09-27)

Aus der Feature-Liste nach M6 gewünscht: Punkte 1, 2, 6, 7, 8, 9, 10 und mehr Standard-Kits. Events und Clans standen
vorher unter „Nicht in V1“ und sind damit bewusst hereingenommen. Reihenfolge: erst Sichtbares mit wenig Risiko, dann
die Lastprobe, dann die großen Systeme.

### M7 – Mehr Kits, Live, Rating-Verlauf, Spielerkarte

**Umfang**
- Neue Standard-Kits: Boxing (Sieg nach N Treffern, kein Schaden), Soup (Suppe heilt sofort), Axe, Mace, Crystal,
  Spleef (mit eigener Schnee-Arena) und Vanilla. Neue Kit-Regeln `win-condition: hits`, `hits-to-win`, `soup`.
- Zuschauer-Menü: `/spectate` ohne Namen und ein Lobby-Item listen alle laufenden Matches, Klick = zuschauen.
- Webseite `/live`: laufende Matches und Warteschlangen, aktualisiert sich selbst.
- Rating-Verlauf als Diagramm im Profil, direkter Vergleich `/vs/<A>/<B>` mit eigener Vorschau.
- Spielerkarte `/card/<name>.png` zum Teilen, `/profile [spieler]` schickt Profil- und Karten-Link in den Chat.

**Fertig, wenn:**
- [ ] Alle neuen Kits auf 1.21.4 und 1.21.11 ein Match starten und ihre Sonderregel greift.
- [ ] Ein laufendes Match im Menü und auf `/live` erscheint und sich von dort zuschauen lässt.
- [ ] Profil-Diagramm, Vergleichsseite und Karte auf Handy und Desktop sauber aussehen.

### M8 – Lastprobe

- 100 parallele 1v1-Matches (Bots gegen Bots bzw. Test-Clients) auf einem lokalen Server, gemessen mit spark
  (MSPT, Anteil von Kumite), Ergebnis und Engpässe in `PROGRESS.md`.

**Fertig, wenn:** das Ziel aus §8 gemessen ist oder die Engpässe benannt und behoben sind.

### M9 – Clans

- Clan gründen, einladen, verlassen, auflösen; Rollen Leiter/Offizier/Mitglied; Clan-Tag im Chat und in der Tab-Liste.
- Clan-Rangliste im Spiel und im Web nach dem Clan-Rating (Elo aus Clan-Kriegen), daneben die Stärke aus den Ratings der
  Mitglieder (Durchschnitt der besten fünf); Clan-Seite im Web.
- Clan-Kriege: Clan gegen Clan in mehreren 1v1-Runden, Ergebnis zählt für die Clan-Rangliste.

**Fertig, wenn:** zwei Clans mit Test-Clients einen Clan-Krieg austragen und das Ergebnis im Spiel und im Web erscheint.

### M10 – Events und Turniere

- Admin-/Host-Events: Sumo-Event (alle gegen alle in Runden: zwei zufällige Spieler nacheinander, die anderen
  schauen zu – D145), KOTH (Punkte fürs Halten eines Bereichs) und
  Turniere im K.-o.-System mit Bracket; Ankündigung im Chat, Beitreten per Klick/Befehl, Zuschauen.
- Turnierseite im Web mit Bracket, live aktualisiert.

**Fertig, wenn:** ein Turnier mit mindestens acht Test-Clients bis zum Sieger durchläuft und die Webseite den Baum zeigt.

### M11 – Bessere Bots und Training

- Bots nutzen Perlen, Angel, Bogen und Blöcke, wo das Kit sie hat.
- Trainingsmodi: Combo-Training, Sumo-Kanten, Clutch-Training (Rückstoß an der Kante).

**Fertig, wenn:** jeder Trainingsmodus auf 1.21.4 und 1.21.11 startet und die Bots die neuen Gegenstände sichtbar nutzen.

---

## 8. Qualität, Performance, Sicherheit

- Kernlogik ohne Bukkit-Abhängigkeiten und getestet: Glicko-2, Matchmaking, Zustandsmaschine, Journal, Vorlagen-Format.
- **Performance-Ziele**
  - Warteschlange → Kampf in ≤ 1 s bei warmem Pool, ≤ 3 s wenn eine Kopie nötig ist.
  - Arena-Kopie mit ≤ 3 ms pro Tick (konfigurierbar).
  - 100 parallele 1v1-Matches auf einem 8-GB-Server ohne spürbaren Tick-Einbruch durch Kumite – gemessen mit spark, festgehalten in `PROGRESS.md`.
- Heiße Tick-Pfade: keine unnötigen Allokationen, keine DB-Zugriffe. Stats werden gebündelt geschrieben.
- **Sauberes Herunterfahren:** laufende Matches beenden · Spieler in die Lobby · Arenen zurücksetzen · Webserver und DB-Pool schließen.
- **Webserver:** nur lesend, alle Eingaben validiert, keine internen Daten (IPs, Config) in der API.
- **Anticheat-Kompatibilität:** Teleports und Velocity nur über die offizielle API.
- Jede Config-Option ist mit einem Kommentar in der YAML dokumentiert.

---

## 9. Nicht in V1

Kommt später – die Architektur darf diese Punkte **nicht verbauen**:

Bot-Turniere und Bots in Warteschlangen (Übungs-Bots kamen mit M5b, Events und Clans sind als M9/M10 eingeplant) · FFA-Arenen · Ranked 2v2 · Folia zur Laufzeit · Netzwerk-Modus mit Redis · Replays · 1.8-Server · eigener Shop / eigene Economy · Pflicht-Ressourcenpaket

---

## 10. Arbeitsweise (Kurzfassung)

1. Gedächtnis: `SPEC.md`, `CLAUDE.md`, `PROGRESS.md` aktuell halten.
2. Vor jedem Milestone kurzer Plan (≤ 15 Zeilen), dann umsetzen.
3. Nichts behaupten, was nicht läuft: nach jeder größeren Änderung `./gradlew build` inkl. Tests. Milestone erst fertig, wenn alle Abnahmekriterien erfüllt sind.
4. Checkpoint: nach jedem Milestone Bericht (Vorlage unten) und **auf OK warten**.
5. Versionen und APIs in offiziellen Docs prüfen; Abweichungen in `PROGRESS.md`.
6. Kleine Entscheidungen selbst treffen und dokumentieren; nur bei schwer umkehrbaren oder spec-widrigen Entscheidungen fragen.
7. Zweimal am selben Problem gescheitert → anhalten, zusammenfassen, Optionen vorschlagen.
8. Scope-Disziplin: nur den aktuellen Milestone bauen; Ideen in `PROGRESS.md`.
9. git: kleine Commits im Conventional-Commits-Stil. Commits, Code, Kommentare, Identifier auf Englisch.

### Bericht-Vorlage

```
## Milestone X – Bericht
Gebaut: …
So testest du es: 1) … 2) … 3) …
Entscheidungen (mit Grund): …
Offene Punkte und Risiken: …
Messwerte (falls relevant): …
Vorschlag für den nächsten Schritt: …
```
