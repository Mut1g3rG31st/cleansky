# CleanSky (Milestone 23: Dungeon-Werkzeuge & Terminals)

Kleine, selbst geschriebene Hypixel-SkyBlock-QoL-Mod für Fabric / Minecraft 26.2.
Reines Java, **kein Stealer- oder Schadcode: keine Netzwerkzugriffe außer den zwei freigegebenen (`/pv` und Croesus-Preise), kein Zugriff auf Account-/Session-Daten,
keine Dateizugriffe außer der eigenen Config**. Mixins werden genutzt, aber nur für Spielfunktionen.

## Paritäts-Checkliste gegenüber dem Original (Stand Milestone 24)

Original: 83 initialisierte Features, ~140.000 Zeilen. CleanSky: 76 umgesetzt, 5 Gruppen bewusst weggelassen, 0 zurückgestellt, 0 noch offen.

### Umgesetzt

| Original | In CleanSky |
|---|---|
| Fullbright | Fullbright |
| PingCommand / PingUtil | /cs ping |
| PetKeybinds | Pet-Tasten |
| AutoWardrobe | Wardrobe-Tasten |
| BZInstaSell | Bazaar Auto-Sell (+ Quick Trade, eigene Ergänzung) |
| LoadoutKeybinds | Loadout-Tasten (1-9) |
| AutomaticFusion | Auto Fusion |
| AutoRuneCombine | Auto Rune Combine |
| AutoBookCombine | Auto Book Combine |
| FactoryHelper | Chocolate Factory Auto-Upgrade |
| WitherShieldOverlay | Wither Shield Timer (feste Position) |
| AutoDojo | Dojo-Erkennung + HUD (ohne TPS-Zeile) |
| Mastery | Mastery Vollautomatik (Loslassen nach Flugzeit und Ping statt fest 330 ms, nicht serverbestätigt) |
| Discipline | Discipline Schwert-Assistent |
| AutomaticDiscipline | Discipline Vollautomatik (einfacher Navigator) |
| AutomaticForce | Force Vollautomatik (Schub-Planer des Originals, angepasst) |
| Control | Control Vollautomatik — neu (M17) |
| Clicker | Dojo-Clicker (Force/Discipline) — neu (M17) |
| AutoConversation | Auto Conversation — neu (M18) |
| RotateCommand | /cs rotate — neu (M18) |
| JerryOpenerCommand | /cs jerryopener — neu (M18) |
| CakePlayerHighlighter | Cake-Team-Markierung (ESP) — neu (M18) |
| AutoCakeEater | Auto Cake Eater — neu (M18) |
| AutoRaffleClaimer | Auto Claim Raffles — neu (M18) |
| SkyblockPack | Skyblock Pack Disabler (ohne eigenen Download-Cache) — neu (M18) |
| CustomMobEsp | Custom Mob ESP + Editor — neu (M18) |
| SlayerClicker | Slayer Clicker — neu (M19) |
| AutoSoulcry | Auto Soulcry — neu (M19) |
| SlayerHPDisplay | Slayer HP Display — neu (M19) |
| SlayerESP | Slayer ESP — neu (M19) |
| TerminatorClicker | Terminator Clicker — neu (M19) |
| JerryESP | Jerry ESP + Tracer — neu (M20) |
| DungeonESP | Dungeon ESP (Sterne-Mobs, Minibosse, Fledermäuse) — neu (M20) |
| WitherDoorHighlight | Wither Door Highlight — neu (M20, eigener Tür-Scan) |
| SecretWaypoints | Secret Waypoints — neu (M20) |
| BloodCampHelper | Blood Camp Helper — neu (M20) |
| Melody | Auto Melody (Harfe) + TPS-Anzeige — neu (M21) |
| DRSv2 | Dance Room Solver (Mirrorverse) — neu (M21) |
| RiftAutomationHud | Rift Automation HUD (Pause per Schleichen) — neu (M21) |
| ThreeWeirdos/Trivia/TeleportMaze/Boulder/CreeperBeams/IcePath/TicTacToe/Blaze/IceFill/WaterBoard-Solver | Puzzle-Solver — neu (M22) |
| FastJoin | /f1–/f7, /m1–/m7, /t1–/t5 — neu (M23) |
| DBDisplay | Dungeon-Breaker-Ladungen — neu (M23) |
| SimonSaysHelper | F7 Simon Says (+ Automatik, UAYOR) — neu (M23) |
| AutoGFS | Verbrauchsgüter aus den Sacks auffüllen (UAYOR) — neu (M23) |
| JynTerminalSolver | F7-Terminals (+ Automatik, UAYOR) — neu (M23) |
| AutoSell (Dungeon) | Dungeon-Müll im Trades-Menü verkaufen (UAYOR) — neu (M23) |
| TerminalSimulator | Offline-Übungsfenster `/cs terminalsim` — neu (M23) |
| AutomaticIceFill | Ice Fill selbst ablaufen (UAYOR) — neu (M23) |
| DungeonMapFeature | Dungeon-Karte — neu (M23) |
| AutoFishing | Auto Fishing, Kern-Zyklus 1:1 (UAYOR, vereinfacht) — neu (M24) |
| StridersurferFishingMacro | Stridersurfer-Macro (UAYOR, vereinfacht) — neu (M24) |
| AutoCarnivalGames | Carnival-Spiele automatisch annehmen — neu (M25) |
| AutoCarnival | Automatic Zombie Shootout (UAYOR) — neu (M25) |
| AutomaticCarnivalFishing | Automatic Carnival Fishing (UAYOR) — neu (M25) |
| AutomaticFruitDigging | Automatic Fruit Digging (UAYOR, ohne Pathfinder) — neu (M25) |
| CarnivalAutomationHud | Carnival-HUD mit Schleich-Pause — neu (M25) |
| AutoJax | Auto Jax (UAYOR) — neu (M25) |
| BeachBaller | Automatic Beach Baller (UAYOR) — neu (M25) |
| AutomaticSwiftness | Fully Automatic Swiftness (UAYOR, deutlich vereinfacht) — neu (M26) |
| SolverManager (Auto Experiments) | Chronomatron + Ultrasequencer — neu |
| AutoMinion | Minion-Coin-Claimer — neu |
| AutoHealing | Wands / Zombie-Schwerter / Gloomlock — neu |
| JerryAlert | Jerry-Alarm — neu |
| JerryBoxOpener | Jerry Box Opener (Taste J) — neu |
| MayorDisplay | Perkpocalypse-Mayor-Anzeige — neu |
| JooonReimaginedGUI / KeyBindingHelper | eigenes GUI + Tastenbelegung |

### Bewusst weggelassen

| Original | Grund |
|---|---|
| OverlayScreen, MinionType, PetMenu, BazaarHelper, LocationHelper | Stealer-Code |
| FirstInstallWelcome | nur Jyn-Werbung |
| Force (Datei) | im Original toter Code |
| JooonConfigManager, ConfigButtonHandler, RendererBackend, JooonRenderTypes | Infrastruktur, durch eigene ersetzt |
| AutoVisitor | Original hat keine Handelslogik; Nutzer verzichtet darauf (18.12.2026) |

### Zurückgestellt

Keine.

### Noch offen

Keine – die Paritäts-Checkliste ist abgeschlossen.

## Features
| Feature | Bedienung |
|---|---|
| **GUI** | **Rechte Umschalttaste** (änderbar) oder `/cs gui`: Kategorien links, Schalter/Werte rechts |
| Bazaar Quick Trade | `/cs bz buy|sell <menge> <item>` — ⚠ UAYOR |
| Bazaar Auto-Sell | `/cs bz sellall [sacks]` — ⚠ UAYOR |
| Auto Fusion | Button oben im Menü, erscheint automatisch in jedem Menü mit "Fusion" im Titel (Rune/Attribute Fusion etc.) — ⚠ UAYOR |
| Loadout-Tasten | Im Loadouts-Menü rüsten Tasten `1`-`9` das jeweilige Loadout aus · optional automatisches Schließen 3s danach |
| Auto Rune Combine | Button im "Runic Pedestal"-Menü — ⚠ UAYOR |
| Factory Auto-Upgrade | Button im Chocolate-Factory-Menü, kauft das güstigste Upgrade pro CPS — ⚠ UAYOR |
| Auto Book Combine | Button im Buch-Kombinier-Menü ("Anvil") — ⚠ UAYOR |
| Wither Shield Timer | 5s-Countdown oben am Bildschirm nach Benutzung |
| Dojo-Tracking | HUD oben links mit Zeit/Punkten/Time Bank während einer Dojo-Challenge |
| Mastery Vollautomatik | Zielt auf gelbe Wolle, spannt Bogen, lässt los, wiederholt — ⚠ UAYOR, echtes Kampf-Autoplay |
| Discipline Schwert-Assistent | Tauscht bei falschem Schwertmaterial automatisch, du greifst weiter selbst an |
| Discipline Vollautomatik | Läuft selbst zu Zombies, rüstet das passende Schwert, greift an — ⚠ UAYOR |
| Fullbright | `/cs fullbright` (Nachtsicht-Effekt, unsichtbar) |
| Ping | `/cs ping` (gemessen, siehe `util/Ping`; das Original nimmt die Tab-Liste) |
| Pet-Tasten | Im Pets-Menü Tasten `1`-`9` klicken Pet-Slots · `/cs pets` an/aus |
| Wardrobe-Tasten | Tasten unter *Optionen > Steuerung > CleanSky* belegen · sendet `/wardrobe`, klickt den Slot, schließt das Menü · `/cs wardrobe` an/aus · `/cs delay <ticks>` |

Config: `.minecraft/config/cleansky.json`

## Einrichten (empfohlen)
1. Kopiere dein funktionierendes 26.2-Fabric-Testprojekt.
2. Ersetze dessen `src/` durch den `src/`-Ordner hier (oder füge `dev/cleansky` und die Resources hinzu).
3. Passe in `fabric.mod.json` nichts an; in deinem `build.gradle` höchstens `archivesName`.
4. `./gradlew build` → JAR liegt in `build/libs/` (die ohne `-sources`).

`build.gradle` / `gradle.properties` in diesem Ordner sind nur eine Vorlage, falls du kein Testprojekt hast.

## UAYOR-Warnbadges
Jedes `Settings.Setting` hat ein `risky`-Flag. Ist es `true`, zeigt der Button ein rotes "!" oben links
und der Hover-Text unten im Panel beginnt mit "⚠ UAYOR — " (Use At Your Own Risk). Aktuell als riskant
markiert: Wardrobe-Tasten, Bazaar Quick Trade, Bazaar Auto-Sell. Neues riskantes Feature anmelden:
`new Settings.Toggle(name, beschreibung, true, get, set)` statt `false`.

## Auto Fusion
Reagiert auf jedes Menü, dessen Titel das Wort "Fusion" enthält (Regex `\bfusion\b`, groß/klein egal),
und blendet oben einen Button ein (`Screens.getWidgets(screen).add(...)`, Fabric-API). An geklickt,
sucht es bei jedem Tick nach einem Slot namens "Repeat Previous Fusion", sonst "Fusion", und klickt ihn,
mit Mindestabstand (`/cs gui` → Menus → Auto Fusion click delay, 50-500ms) und einer 1,5s-Sperre
gegen Doppelklicks auf dieselbe Aktion. Eine Kleinigkeit zum Original: Die Button-Position ist fest
(oben mittig im Fenster) statt per Reflection exakt über das Inventar berechnet, dafür kommt der Mod
ganz ohne Reflection aus.

## Loadout-Tasten
Reagiert auf Menütitel `(n/n) Loadouts` (Original-Regex, 1:1 übernommen) und prüft bei jedem Slot aus
den 12 festen Loadout-Slot-IDs (ebenfalls aus dem Original übernommen, reine Zahlen ohne Bezug zum
Stealer) per Item-Lore, ob dort wirklich "Left-click to equip!" steht, bevor geklickt wird. 300ms
Cooldown gegen Doppelklicks. Nur Tasten 1-9 (Slots 10-12 bräuchten zusätzliche Maustasten-Bindings,
die das Original auch unterstützt, hier aber noch fehlen).

## Auto Rune Combine
Reagiert exakt auf den Menütitel "Runic Pedestal" (>=90 Slots). Ablauf FIND → SECOND → COMBINE →
WAIT → COLLECT, feste Slots 13/19/31, Timings 200ms/500ms/max. 31 Polls — alles unverändert aus dem
Original übernommen, reine Hypixel-Menü-Layoutdaten ohne jeden Bezug zum Stealer-Teil. Bricht nach 10s
ohne erfolgreichen Klick von selbst ab. Kostet keine echte Währung, nur eigene doppelte Runen werden
verbraucht.

## Chocolate Factory Auto-Upgrade
Preis-Formeln, Regexe und die "günstigstes Upgrade pro zusätzlichem CPS"-Logik sind unverändert aus dem
Original übernommen. **Ein bewusster Unterschied:** Das Original hängt sich per Mixin in rohe
Netzwerkpakete (Slot-Updates) ein, um inkrementell auf dem Laufenden zu bleiben. CleanSky hängt sich
nicht in Slot-Pakete ein (die zwei Mixins lesen nur Sounds), deshalb liest `FactoryHelper` stattdessen
bei jedem Tick alle 54 Menü-Slots neu ein, in zwei Durchgängen: zuerst Geldbeutel + aktuelle
Produktion, dann die Kosten pro Rabbit/Coach Jack. Das ist sogar robuster gegen eine
Reihenfolge-Falle, die das inkrementelle Original kurzzeitig haben kann, kostet aber etwas mehr
Rechenleistung pro Tick (bei 54 Slots vernachlässigbar).

## Auto Book Combine
Menütitel, Output-Slot (22), Paarungsregel (zwei Bücher mit gleicher Verzauberung+Stufe, Stufe 5/10
übersprungen weil maximal, niedrigste Slot-Nummern zuerst) und die Klick-Sequenz samt des doppelten
Klicks auf den Output-Slot sind unverändert aus dem Original übernommen.

## Wither Shield Timer (erste Mixins im Projekt)
Zwei kleine Mixins (`dev.cleansky.mixin`) ersetzen, was im Original an Mixins hing, nur für diesen
einen Zweck: `ClientPacketListenerMixin` prüft bei jedem ankommenden Sound-Paket, ob es exakt der
Wither-Shield-Sound ist (gleicher Soundname, gleiche Lautstärke/Tonhöhe wie im Original geprüft),
`SoundManagerMixin` macht dieselbe Prüfung für lokal abgespielte Sounds als Rückfalloption. Beide lesen
ausschließlich diese drei Werte (Sound-ID, Lautstärke, Tonhöhe) und rufen dann nur `trigger()` auf,
das einen 5-Sekunden-Timer startet. Kein Dateizugriff, kein Netzwerk, kein Lesen von Account- oder
Sitzungsdaten, das bestätigt auch das automatische Sicherheits-Audit in diesem Projekt.
Vereinfachung gegenüber dem Original: Der Timer steht fest oben mittig, nicht per Maus verschiebbar.

## Eigener Wunsch: Slayer Spawn Overlay (nicht im Original)

- **Slayer Spawn Overlay** (`features/slayers/SlayerSpawnOverlay`, Kategorie „Slayer“, Position per X/Y):
  liest während einer Slayer-Quest die Sidebar („Slayer Quest“, Boss z. B. „Revenant Horror IV“,
  „(1,234/2,400) Combat XP“ bzw. „Kills“) und zeigt Boss, Fortschrittsbalken mit Prozent und
  „Spawns in ~1m 20s“. Die Zeit ist eine **Schätzung**: restliche XP geteilt durch deine XP-Rate der letzten
  2 Minuten (erscheint erst nach den ersten Kills). Steht „Slay the Boss!“ in der Sidebar, zeigt es
  „BOSS SPAWNED!“, wie lange der Boss schon steht und nach welcher Zeit er gespawnt ist; danach „Boss slain!“.
  Rein lesend und optisch. **Nicht im Original** – auf Wunsch des Nutzers ergänzt.
- **Miniboss ESP / Miniboss Tracer** (`features/slayers/SlayerMinibossESP`, Kategorie „Slayer“, beide
  standardmäßig an, Farbe #FF55FF): Box **immer durch Wände** und Tracer-Linie vom Fadenkreuz zu allen
  Slayer-Minibossen bis 64 Blöcke: Revenant Sycophant/Champion, Deformed Revenant, Atoned Champion/Revenant,
  Tarantula Vermin/Beast, Mutant Tarantula, Pack Enforcer, Sven Follower/Alpha, Voidling Devotee/Radical,
  Voidcrazed Maniac, Flare/Kindleheart/Burningsoul Demon. Erkennung wie bei der Slayer ESP (Namensschild →
  nächster Mob in 3 Blöcken). Die originalgetreue Slayer ESP bleibt unverändert daneben bestehen.
  **Nicht im Original** – auf Wunsch des Nutzers ergänzt.
- **Hide other mobs during boss** (`features/slayers/SlayerFocus`, Kategorie „Slayer“, standardmäßig aus):
  Sobald dein eigener Slayer-Boss gespawnt ist (gleicher Namensschild-Scan wie das Slayer HP Display,
  „<Name>'s SLAYER BOSS“ / „Spawned by: <Name>“, 32 Blöcke) oder du den Boss eines anderen schlägst
  (`AttackEntityCallback`), werden alle anderen Mobs nicht mehr gezeichnet, bis dieser Boss tot oder weg
  ist; der eigene Boss hat Vorrang. Sichtbar bleiben Spieler, der Boss samt Namensschildern, Slayer-Minibosse
  samt Namensschildern, unbenannte Armorstands (Boss-Teile wie Voidgloom-Köpfe/Beacons) und alles, was kein
  Lebewesen ist. Nur optisch; Hitboxen bleiben (dafür gibt es den folgenden Schalter).
- **`/cs show boss <Spieler>`** (für Carrier, `SlayerFocus`): zeigt nur noch den Boss dieses Spielers (Besitzer aus
  dem Namensschild „Spawned by: …“ / „…'s SLAYER BOSS“, 32 Blöcke); alle anderen Mobs werden wie oben
  ausgeblendet, auch wenn „Hide other mobs during boss“ aus ist. Hat Vorrang vor dem eigenen und einem
  geschlagenen Boss und wirkt auch für „Only boss hittable during boss“. Spielernamen werden aus der Tab-Liste
  vorgeschlagen. `/cs show off` (oder `/cs show boss` ohne Namen) beendet es; nicht gespeichert. Stirbt dieser
  Boss, zählt der Slayer Counter ihn als abgeschlossen (auch ohne eigenen Schlag, jeder Boss nur einmal).
  **Nicht im Original** – auf Wunsch des Nutzers ergänzt.
- **Only boss hittable during boss** (`SlayerFocus.passThrough`, Kategorie „Slayer“, standardmäßig aus):
  Solange ein Boss fokussiert ist (wie oben), geht dein Fadenkreuz durch alle anderen Mobs hindurch,
  Minibosse eingeschlossen; Spieler und Armorstands bleiben unverändert. Wird von „UI Features Only“ gesperrt
  (`NON_UI_TOGGLES`), weil es beeinflusst, was dein Klick trifft. Klickt selbst nichts und sendet nichts.
  **Neuer Mixin (jetzt elf):** `LocalPlayerPickMixin` – engt per `@ModifyArg` nur den Filter der eigenen
  Fadenkreuz-Abfrage ein (`LocalPlayer.pick` → `ProjectileUtil.getEntityHitResult` und
  `LocalPlayer.raycastHitResult` → `AttackRange.getClosesetHit`); liest und sendet nichts.
  **Nicht im Original** – auf Wunsch des Nutzers ergänzt.
- **Slayer Counter** (`features/slayers/SlayerCounter`, Kategorie „Slayer“, HUD per X/Y) für Carrys:
  `/cs slayer bosses <n>` (noch n Bosse), `/cs slayer xpgained <n>` (bis n Slayer-XP dazugekommen sind),
  `/cs slayer xpontop <ziel> <aktuell>` (von aktuellen auf Ziel-Gesamt-XP), `/cs slayer` (Stand),
  `/cs slayer reset`. Steht in der Config und überlebt Neustarts; bei Erreichen des Ziels Chat-Meldung, dann aus.
  **Gezählt werden nur abgeschlossene Bosse:** eigene Quest bei „SLAYER QUEST COMPLETE!“ im Chat, fremder Boss,
  wenn einer stirbt, den du geschlagen hast (Despawn/außer Reichweite zählt nicht). XP pro Boss = Basis-XP der
  Stufe (T1–T5 5/25/100/500/1500, Riftstalker 10/25/60/120/150), ohne Buffs wie Aatrox. Stufe der eigenen
  Quest aus der Sidebar; bei getragenen Bossen steht sie nicht im Namensschild, daher „Atoned Horror“ = T5,
  sonst die Einstellung „Carry tier (XP)“ (Standard T4). **Nicht im Original** – auf Wunsch des Nutzers ergänzt.
  **Neuer Mixin (jetzt zehn):** `EntityRendererMixin` – derselbe Hook wie im Original
  (`EntityRenderer.shouldRender`, HEAD) und gibt nur `false` zurück, um ein Mob nicht zu zeichnen; liest und
  sendet nichts. **Nicht im Original** – auf Wunsch des Nutzers ergänzt.

## Verschiebbare HUDs

- **HUD-Editor** (`gui/MovableHud`, `gui/HudEditorScreen`; `/cs huds` oder GUI → Settings → „Edit HUD positions“):
  zeigt alle CleanSky-HUDs als Rahmen mit Namen, auch wenn sie gerade nicht aktiv sind. Ziehen mit der linken
  Maustaste verschiebt, Rechtsklick setzt ein HUD zurück, „Reset all“ alle. HUDs ohne eigene Position werden
  beim Zeichnen um den gespeicherten Versatz verschoben (`hudOffsets` in der Config); HUDs mit X/Y-Einstellungen
  (Dungeon Map, Slayer Spawn Overlay, Slayer Counter) bekommen beim Ziehen diese Einstellungen geändert.
  Das Original hat einen eigenen Positionier-Bildschirm (`MovableOverlayScreen`); unserer ist **vereinfacht**:
  nur Verschieben, kein Skalieren, und die Rahmen zeigen eine ungefähre Größe statt einer Live-Vorschau.
  Damit sind die Hinweise „feste Position“ weiter unten überholt.

## Eigener Wunsch: Chat Filter (nicht im Original)

- **Chat Filter** (`features/ChatFilter`, Kategorie „Chat Filter“): blendet Hypixel-Spam im eigenen Chat aus,
  jede Gruppe einzeln schaltbar: Kill Combo, „not enough mana“, „ability is on cooldown“, Schadenszeilen anderer
  Fähigkeiten (Implosion hat ihre eigene Anzeige), „There are blocks in the way!“, Bankzinsen, der
  [WATCHDOG ANNOUNCEMENT]-Block, Friend/Guild joined/left, die Stash-Erinnerung („You have X materials/items stashed away!“
  samt „(This totals …)“ und „>>> CLICK HERE to pick them up! <<<“), dazu eigene Wörter (kommagetrennt). Standardmäßig an:
  Kill Combo, Mana, Cooldown, Blocks in the way, Watchdog. Nur Server-/Systemnachrichten (`ALLOW_GAME`), nie
  Nachrichten von Spielern. **Nicht im Original** – auf Wunsch des Nutzers ergänzt.

## Eigener Wunsch: Spieler-Optik (nicht im Original)

- **Hide Tia / healer fairy** (`features/TiaHider`, General, aus; nicht im Original): die Fee, die dem Healer im Dungeon
  folgt (erkannt am Skin des Kopfes), und Tia the Fairy im Hub (Name, Skin oder Platz) werden nicht gezeichnet, man klickt
  durch sie hindurch. `/cs nearby` listet NPC-Teile im Umkreis, falls etwas übrig bleibt. Nur auf deinem Bildschirm
  (`EntityRendererMixin`, `LocalPlayerPickMixin`).
- **Hide other players** (`features/PlayerHider`, Kategorie „Players“, standardmäßig aus): andere echte Spieler
  werden nicht gezeichnet (über `EntityRendererMixin`); Hypixel-NPCs bleiben (erkannt an UUID-Version 2 statt
  4). Immer sichtbar: Namen aus „Always show“, der Spieler von `/cs show boss` und Carry-Kunden. Optional nur
  Spieler näher als N Blöcke. Nur optisch, Hitboxen bleiben.
- **Custom size for other players** (`features/PlayerModelScale`, Kategorie „Player Model“): `/cs model <Spieler>
  <Höhe> <Breite> <Länge>` (Prozent), `/cs model <Spieler> reset`, `/cs model list`. Nur bei dir sichtbar.
- **Block Highlight erweitert:** `/cs highlight color <#RRGGBB>` und `/cs highlight label <Text>` für die
  angeschaute Markierung (legt sie bei Bedarf an), Bereiche per `/cs highlight pos1` + `pos2` (angeschaute Ecken)
  oder `/cs highlight area <x1 y1 z1 x2 y2 z2>`. Beschriftungen schweben über dem Block (`WorldText`); ein
  Highlight auf einem Block innerhalb eines Bereichs entfernt den ganzen Bereich. Alte Einträge bleiben gültig.

## Eigener Wunsch: Slayer-Sitzung, Carrys und Alarme (nicht im Original)

- **Carry-Kundenliste** (`features/slayers/SlayerCarries`): `/cs carry add <Spieler> <Bosse>`, `remove <Spieler>`,
  `list`, `clear`; HUD „Carries“. Stirbt ein Boss, dessen Namensschild einen Kunden als Besitzer nennt, hat der
  Kunde einen weniger (auch ohne eigenen Schlag); bei 0 Banner „Carry done!“. In der Config gespeichert.
- **Slayer Session** (`features/slayers/SlayerStats`, HUD „Slayer Session“, `/cs slayer session [reset]`):
  Bosse und XP (pro Stunde), Kill-Zeit zuletzt/Durchschnitt/Bestzeit, Minibosse in der Nähe. Gezählt wird wie
  beim Slayer Counter (nur abgeschlossene Bosse). Kill-Zeit des eigenen Bosses von „Slay the Boss!“ bis „SLAYER
  QUEST COMPLETE!“, bei getragenen Bossen vom ersten Sehen bis zum Tod. Nur im Speicher.
- **Boss Alert / Miniboss Alert** (`features/slayers/SlayerAlerts`, Banner `util/AlertBanner`, im HUD-Editor
  „Alerts“): großes Banner + Ping, wenn dein Boss spawnt, der Boss eines Carry-Kunden bzw. des `/cs show
  boss`-Spielers in der Nähe auftaucht, oder (eigener Schalter) ein Slayer-Miniboss in der Nähe spawnt.
  Eigenes Banner statt Vanilla-Titel. **Nicht im Original** – auf Wunsch des Nutzers ergänzt.

## Eigener Wunsch: Bazaar-Kauf, Rescue-Hilfe, Item-Vorschau (nicht im Original)

- **Bazaar quick trade** (UAYOR, `features/BazaarQuickTrade`): trägt jetzt die Menge aus deinem Befehl selbst ins
  Schild ein (Zeichen für Zeichen wie getippt, dann Done) und bestätigt. Ein Item mit **exakt** dem gesuchten Namen
  hat Vorrang; passen mehrere nur teilweise (z. B. „Red Sand“ / „Enchanted Red Sand“), wird nichts geklickt und die
  Kandidaten erscheinen **klickbar im Chat**. Neue Formen: `/cs bz buy|sell <Item> <Menge>` und `/cs bz <Suche>`
  (Liste mit **[Buy]**/**[Sell]**, die den Befehl in die Chatzeile schreiben – nur noch Menge tippen). Item-Namen per Tab.
- **Rescue Missions:** Ist eine Rescue-Quest offen (oder „Always show rescue starts“ an), sind die Startpunkte aller
  Wege beider Fraktionen markiert („Rescue A (Mage)“); am Start wird der Weg automatisch gewählt, gezeichnet ab deiner
  Position mit nächstem Punkt („→ 5/41“) und der Geisel am Ende. `/cs rescue …` geht weiterhin von Hand.
  **Richtigen Weg erkennen** (wie SkyHanni): Fraktion aus der Tab-Liste („Mage/Barbarian Reputation:“), Tier aus dem
  „Rescue“-Menü (Slot 22, „Ⓐ Rescue Mission“). Sagt der Undercover Agent „Here's what you need to do.“, startet der
  passende Weg von selbst; bei „captured“, „took too long“, „left the area“ oder „too dangerous“ verschwindet er.
  Sind beide bekannt, wird nur noch dieser eine Start markiert. Barbarian S hat zwei Varianten (Einstellung
  „Barbarian S path“), für Mage S gibt es keine Daten.
- **Item-Liste und PV:** beim Hovern der **echte Item-Tooltip** des Spiels (Rahmen und Stil wie im Inventar) mit
  vollständigem Namen und Lore inkl. Grundwerten und Fähigkeiten (`util/ItemTooltips`). In der Item-Liste neben
  dem Inventar dazu eine **große Vorschau** des Items links vom Tooltip. Der Tooltip wird dort direkt gezeichnet
  (`ItemTooltips.drawNow`), weil Fabrics `afterExtract` erst nach den gemerkten Tooltips des Spiels läuft.

## Eigener Wunsch: Profile Viewer, NPCs, Crimson Isle, Kuudra (nicht im Original)

- **Profile Viewer** (`/pv [Name]` oder `/cs pv`, `features/pv/`), pro Profil umschaltbar, mit Tabs:
  **Overview** (SkyBlock-Level, Purse, Bank, Fairy Souls, Magical Power, Skills mit Durchschnitt, Catacombs + Klassen,
  Slayer), **Inventory** (Inventar, Rüstung + Equipment, Ender Chest, alle Backpacks, Wardrobe, Accessory Bag,
  Personal Vault, Quiver, Potion-/Fishing-Bag, Sacks – mit echtem Tooltip beim Hovern; nur wenn die Inventory-API des
  Spielers an ist), **Pets** (alle Pets mit Level, XP bis zum nächsten Level, Held Item, aktives grün),
  **Dungeons** (Klassen, Secrets, F0–F7 und M1–M7 mit Runs, Best Score, schnellstem S+/S), **Mining & Slayer** (HotM,
  Powder, Slayer-Level/XP/Kills pro Tier). Hypixels Item-Daten (Base64 + gzip-NBT) werden nur gelesen
  (`features/pv/ItemData`, das Audit erlaubt den Base64-*Decoder* nur dort). Pet-XP-Tabellen aus dem NEU-Repo. Braucht deinen eigenen
  **Hypixel API key** (`/cs gui` → Settings; von developer.hypixel.net). Ohne Networth (bräuchte Live-Preise).
  **Netzwerk-Ausnahme** (vom Nutzer genehmigt; die zweite sind die Croesus-Preise, siehe „Croesus: live prices“): `net/HypixelApi.java` fragt nur
  `api.hypixel.net` (mit deinem Key) und `api.mojang.com` (Name → UUID) ab, nur bei `/pv`; nie Session, Token oder
  Account-Dateien. Das Audit (`tools/audit.sh`) erlaubt Netzwerkcode nur in dieser Datei und prüft die Hosts.
- **NPCs** (`features/NpcWaypoints`, Daten: NEU-Repo, MIT): 538 NPCs mit Insel und Position. In der Item-Liste
  (Suche z. B. „npc“, „Elle“); Klick oder `/cs npc <Name>` setzt einen Wegpunkt (Box, Tracer, Name, Entfernung;
  verschwindet in 4 Blöcken Nähe; `/cs npc clear`). „NPC labels“ (General) schreibt Namen über NPCs der Insel.
- **Item-Tooltips** jetzt mit der vollständigen Lore aus dem NEU-Repo (5.356 Items, Fähigkeiten inklusive).
- **Crimson Isle** (`features/crimson/CrimsonQuests`, Daten: SkyHanni-Repo, MIT): HUD mit den heutigen
  Faction Quests (Dailies) aus der Tab-Liste, erledigte grün, mit Quest-Art; Wegpunkte zu offenen Quests mit Ort
  (Minibosse, Dojo, Kuudra-Keys, manche Angelplätze); **Rescue Missions:** `/cs rescue <barb|mage> <S1|S2|A|B|C|D>`
  zeichnet den Weg zur Geisel, `/cs rescue off` blendet ihn aus.
- **Kuudra helper** (`features/kuudra/KuudraHelper`): Kuudra-HP (große Magmawürfel), Supply-Kisten (Riesen mit
  Truhe) mit Box + Tracer zur nächsten, leere Supply-Piles beschriftet. Die Phasen-Zeiten sind seit Milestone 27 in
  **Run splits** (Odins Chat-Zeilen, mit Bestzeiten).
  Entity-Typen und Chat-Zeilen sind Community-Wissen, auf Hypixel noch ungetestet.
- Lizenzhinweise der gebündelten Daten: `assets/cleansky/THIRD_PARTY_DATA.md`.

## Eigener Wunsch: Pet-HUD, Quiz, Wardrobe, Party-Befehle (teils Korrekturen)

- **Tab-Liste in Anzeige-Reihenfolge** (`util/TabList`): sortiert wie Vanilla (Tab-Reihenfolge, Zuschauer zuletzt,
  Team, Name). Vorher kam die Liste unsortiert, deshalb las das Pet-HUD z. B. „Guests (0)“.
- **Pet HUD:** drei Zeilen – „Pet“, „[Lvl N] Name“, XP bis zum nächsten Level (aus den zwei Zeilen unter „Pet:“).
  Inseln ohne Pet-Widget zeigen das zuletzt bekannte Pet (auch nach Neustart); Chat-Meldungen (Summon, Autopet,
  Despawn, Level-Up) aktualisieren es dort.
- **Quiz-Solver (Korrektur):** Antwortdatei wie im Original (Skytils' Liste ist AGPL und wurde daher nicht
  übernommen); die längste passende Frage gewinnt statt der ersten; bei mehreren
  Treffern die bestplatzierte Antwort statt der letzten Zeile; Oruos Chat startet den Solver auch ohne erkannten
  Raum (dann nur Chat-Antwort); unbekannte Fragen werden im Chat gemeldet.
- **Wardrobe** (*nicht im Original*): Ist das gewählte Set schon angezogen („Equipped“), klickt die Taste nicht
  (das würde ausziehen) und meldet das; ein Wechsel wird gemeldet. Auch ein Klick per Hand auf das angezogene Set
  wird ignoriert (Schleichen = trotzdem ausziehen).
- **Item-Liste:** immer am rechten Bildschirmrand; Hover zeigt einen Tooltip wie beim echten Item (Name, Werte,
  Edelstein-Slots, Beschreibung, Anforderungen, Seltenheitszeile). Fähigkeiten-Texte stehen nicht in Hypixels
  öffentlicher Liste und fehlen.
- **Party commands** (*nicht im Original*, „General“): `/pw`, `/pd`, `/pko`, `/pl`, `/pk|/pt|/pp|/pa|/pi <Name>`
  → die passenden `/party …`-Befehle, nur wenn du sie tippst.

## Eigener Wunsch: Item-Liste neben dem Inventar (nicht im Original)

- **Item list** („Inventory“, `features/inventory/ItemList`): alle SkyBlock-Items in einem Raster rechts neben jedem
  Inventar/jeder Truhe, darunter eine Suchleiste (wie die Item-Liste von NEU). Gesucht wird in Name, Item-ID, Kategorie
  und Seltenheit (alle Wörter müssen passen); Treffer im offenen Inventar werden zusätzlich hervorgehoben. Mausrad oder
  Pfeile blättern, Hover zeigt Name/Seltenheit/Kategorie/ID, Linksklick schickt `/viewrecipe <ID>` (wie selbst getippt).
  Nicht neben Terminals.
- **Daten:** `assets/cleansky/skyblock-items.json` (5.962 Items), einmalig beim Bauen aus Hypixels öffentlicher
  Item-Liste (Stand 20.12.2026) erzeugt; alte 1.8-Materialien auf 26.2-Items übersetzt, Kopf-Skins übernommen.
  **Zur Laufzeit wird nichts geladen** – neue Hypixel-Items fehlen, bis die Datei neu erzeugt wird. Neu erzeugen mit
  `tools/convert-skyblock-items.py` (Anleitung im Kopf der Datei).
- **Fast Join:** Ist der Schalter aus oder „UI Features Only“ an, meldet `/f7` usw. das jetzt im Chat, statt still
  nichts zu tun (das Original bleibt still).

## Eigener Wunsch: Nur eigene Minibosse, alle Räume, kräftigere Darstellung (nicht im Original)

- **Only my minibosses** („Slayer“, standardmäßig an) + **Miniboss spawn range** (12 Blöcke): Minibosse spawnen dort,
  wo der getötete Mob war. Ein Miniboss zählt als deiner, wenn er beim ersten Sehen so nah bei dir ist; nur diese
  bekommen ESP, Tracer und Alarm. Das ist eine Schätzung, keine echte Besitzer-Erkennung.
- **Alle versteckten Räume:** Kartenfelder, deren Chunk beim ersten Scan noch leer war, wurden bisher dauerhaft verworfen.
  Jetzt werden sie alle 4 Ticks erneut versucht, bis der Raum erkannt ist (nur innerhalb der Floor-Größe).
- **Render opacity** („General“, 50–400 %, Standard 200 %): Faktor für alle ESP-Boxen, Umrisse und Linien; Umrisse
  werden dabei etwas dicker. **Hidden room brightness** („Dungeon Map“, Standard 85 %, vorher fest 70 %).

## Eigener Wunsch: Terminals, Devices, Slot Binds, Köpfe, Größen (teils nicht im Original)

- **Custom terminal GUI + Terminal size** („Terminals“): wie im Original (`JynTerminalGui`, „Terminal Size“ 1–3)
  ersetzt eine eigene Rasteransicht das Terminal-Fenster, 100–300 % (`terminals/TerminalGui`). Vereinfacht:
  eigenes Aussehen, keine Klickvorhersage. Klicks schicken denselben Klick wie das normale Fenster (Mittelklick,
  Rubix links/rechts).
- **Block wrong clicks** (*nicht im Original*): Klicks auf Terminal-Slots außerhalb der Lösung werden ignoriert
  (Click in Order: nur die nächste Zahl; Melody: nur der aktuelle Knopf). **Schleichen hält = trotzdem klicken.**
- **Terminal locations** (*nicht im Original*): F7 P3 – Box und Beschriftung mit Entfernung auf „Inactive Terminal“,
  inaktiven Devices und „Not Activated“-Hebeln, durch Wände. Gefunden über die Rüstungsständer-Namen, keine festen Koordinaten.
- **Device-Solver** (*nicht im Original*, `features/dungeons/F7Devices`):
  - **Arrow Align:** erkennt an den Rahmen mit Pfeil, welches der neun bekannten Layouts aktiv ist, und nimmt dessen
    Ziel-Drehungen aus Odins Lösungstabelle (BSD-3-Clause, Hinweis in `THIRD_PARTY_DATA.md`). Jeder Rahmen zeigt die
    noch nötigen Rechtsklicks, eigene Klicks werden vorausgezählt. „Block wrong clicks“ ignoriert Klicks auf fertige
    Rahmen (Schleichen = trotzdem). (Vorher: Wollblöcke hinter den Rahmen gesucht – die Wolle steckt aber selbst in
    Rahmen, deshalb kam nie eine Hilfe.)
  - **Lights / Hebel-Device (S2):** von den sechs Hebeln (x 58/60/62, y 133–136, z 142) wird jeder noch nicht
    umgelegte rot umrandet (Positionen wie in Skyblockers LightsOn, kein Code übernommen).
  - **Sharp Shooter:** der zu treffende Smaragdblock wird grün umrandet.
  - Device-Solver brauchen nur „in einem Dungeon“ (F7/M7 oder Floor unbekannt), nicht mehr die Boss-Erkennung.
  - Simon Says hat schon einen eigenen Solver.
- **Slot binds** (*nicht im Original*, `features/inventory/SlotBinds`): im Inventar Taste „Slot bind“ über einem
  Inventar-Slot, dann über einem Hotbar-Slot; Shift-Klick auf einen der beiden tauscht sie (ein Klick = ein Tausch,
  wie Hover + Zahlentaste). Wird bei „UI Features Only“ gesperrt.
- **Spielerköpfe auf der Karte** (*nicht im Original*): geladene Spieler als Skin-Gesicht, gedreht nach Blickrichtung;
  du mit grünem Rahmen. Nicht geladene Spieler bleiben weiße Punkte.
- **HUD-Größe** (*nicht im Original*): im HUD-Editor (`/cs huds`) per Mausrad über einem HUD 30–300 %, auch für die Karte
  (zusätzlich zu „Map Scale“). Rechtsklick setzt Position und Größe zurück.

## Eigener Wunsch: Inventar, Dungeon-Extras, Karte, HUDs, Aliase (nicht im Original)

Alles in diesem Abschnitt ist **nicht im Original** und auf Wunsch des Nutzers ergänzt.

- **Inventar** (Kategorie „Inventory“, `features/inventory/`):
  - **Rarity background:** farbiges Feld hinter Items nach SkyBlock-Seltenheit (aus der letzten Lore-Zeile).
  - **Item numbers:** Verzauberungsstufe auf Büchern, Pet-Level, Minion-Tier, „Tier N“ in der Slot-Ecke.
  - **Item search:** Suchfeld oben über jedem Inventar/jeder Truhe; Name und Lore werden durchsucht, andere
    Slots abgedunkelt, Treffer grün umrandet. Solange das Feld aktiv ist, gehen Tasten nur ins Feld.
  - **Slot lock:** `/cs lock <1-9>` oder Taste „Lock slot“ (gehaltener Slot). Gesperrte Hotbar-Slots
    lassen sich nicht mit Q droppen und in Menüs nicht verschieben (roter Rahmen). **Im Inventar** sperrt die Taste
    den Slot unter der Maus – jeder Slot des eigenen Inventars, auch Rüstung (z. B. Kopf), Offhand und Hauptinventar.
  - **Neue Mixins (jetzt sechzehn):** `AbstractContainerScreenMixin` – zeichnet vor/nach jedem Slot und bricht
    nur eigene Klicks auf gesperrte Slots ab; `LocalPlayerDropMixin` – bricht Q-Drop für gesperrte Slots ab.
    Beide lesen nur Items, senden nichts.
- **Dungeons:**
  - **Score HUD** (`DungeonScore`): geschätzter Score (S/S+) nach der öffentlichen Hypixel-Formel aus Tab-Liste
    und Sidebar, Secrets gefunden/noch nötig, Crypts, Tode, fehlgeschlagene Puzzles, Mimic. Zeitabzug (und Paul, siehe „Paul bonus“)
    sind dem Client unbekannt (Speed als 100 angenommen) – eine Schätzung.
  - **Spirit Leap overlay** (`LeapOverlay`): Köpfe im Leap-Menü in Klassenfarbe mit Buchstabe, Tote grau.
  - **Blood room timer** (`BloodTimer`): von der ersten Watcher-Zeile bis „You have proven yourself“.
- **Dungeon-Karte:**
  - **Room names:** Raumname und Secrets „gefunden/gesamt“ (gefunden aus der Actionbar, solange man im Raum steht)
    auf jedem Raum. Text **weiß, solange nicht gecleart, grün sobald gecleart**, rot bei Fehlschlag, grau bei
    versteckten Räumen.
  - **Show all hidden rooms:** alle in der Welt gescannten Räume, auch unerkundete (abgedunkelt).
  - **Secrets needed under map:** unter der Karte, wie viele Secrets noch fehlen.
- **General:** **Pet HUD** (aktives Pet aus Tab-Liste bzw. Chat) und **Ping / TPS HUD** (TPS aus den
  Tick-Pings von Hypixel, `util/ServerTicks.tps()`). Beide verschiebbar über `/cs huds`.
- **Kommando-Aliase** (`features/CommandAliases`): `/cs alias add is warp island` → `/is` schickt `/warp island`.
  Schreibt nur das erste Wort eines selbst eingegebenen Befehls um (Fabric `MODIFY_COMMAND`), sendet nichts von selbst.

## Eigener Wunsch: Suche und Effekte ausblenden (nicht im Original)

- **Suchleiste im GUI** (`gui/CleanSkyScreen`, oben rechts, wie die Config-Suche von SkyHanni): beim Tippen
  zeigt die rechte Seite alle Einstellungen aus allen Kategorien, deren Name, Beschreibung oder Kategorie den
  Text enthält; die Kategorie steht in der Beschreibungszeile. Ein Klick auf eine Kategorie beendet die Suche.
- **Hide effects in inventory** („General“, standardmäßig an): die Trank-Effektliste neben dem Inventar wird
  nicht gezeichnet. **Neuer Mixin (jetzt vierzehn):** `EffectsInInventoryMixin` – bricht nur
  `EffectsInInventory.extractRenderState` ab; rein optisch.
- **Hide effect icons on HUD** („General“, standardmäßig aus): die Effekt-Symbole oben rechts, über Fabrics
  `HudElementRegistry.replaceElement(VanillaHudElements.MOB_EFFECTS)` (kein Mixin). Die Effekte wirken weiter.
  **Nicht im Original** – auf Wunsch des Nutzers ergänzt.

## Eigener Wunsch: Partikel, Kamera und Dungeon-Extras (nicht im Original)

- **Particle Filter** (`features/ParticleFilter`, Kategorie „Particles“): alle Partikel aus oder einzelne Gruppen
  (Explosionen, Crits/Sweeps, Damage/Herzen, Rauch/Wolken, Portal/Enchant, Feuerwerk, Wasser/Blasen,
  Blockbruch) plus eigene Partikel-IDs. **Neuer Mixin (jetzt dreizehn):** `ParticleEngineMixin` – gibt bei
  `ParticleEngine.createParticle` `null` zurück (wie Vanilla für Partikel ohne Provider) bzw. bricht
  `ParticleEngine.add` ab (Blockbruch); rein optisch, liest und sendet nichts.
- **Disable second person** (`features/CameraTweaks`, „General“): F5 überspringt die Frontansicht.
- **Secret Waypoints: clearer / labels** (in `SecretWaypoints`, „Dungeons“, beide standardmäßig an):
  durchscheinende Füllung, dickerer Rand und kurzer Strahl; Beschriftung „Chest“ / „Item“ / „Bat“ / „Essence“
  (bzw. „Etherwarp“) über jedem Secret. Aus = Original-Optik.
- **Mimic helper** (`features/dungeons/MimicHelper`): Trapped Chests im Umkreis von 20 Blöcken bekommen eine rote
  Box und „Mimic“; stirbt ein Baby-Zombie ohne Rüstung (der Mimic), Banner + eigene Chatzeile „Mimic killed!“
  (es wird nichts gesendet) und die Beschriftung wird grün „Mimic killed“.
- **Terracotta spawn timer (F6/M6)** (`features/dungeons/TerracottaTimer`): erscheint im Sadan-Boss ein
  Blumentopf, läuft darüber ein Countdown (F6 15 s, M6 12 s – übliche Werte, nicht von Hypixel gelesen).
- **Livid solver (F5/M5)** (`features/dungeons/LividSolver`): liest die Farbe des Wollblocks bei 5 108 42
  (übliche Position) und markiert den passenden Livid (Box + Tracer) samt Namen unter dem Fadenkreuz.
- **Fire Freeze timer (F3/M3)** (`features/dungeons/FireFreezeTimer`): nach „[BOSS] The Professor: Oh? You found
  my Guardians' one weakness?“ 5 s Countdown, dann „FIRE FREEZE NOW!“ mit Banner. Gezählt in **Server-Ticks**
  (100) aus den Ping-Paketen (`util/ServerTicks`, über den vorhandenen `WaterBoardClockMixin`), damit Lag den
  Timer nicht verfälscht; ohne Pings Uhrzeit. **Alles nicht im Original** – auf Wunsch des Nutzers ergänzt.

## Eigener Wunsch: Implosion damage display (nicht im Original)

- **Implosion damage display** (`features/ImplosionDisplay`, Kategorie „General“, standardmäßig an): blendet
  Hypixels Chatzeile „Your Implosion hit 3 enemies for 1,234,567.8 damage.“ aus (Fabric-Event `ALLOW_GAME`,
  nur im eigenen Chat) und zeigt stattdessen unter dem Fadenkreuz „Implosion 1.23M (3)“, 2 s sichtbar, dann
  ausgeblendet. Mehrere Casts innerhalb dieser Zeit werden darunter aufaddiert („x4 4.92M“). Ist der Schalter
  aus, bleibt die Chatzeile. **Nicht im Original** – auf Wunsch des Nutzers ergänzt.

## Eigener Wunsch: Player Model (nicht im Original)

- **Custom player model size** (`features/PlayerModelScale`, Kategorie „Player Model“, standardmäßig aus):
  Höhe, Breite (Schulter zu Schulter) und Länge (vorne nach hinten) des **eigenen** Spielermodells in Prozent
  (10–300 %, Schritt 5), dazu ein Button „Reset size“. Nur auf deinem Bildschirm (F5, Inventar-Vorschau);
  Hitbox, Kamerahöhe, die Hand in First Person und was andere sehen bleiben unverändert.
  **Neuer Mixin (jetzt zwölf):** `AvatarRendererScaleMixin` – hängt sich ans Ende von
  `AvatarRenderer.scale(AvatarRenderState, PoseStack)` und skaliert nur, wenn `state.id` deine eigene
  Entity-ID ist; rein optisch, liest und sendet nichts. **Nicht im Original** – auf Wunsch des Nutzers ergänzt.

## Eigener Wunsch: Block Highlight (nicht im Original)

- **Block Highlight** (`features/BlockHighlight`, Kategorie „Block Highlight“): `/cs highlight` markiert den
  Block unter dem Fadenkreuz mit einer farbigen Box (nochmal = entfernen), `/cs highlight <x> <y> <z>` dasselbe
  per Koordinaten, `/cs highlight list` zeigt alle, `/cs highlight clear` (oder der GUI-Button) löscht alle.
  Farbe und „durch Wände“ sind einstellbar. Jede Markierung gehört zu der Insel, auf der sie gesetzt wurde,
  und erscheint nur dort: Die Insel kommt aus der Tab-Liste („Area: Hub“, „Area: Private Island“, im Dungeon
  „Dungeon: Catacombs“); ohne solche Zeile (z. B. Singleplayer) zählt „Other“. Gespeichert als
  `Insel|x,y,z` in der Config. Hinweis: „Private Island“ ist ein Name für alle Privatinseln, Markierungen
  von deiner Insel erscheinen also auch beim Besuch fremder Privatinseln. Rein optisch, daher von „UI Features Only“ nicht gesperrt.
  **Nicht im Original** – auf Wunsch des Nutzers ergänzt.

## Eigener Wunsch: Hyperion third person (nicht im Original)

- **Hyperion third person** (`features/HyperionThirdPerson`, Kategorie „General“, standardmäßig aus): Sobald
  eine Hyperion in der Hand ist (SkyBlock-ID `HYPERION`, sonst Itemname), schaltet die Kamera auf Third
  Person (hinten); legst du sie weg, zurück auf First Person. Reagiert nur auf das Heraus-/Weglegen: F5
  funktioniert weiter, und zurückgeschaltet wird nur, wenn das Feature selbst umgeschaltet hat und die
  Kamera noch hinten ist. Rein optisch (nur Client-Kamera), daher von „UI Features Only“ nicht gesperrt.
  **Nicht im Original** – auf Wunsch des Nutzers ergänzt.

## Eigener Wunsch: UI Features Only (nicht im Original)

- **UI Features Only** (GUI → Kategorie „Settings“, standardmäßig aus): Hauptschalter, mit dem nur noch
  optische Features (ESP, HUDs, Solver, Overlays, Skyblock Pack) nutzbar sind. Gesperrt werden alle
  Toggles mit UAYOR-Badge plus die Toggles, die ohne Badge trotzdem etwas für den Spieler tun (Pet-/Loadout-
  Keybinds, Loadout-Menü schließen, Auto-close secret chests, Discipline sword assist, Fast Join /f /m /t;
  Liste `NON_UI_TOGGLES` in `Settings`). Beim Einschalten werden sie ausgeschaltet und im GUI ausgegraut;
  beim Ausschalten wird wiederhergestellt, was vorher an war (`uiOnlyRestore` in der Config). Solange der
  Schalter an ist, setzt ein Tick-Check jeden dieser Toggles sofort wieder auf aus (auch wenn ihn eine
  Taste, ein Befehl, ein Menü-Button oder die Config-Datei einschaltet), und der `PlayerController` gibt
  keinem Feature mehr Eingaben (sperrt damit auch `/cs rotate`). Zahlen- und Farbwerte bleiben einstellbar.
  **Nicht im Original** – auf Wunsch des Nutzers ergänzt.

## Eigener Wunsch: Auto Gift Opener (nicht im Original)

- **Auto Gift Opener** (`features/events/AutoGiftOpener`, Kategorie „Events“, ⚠ UAYOR, standardmäßig aus):
  dreht die Kamera zum nächsten platzierten White, Green oder Red Gift im Umkreis von 3,5 Blöcken und
  rechtsklickt es (Reichweiten, Suche alle 3 Ticks und 250 ms Klickabstand wie beim Auto Cake Eater). Kein
  Laufen. Erkennung: Armorstand mit Kopf-Item „White/Green/Red Gift“ oder mit „CLICK TO OPEN“-Namensschild
  (auch auf dem Namens-Armorstand direkt darüber). Dasselbe Geschenk höchstens alle 2 s; trifft das
  Fadenkreuz es nach 20 Ticks nicht, wird es kurz übersprungen. Nur in SkyBlock und ohne offenes Menü.
  **Nicht im Original** – auf Wunsch des Nutzers ergänzt.

## Milestone 26: Fully Automatic Swiftness

- **Fully Automatic Swiftness** (`features/dojo/AutomaticSwiftness`, Kategorie „Dojo“, ⚠ UAYOR): läuft zur
  neuesten Lime-Wolle der Swiftness-Challenge, auch über Lücken von 1–3 Blöcken.
  Übernommen: Ziel = zuletzt lime gewordener Wollblock (8 Blöcke waagerecht, 4 senkrecht), der Startblock
  unter den Füßen wird 100 Ticks ignoriert (der nächste andere Lime-Block ersetzt ihn), Ziel verfällt, wenn
  es keine lime/orange/rote Wolle mehr ist oder nach 200 Ticks, „erreicht“ = 0,26 Blöcke von der Mitte und
  langsamer als 0,16, Sprinten nur bis 38° Abweichung, nach einem verpassten Sprung (34 Ticks in der Luft,
  über 1,55 Blöcke daneben) 5 Ticks Schleichen zur Erholung, Schleichtaste antippen = Pause.
  *Anders als das Original:* Statt des 2.200-Zeilen-Planers mit festen Abständen je Lückenlänge rechnet `SwiftnessPlanner`
  die Vanilla-Bewegung Tick für Tick voraus: am Boden werden Rückschritt, Anlauf und Absprung durchprobiert und der schnellste
  sichere Sprung genommen, in der Luft wird auf die Blockmitte gelenkt und gebremst. Keine Routen über mehrere Blöcke: ein Ziel
  außerhalb eines Sprungs wird abgewartet. Lime-Blöcke werden jeden Tick gesucht statt aus Block-Update-Paketen gelesen.

### Swiftness-Testarena (nicht im Original)

- `/cs swiftness [maxGap 0-3] [sekunden 1-9] [heights]` (`features/dojo/SwiftnessTestArena`), `/cs swiftness stop` baut alles wieder ab.
  **Nur in der eigenen Singleplayer-Welt** (integrierter Server); auf fremden Servern verweigert der Befehl. Standard: Lücken bis 3, 4 Sekunden.
- Baut hoch in freier Luft eine Startplattform und setzt immer den nächsten Lime-Block in Sprungweite; die Wolle wird orange, rot und
  verschwindet. Nach einem Sturz geht es zurück auf die Plattform. HUD und Macro laufen wie in der echten Challenge.
- Chat: jeder Sturz und jedes verpasste Ziel mit Lücke; am Ende Zusammenfassung mit Quote und Durchschnittszeit je Lücke.
- *Nur nachempfunden:* Blockfolge, Zeiten und Punkte von Hypixel sind nicht bekannt. Ping und Server-Korrekturen fehlen.
- Behoben: `DojoPauseInput` liest jetzt die echte Schleichtaste (wie Original), vorher pausierte das eigene Brems-Schleichen des Macros ihn selbst.
  Swiftness erkennt neue Lime-Blöcke jetzt auch, wenn gerade kein anderer Lime-Block in der Nähe ist.

### Testarenen für Force, Mastery, Discipline und Control (nicht im Original)

- `/cs dojo <force|mastery|discipline> [stufe 1-3]`, `/cs dojo control [verzögerung ms]`, `/cs dojo swiftness`, `/cs dojo stop` (`features/dojo/DojoTestArena`).
  **Nur in der eigenen Singleplayer-Welt.** HUD und Macro laufen wie in der echten Challenge, am Ende steht eine Auswertung im Chat.
- Force: Zombies mit +10/+30/-30 von der Plattform schlagen. Mastery: gelbe Wolle, nach 3 s rot, dann weg; der Chat nennt den Abstand zu Rot.
  Discipline: Zombies mit vier Helmen, gezählt wird richtiges/falsches Schwert. Control: laufendes, springendes Wither-Skelett, Block auf dem Kopf zeigt die
  Zielgenauigkeit, dazu Punkte und Zeit wie in der Sidebar (`AutoDojo.scoreLines`).
- Eigene Items bleiben unberührt: Test-Items kommen nur in freie Hotbar-Slots und sind markiert, Test-Mobs auch. Reste nach einem Absturz verschwinden beim
  nächsten Laden; Plattform, Position und Abenteuermodus bleiben nach einem Absturz aber, wie sie zuletzt gespeichert wurden.
- *Nur nachempfunden:* Spawnrate, Laufwege, Rückstoß, Punkte und Grenzen für die Zielgenauigkeit sind ausgedacht. Mobs machen keinen Schaden.
  Stamina und Tenacity fehlen, dafür gibt es (wie im Original) kein Macro.

### Dojo-Macros nach Messung in der Testarena angepasst (24.12.2026)

Gemessen im Singleplayer bei rund 119 FPS, je 48 s. Die Arena ist nachempfunden, auf Hypixel ist nichts davon getestet.

- **Force** (`AutomaticForce`): Ziel- und Schubplanung des Originals (Rand, Seite, Fortschritt, Aufgeben, Sprint-Reset) übernommen. *Anders als das Original:*
  die Schubrichtung wägt Umweg gegen Weg zum Rand ab statt immer den nächsten Rand zu nehmen, und auf schlechte Zombies neben der Schlaglinie wird nur mit
  Schwert gewartet. Stufe 2: im Schnitt 380 statt 280 Punkte.
- **Mastery**: lässt nach Flugzeit des Pfeils + Ping + 150 ms Reserve los (Original: immer 330 ms vor Rot). Stufe 3: 50 von 50 Treffern vor Rot, auch bei 10 FPS.
- **Control**: Schalter „Control: lead by ping“ zielt um Ping + 270 ms voraus (Original: mindestens 430 ms). Bei 100-250 ms gleich gut,
  bei 0 ms 753 statt 560 und bei 400 ms 607 statt 400 Punkte.

### Übungsarenen für Dungeon-Rätsel (nicht im Original)

- `/cs practice simonsays`, `/cs practice icefill`, `/cs practice stop` (`features/dungeons/PracticeArena`). **Nur in der eigenen Singleplayer-Welt**, zum
  Selberspielen, mit Solver oder mit Automatik; Zeit, Bestzeit und Fehler stehen im Chat. Solange sie läuft, gilt die Welt für die Mod als Dungeon (Floor 7).
- Simon Says steht an der echten Stelle (110 121 91), dort muss Luft sein. Fünf Runden; Lampenzeiten sind geschätzt. Skip: dreimal auf Start klicken,
  bevor die ersten Knöpfe erscheinen, dann geht es direkt mit Runde 2 weiter (nachgebaut nach dem, was Original und Odin erwarten; hier bei jedem Versuch möglich).
- Behoben: Absturz beim Runterfallen nach dem letzten Ice-Fill-Boden. Dabei gefunden und für alle Automatiken behoben (`PlayerController.setKeyDown/pressUse`):
  wurde eine Automatik genau beim Loslassen einer Taste abgeschaltet, blieb die Taste gedrückt.
- Ice Fill nimmt zufällige Böden aus den Solver-Daten, immer in derselben Ausrichtung. Ein Fehler setzt den aktuellen Boden zurück.

### Menü auf einer Seite, Diana, Mining und Garden (24.12.2026, nicht im Original)

- **Menü** (`gui/CleanSkyScreen`): alles auf einer Seite zum Durchscrollen statt Kacheln und Untermenüs. Links alle Kategorien nach Gruppen als
  Sprungmarken, bei genug Platz zwei Spalten, Leiste ziehbar, öffnet an der letzten Stelle. Suche wie bisher.
- **Diana** (`features/diana/`): Burrows aus den Partikeln (Start, Mob, Schatz), Ziel aus der Partikelspur des Spatens, nächster Warp (Taste „Diana: warp to the
  burrow“, unbelegt), Statistik (`/cs diana reset`), Alarm bei seltenen Mobs, auch aus Koordinaten im Party-Chat. „Share rare creatures“ (UAYOR, aus) schreibt
  selbst in den Party-Chat. *Vereinfacht:* die Pfeile nach dem Graben werden nicht gelesen.
- **Mining** (`features/mining/`): Commissions als HUD mit Wegpunkten und Alarm; Crystal-Hollows-Karte mit Orten aus Sidebar, NPC-Texten und Chat-Koordinaten
  (`/cs ch add|remove <Ort>`, `/cs ch clear`). Ein Ort steht dort, wo du ihn betreten hast. Beim Lobbywechsel wird sie geleert.
- **Garden** (`features/garden/`): Farming-HUD (Ernte/h braucht Cultivating auf dem Werkzeug, Coins/h, Blöcke/s, Milestone, Yaw/Pitch); Besucher-Angebote mit
  Kosten, Wert der Belohnung und Coins pro Copper; Einkaufsliste (zählt das Inventar, keine Sacks). Nimmt nichts an und kauft nichts.
- **Run splits: pace**: Vorsprung oder Rückstand auf deine besten Abschnitte.
- `mixin/ClientPacketListenerMixin` liest dafür zusätzlich Partikel-Pakete (Art, Ort, Werte), nur lesend.
- Texte, Partikelwerte, Warps und Koordinaten sind Fakten aus SkyHanni und Skyblocker (beide LGPL, kein Code übernommen). Im Singleplayer mit nachgestellten
  Paketen und Texten getestet, auf Hypixel nicht.

## Tracker, Waypoints, Geldlisten und mehr (24.12.2026, nicht im Original)

Alles eigene Wünsche des Nutzers. Nichts davon spielt für dich: anzeigen, merken, melden. Kein neuer Netzwerkcode (die Preise kommen aus den
schon erlaubten zwei Listen), kein neues Mixin (`ClientPacketListenerMixin` reicht dieselben Partikel jetzt auch an die M7-Drachen weiter).
Gespeichert wird in `config/cleansky-extras.json` (`features/Extras`).

| Feature | Bedienung | Grenzen |
|---|---|---|
| M7-Drachen (`M7Dragons`) | Schalter in Dungeons, Reihenfolge einstellbar | Positionen und Partikel aus Odin; auf Hypixel ungetestet |
| Eigene Routen pro Raum (`Routes`) | Taste oder `/cs route add <Text>`, `undo`, `clear` | Punkte verschwinden beim Erreichen, bis du den Raum neu betrittst |
| Run-Rückblick, Catacombs-Rechner (`RunReview`) | nach dem Run im Chat, `/cs cata [Level]` | braucht „Run statistics“; Schnitt der letzten 20 Runs |
| Coins pro Stunde (`SessionTracker`) | HUD, `/cs session reset` | was bei offenem Menü passiert, zählt nicht; Säcke nur mit Sack-Meldungen im Chat |
| Gebote im Bazaar (`MoneyLists`) | grün = vorne, rot = überboten | Preise bis zu 1 min alt |
| Forge, Minions, Accessories (`MoneyLists`) | `/cs forge`, `/cs minions`, `/cs accessories` | Forge-Rezepte unter 6 min stehen hinten (Coins/h wäre dort Fantasie); Minions werden zwischen zwei Besuchen gemessen; Accessories nur, was Storage Search kennt |
| Craft-Plan (`Planner`) | `/cs plan [Anzahl] <Item>`, HUD | erstes Rezept zählt, Bestand nur aus geöffneten Menüs |
| Craft-Flips | gab es schon: `/cs flips` | |
| Hoppity, Fairy Souls, Relics (`Collectibles`) | Kategorie Waypoints, `/cs souls island`, `reset` | das Spiel verrät nicht, was du schon hattest |
| Bestiary, Trophy Fish, Rabbits (`CollectionLists`) | `/cs bestiary`, `/cs trophy`, `/cs rabbits` | nur geöffnete Seiten sind bekannt |
| Quick Wheel (`WheelScreen`) | Taste halten (Standard: nicht belegt), 8 eigene Befehle | |
| Tagesliste (`DailyList`) | `/cs daily`, HUD, Einträge und Reset-Stunde einstellbar | nur Experiments, Commissions und Fetchur haken sich selbst ab |
| Eigene Waypoints (`Waypoints`) | `/cs wp add`, `remove`, `list`, `clear`, Koordinaten aus dem Chat (3 min) | |
| Eigene Alarme (`ChatAlarms`) | `/cs alarm add <Text> \| <Banner>`, `list`, `remove <Nr>` | |
| Swiftness-Geist (`SwiftnessGhost`) | läuft in der Testarena mit | Ziele sind zufällig, der Geist zeigt also das Tempo, nicht den Weg |
| Erfolge (`Achievements`) | `/cs achievements` | nur lokal |
| Pests, Jacob, Powder, Mineshaft (`TabPanels`) | HUDs aus der Tab-Liste | die Teile müssen in `/widgets` an sein |
| Sea Creatures (`CreatureTracker`) | HUD, Alarm, `/cs creatures reset` | |
| Kuudra-Gewinn (`CroesusHelper`) | Free/Paid Chest wie die Dungeon-Truhen, zählt in Run-Statistik und Session | die Kosten des Kuudra Keys werden nicht abgezogen |
| Übungsarenen (`PracticeDevices`) | `/cs practice lights`, `arrows`, `blaze` | nur Singleplayer; Water Board fehlt, weil Hypixels Raum mit Wasserläufen und Kolben dafür nachgebaut werden müsste |

Daten neu erzeugen: `tools/build-collect-data.py` (NEU-REPO und SkyHanni-REPO, beide MIT).

## Milestone 25: Carnival, Jax & Beach Baller

Neue GUI-Kategorie „Carnival“; Auto Jax steht unter „General“. Alle Automatiken ⚠ UAYOR und standardmäßig aus.

- **Carnival-HUD** (`features/carnival/CarnivalAutomationHud`): Pause-Panel bei 12/116 wie im Original;
  Schleichtaste antippen pausiert die gerade laufende Carnival-Automatik.
- **Automatically Accept Carnival Games**: klickt „[Sure thing, partner!]“, „[Aye sure do!]“ oder
  „[You guessed it!]“, indem der Befehl der Chat-Option ausgeführt wird (wie ein Klick); derselbe Befehl
  höchstens einmal pro 20 Ticks.
- **Automatic Zombie Shootout**: mit der Carnival Dart Tube zuerst leuchtende Lampen (12 feste
  Positionen), sonst der Zombie mit dem besten Helm (Diamant > Gold > Eisen > Leder, dann der nächste),
  mit Vorhalt aus der Bewegung der letzten 6 Ticks × Ping/100 × (1 + Glättung/10); Schuss-Cooldown 2–6
  Ticks aus dem Ping, Zieltoleranz 1,3°.
- **Automatic Carnival Fishing**: optional zuerst der „Safe Water Approach“ (-45/20 schauen, 0,5 s geduckt
  vorwärts), dann der beste Fisch in 16 Blöcken (gelb > blau > rot über die Kopftextur bzw. den Namen),
  sichtbar, am Wasser, höchstens 55° nach unten; Vorhalt 50–300 % der letzten Bewegung (Standard 75 %),
  Wurf bei 1,3° Zielgenauigkeit, Einholen solange die „||||“-Leiste erscheint, Ende bei „points“.
  Die Kopftexturen werden als Text verglichen, nichts wird dekodiert.
- **Automatic Fruit Digging**: startet, wenn der Carnival Pirateman die Schaufel gibt; gräbt das 7×7-Sandfeld
  wie Minesweeper mit der Prioritätsregel des Originals (0-Hinweis = sicher, Hinweis = verdeckte Nachbarn
  = meiden, sonst geringste Bombenwahrscheinlichkeit, Ecken/Kanten, Startfelder), wartet 10 Ticks nach jedem
  Graben, überspringt Blöcke, die nach 5 s nicht brechen, und umrandet das aktuelle Ziel.
  *Vereinfacht:* läuft mit den 8-Richtungs-Tasten des Originals direkt zum Ziel statt per Pathfinder
  (das Feld ist eben).
- **Auto Jax** (`features/AutoJax`): Im Practice Mode auf Jax' Druckplatte (Hub, -55,5 62 -81,5) mit
  Shortbow/Terminator schießt er die noch dunklen der 14 Lampen ab, beginnend bei einer zufälligen.
  Jeder Schuss wird wie ein Pfeil simuliert (Geschwindigkeit 3, Schwerkraft 0,05, Luftwiderstand 0,99,
  5×5×5 Zielpunkte, nur Punkte, die der Pfeil als Erstes trifft); die Drehung dauert so lange wie der
  Shot Cooldown des Bogens (Lore, Standard 0,25 s ±10 ms).

- **Automatic Beach Baller** (`features/events/BeachBaller`, Kategorie „Events“, Taste „Toggle Automatic
  Beach Baller“): legt einen Bouncy Beach Ball aus der Hotbar (Rechtsklick alle 10 Ticks, bis ein Ball
  erscheint), läuft unter den Ball (Ziel = Position + 3 Ticks Bewegung, W/A/S/D in 8 Richtungen,
  optional geduckt), bis die Actionbar „Bounces: 40“ zeigt, geht zurück zum Start und legt den nächsten.
  Ballerkennung wie im Original (Name, Slime während der Server einen Ball meldet, „Dinnerbone“-Träger,
  Armorstand mit Ball-Kopf – Textur als Text verglichen, ohne die Reflection des Originals). Flugbahn:
  türkise Spur, orange Vorhersage (Schwerkraft 0,03, Luftwiderstand 0,99), grüne Landemarke. HUD mit
  Zustand, Bounces n/40 und Gesamtzahl. Schaltet sich ab, wenn ein Menü (außer Chat) aufgeht oder keine
  Bälle mehr da sind. *Vereinfacht:* HUD an fester Position.

*Kamera (seit Milestone 27):* Carnival, Jax und Fruit Digging drehen mit den Werten des Originals über die neue
Rotation (siehe „Milestone 27“). *Vereinfacht:* Klicks werden nicht vom Server bestätigt.

## Milestone 24: Fishing

Beide in der neuen GUI-Kategorie „Fishing“, beide ⚠ UAYOR, beide standardmäßig aus und über eigene
(anfangs unbelegte) Tasten gestartet/gestoppt: „Start CleanSky Fisher“ und „Start CleanSky Strider Fisher“
(Steuerung → CleanSky). Bitte während der Sitzung dabeibleiben (wie im Original gefordert).

- **Auto Fishing** (`features/fishing/AutoFishing` + `FishingCycle`): Der Zustandsautomat des Originals
  (`FishingCycle`) ist 1:1 übernommen: Wurfverzögerung 0,5 s ±25 ms, 2 s Warten auf den Haken,
  Neuwurf nach 12 s ohne Biss, angepasster Wurf nach fünf Fehlversuchen, Pausen von 4–14 s alle
  4–12 min, Kamera-Check nach einem Teleport, 15-s-Sicherheitsstopp. Bisserkennung über den
  „!!!“-/gelb-fetten Timer-Armorstand, der deinem eigenen Haken am nächsten ist. Während des Wartens
  bewegt sich die Kamera leicht. Slug-Trophy-Modus (10 s / 20 s Mindest-Bisszeit).
  Seekreaturen: Kohorte von 1 (bei „Double Hook“ 2) neuen Kreaturen innerhalb von 8 Blöcken um
  den Haken in 3 s, erkannt über Name und ❤-Lebensanzeige (Liste der 73 Seekreaturen wie im Original).
  Kill-Modi: auto, off, hyperion (Wither Impact, nach unten schauen), scepter, midas, whip, melee,
  other. Verzögerungen wie im Original: Fähigkeiten 375/500 ms + Zufall, 0,4 s nach dem Einholen.
  Abbruch bei mehr als 12 Blöcken Abstand oder nach 30 s ohne Schaden bzw. 120 s insgesamt.
  „Ignore Squids“, „Crouch While Fishing“, Status-HUD.
  *Vereinfacht / weggelassen:* kein Pathfinding zurück zum Platz (wirst du mehr als 1,25 Blöcke
  weggeschoben, stoppt er mit der Original-Meldung); Melee läuft nicht zur Kreatur hin; kein
  Pet-Wechsel, keine Deployables/Totems, kein Bazaar-Verkauf, kein Worm Fishing, kein Golden Fish
  Catcher, keine eigenen Kill-Regeln, kein Fire Veil, HUD an fester Position. Teleports werden an
  einem Positionssprung von über 4 Blöcken erkannt statt am Teleport-Paket (kein neuer Mixin).
- **Stridersurfer-Macro** (`features/fishing/StridersurferMacro`): Startet nur auf dem
  Sawyer-/South-Reaches-Platz (-694,5 121 80) in Galatea/Moonglade Marsh (Tab-Liste „Area:“), mit
  Blickrichtung je Platz wie im Original. Angeln mit den Original-Tickverzögerungen (Wurf 15 + 1–3,
  Einholen 10 + 1–3, 8 s Biss-Timeout mit Rute-Neuwurf). Er zählt Stridersurfer über deren
  ❤-Namensschilder und schreibt „Stridersurfers: n/10“ in den Chat. Ab der Schwelle (Standard 10)
  oder wenn ein sichtbarer Strider näher als 2 Blöcke ist, tötet er die Gruppe: geduckt mit dem
  Figstone Splitter / Helix Chopper (Zielpunkt unterer Körper, nur bei Fadenkreuz auf dem Ziel)
  oder per Soul-Whip-/Flaming-Flay-Abfolge (Axt 10 Ticks halten, Peitsche, zurück, 800 ms Pause).
  Kampfgrenzen 30 s / 12 s ohne Schaden / 1,5 s ohne erreichbares Ziel; Stopp bei mehr als 8 Blöcken
  Abstand vom Platz.
  *Vereinfacht:* kein Pet-Wechsel, kein Schritt nach vorn zur Kampfposition, kein Rückweg per
  Pathfinding, ein Schlag alle 2 Ticks statt der serverbestätigten Angriffswarteschlange, einfacheres
  HUD ohne Fishing XP/h, keine Darstellung der Startplatte.

## Milestone 23: Dungeon-Werkzeuge & Terminals
- **Fast Join** (GUI → Dungeons, je ein Schalter für /f, /m, /t): `/f5`, `/F5` oder `/f 5` schickt
  `/joininstance CATACOMBS_FLOOR_FIVE` (Master-Etagen und Kuudra-Stufen genauso). Das ist nur ein Ersatz
  für das Eintippen, deshalb ohne UAYOR.
- **Dungeon Breaker Charges Overlay:** Hältst du den DungeonBreaker, steht „⛏ n“ über dem Fadenkreuz
  (grün ab 14, gold ab 6, sonst rot). *Vereinfacht:* feste Standardposition des Originals, nicht verschiebbar.
- **Simon Says Helper (F7):** Nachdem du das Gerät selbst gestartet hast, werden die restlichen Knöpfe
  markiert (Farben einstellbar). **Automatic Simon Says** (UAYOR): Zielt und klickt die Knöpfe selbst,
  mit Klickabstand 120–240 ms und optionalem Skip-Helfer (zwei Start-Klicks im Abstand von 130 ms,
  einmal pro Welt), wie im Original. Die Etage kommt aus der Sidebar („The Catacombs (F7)“).
  *Vereinfacht:* Lampen und Knöpfe werden jeden Tick geprüft statt über Block-Update-Pakete.
- **AutoGFS** (UAYOR): Füllt alle 30 Ticks Ender Pearls (16), Superboom TNT, Inflatable Jerry und Decoy
  (je 64) per `/gfs` aus den Sacks auf. Mehrere Befehle gehen im Abstand von 20 Ticks raus. Die
  „Moved …“-Meldung wird durch eine kurze Bestätigung ersetzt, „cooldown“-Fehler werden ausgeblendet.
- **Terminal Solvers** (neue GUI-Kategorie „Terminals“, ein Schalter je Terminal-Typ): gleiche Erkennung,
  Lösungslogik und Farben wie das Original (Panes, Rubix, Click in Order, Starts With, Select All, Melody).
  Rubix zeigt die Klickzahl pro Scheibe, negativ heißt Rechtsklick. **Automatic Terminals** (UAYOR)
  klickt mit dem Takt des Originals: erster Klick nach 400 ms, dann alle 180–250 ms in zufälliger
  Reihenfolge; Melody einen Tick nach dem Ausrichten. Geklickt wird mit Mittelklick, bei Rubix ab drei
  Schritten mit Rechtsklick.
  Wie im Original gibt es eine eigene, skalierbare Terminal-Oberfläche („Custom terminal GUI“, „Terminal size“).
  *Vereinfacht:* keine Vorhersage von Klick-Ergebnissen; die Automatik wartet vor jedem weiteren Klick auf die
  Slot-Aktualisierung vom Server. Fehlklicks blockieren ist ein eigener Wunsch (siehe oben).
- **Auto Sell (Dungeons)** (UAYOR): Im Menü „Trades“ oder „Booster Cookie“ startet bzw. stoppt ein
  Button über dem Menü das Verkaufen; `/cs autosell` öffnet `/trades` und startet sofort. Passende
  Inventar-Items werden einzeln per Shift-Klick verkauft, 6 Ticks Abstand, jeweils mit Warten auf die
  Server-Bestätigung; nach 40 Ticks ohne Bestätigung stoppt es. Standardliste und ID-Regeln wie im
  Original. *Vereinfacht:* Button statt der Uhr im Menü (braucht keinen Item-Render-Mixin); statt
  des Item-Verwaltungsfensters gibt es zwei Textfelder: zusätzliche Item-Präfixe und abgeschaltete
  Standardeinträge (jeweils mit Komma getrennt).
- **Automatic Ice Fill** (GUI → Puzzles, UAYOR): Stell dich auf den ersten Block einer Ebene (Tasten
  loslassen), dann läuft es die Route des Ice Fill Solvers mit den Bewegungstasten ab. Es schleicht, gleicht
  das Rutschen auf Eis mit denselben Konstanten wie das Original aus (Schlupf 8.24, Bremsen,
  Seitenkorrektur) und steigt die Treppe zur nächsten Ebene hoch (zentrieren, laufen, springen bei
  Kollision, Zeitlimits 120/40 Ticks). Nach der dritten Ebene ist Schluss. Es stoppt bei „wrong block“-
  oder „diagonally“-Meldungen, bei offenen Menüs, wenn das Fenster nicht im Fokus ist oder wenn du die
  Route verlässt; dann weiter, indem du dich wieder auf den Startblock stellst. HUD-Hinweis wie im Original.
- **Dungeon Map** (neue GUI-Kategorie „Dungeon Map“): Tastet das Dungeon-Raster in der Welt ab wie das
  Original (Dachhöhe, zusammengesetzte Räume, Türen mit Typ Eingang/Wither/Blood/normal und offen/zu,
  Raumname per Kern-Hash und `rooms.json`). Dazu liest sie die Vanilla-Dungeon-Karte aus Hotbar-Slot 9
  (Layout-Erkennung, erkundete und ungeöffnete Räume, Raumtypen, Häkchen weiß/grün/fehlgeschlagen/
  unerkundet, Spielerpositionen). Farben wie im Original; Maßstab 180 %, Randfarbe #00FF00.
  *Vereinfacht:* einfache Rechtecke an fester, per X/Y einstellbarer Position statt des verschiebbaren
  Overlays; Spieler als Punkte (du grün, andere weiß) statt Köpfen und Pfeilen; keine Raumnamen und
  Secret-Zahlen auf der Karte; die Karte wird alle 5 Ticks aus Slot 9 gelesen statt aus dem Kartenpaket.
  `util/DungeonRooms` hat dafür `lookup(...)` und `roofHeight(...)` bekommen.
- **Terminal Simulator** (`/cs terminalsim`): Die sechs Terminals offline üben, mit derselben Erzeugung
  wie im Original (zufällige Panes, Rubix, Zahlen, Items, Melody-Takt 10 Ticks), Timer, rotem Aufblinken
  bei Fehlklick, „New“ und „Close“. Ist der Terminal-Solver an, sind seine Farben zu sehen. Es wird nichts
  an einen Server geschickt. *Vereinfacht:* ein Fenster mit einer Typ-Leiste statt der Vorschaukarten
  des Originals.
- `PlayerController.Feature.useOn(BlockPos)`: ein Rechtsklick auf einen Block, nur wenn das Fadenkreuz
  genau darauf liegt; `ScoreboardUtil.dungeonFloor()` liefert die Etage.

## Milestone 22: Dungeon-Puzzles
Neue GUI-Kategorie „Puzzles“ (alles standardmäßig aus, nur Anzeige, kein UAYOR):
Three Weirdos, Trivia (Quiz), Teleport Maze, Boulder, Creeper Beams, Ice Path, Tic Tac Toe, Blaze und
Ice Fill (mit „Optimized Ice Fill Paths“) und Water Board (Hebel-Reihenfolge mit Timern, Tracer zu den
nächsten zwei Hebeln, „Efficient Water Board Mode“). Gleiche Lösungsdaten (`assets/cleansky/dungeons/puzzles/`),
Positionen, Farben und Regeln wie im Original.
- Raumerkennung: `util/DungeonRooms` (+ `LegacyBlockIds`, `rooms.json`) ersetzt den großen DungeonScanner
  des Originals: gleicher Decken-Hash und dieselbe Drehung über blaue Terrakotta, aber nur für 1x1-Räume
  (alle Puzzles sind 1x1). Karte, Türen und Häkchen sind nicht enthalten.
- **Vereinfacht:** Block-Updates werden durch regelmäßiges Neuprüfen ersetzt (Creeper Beams, Ice Fill),
  Blaze-Namensschilder werden jeden Tick gelesen statt über Entity-Paket-Mixins, Boulder-Klicks über
  Fabrics UseBlockCallback. Das Leuchten durch Wände (bei Dungeon ESP „through walls“) zeichnet den
  ganzen Kasten durch Wände.
- Mixins: weiterhin acht. `ClientPacketListenerMixin` liest zusätzlich das Teleport-Paket
  (`handleMovePlayer`, TAIL) für den Teleport Maze Solver, nur lesend.
- **Neuer Mixin (jetzt neun):** `WaterBoardClockMixin` zählt Server-Ticks über die Ping-Pakete (wie im
  Original). Er liest nur die Ping-ID; die normale Antwort von Vanilla bleibt unverändert, nichts wird
  abgebrochen, gespeichert oder gesendet.
- Noch offen aus dem Block: Automatic Ice Fill.

## Milestone 21: Melody & Rift
- **Auto Melody** (GUI → Menus): spielt die Harfe („Harp -“-Menüs). Erscheint im unteren Streifen
  (Slots 27–35) Wolle, klickt es nach der eingestellten Verzögerung (0–500 ms, Standard 150) den
  Knopf darunter. Liegt darüber noch Wolle, folgt ein zweiter Klick 100 ms später. Über dem Menü
  stehen „Auto Melody!“ und die Server-TPS (aus den Zeit-Paketen geschätzt, wie im Original).
  ⚠ UAYOR. **Vereinfacht:** Die Menüposition wird wie in Vanilla berechnet statt per Reflection
  gelesen; ein Klick zählt sofort als ausgeführt.
- **Dance Room Solver** (GUI → Rift): Mirrorverse-Tanzraum. Auf das grüne Glas bei -265/32/-108
  stellen, dann auf den Stein treten. Danach läuft der Solver die quadratische Route im Takt der
  Bass-Noten, schleicht, springt und schlägt zu denselben Beats wie das Original und meldet Erfolg
  oder Fehlschlag im Chat. Die echte Schleichtaste pausiert. ⚠ UAYOR. **Vereinfacht:** Verzögerte
  Sprünge, Schläge und die 26-ms-Korrekturtipps laufen im Client-Tick (50-ms-Schritte) statt in
  eigenen schlafenden Threads.
- **Rift Automation HUD** (GUI → Rift, Standard an): Panel „Rift Automation / Mode / Sneak to
  pause“ in den Originalfarben, feste Position (12/160). Allgemein als `util/AutomationPauseHud`
  nachgebaut (später auch für Fishing). Die physische Schleichtaste wird über ihren gespeicherten
  Namen und GLFW gelesen, nicht per Reflection wie im Original.
- Mixins: weiterhin acht. `ClientPacketListenerMixin` liest zusätzlich Slot-Pakete und Zeit-Pakete
  (Melody) und gibt die Sound-Pakete auch an den Dance Room Solver. Alles nur lesend.

## Milestone 20: ESP-Block
- **Jerry ESP** (GUI → Jerry): Kästen um Jerrys (Farbe nach Seltenheit wie im Original:
  grün/blau/lila/gold), optional Tracer-Linie und „fremde Jerrys ignorieren“. Wie im Original auch
  außerhalb von SkyBlock aktiv.
- **Dungeon ESP** (GUI → Dungeons): Sterne-Mobs, Shadow Assassins/Minibosse und Fledermäuse, eigene
  Farben, Deckkraft, durch Wände, Performance-Modus. Nur im Dungeon, nicht im Bossraum. Mitspieler
  werden über die Tab-Liste erkannt (`util/DungeonState`, ersetzt die Dungeon-Karte des Originals).
- **Wither Door Highlight** (GUI → Dungeons): Kasten um ungeöffnete Wither- und Blood-Türen, grün
  sobald dein Team einen Schlüssel hat, sonst rot (Schlüsselzählung über dieselben vier
  Chatnachrichten wie im Original). Standard: nur die erste Tür, umschaltbar auf alle Türen.
  **Vereinfacht:** Das Original nimmt die Türen aus seinem großen Dungeon-Karten-Scanner. CleanSky
  prüft das feste Türraster selbst (Kohleblock = Wither, rote Terrakotta = Blood). „Erste Tür“ heißt
  hier: die erste Tür neben einem Raum, in dem du schon warst.
- **Secret Waypoints** (GUI → Dungeons): zeigt die eingebauten Secret-Wegpunkte des Raums, in dem
  du stehst (dieselben 377 Wegpunkte in 142 Räumen und dieselbe Raumerkennung samt Drehung wie im
  Original). Gesammelte Secrets verschwinden für den aktuellen Run: Truhe, Hebel und Essence- bzw.
  Redstone-Key-Schädel beim Rechtsklick, Items beim Aufheben, Fledermäuse beim Treffer-Sound. Vier
  Farben (Truhe, Item, Fledermaus, Essence), optional durch Wände.
  **Vereinfacht:** Die Wegpunktdaten liegen als normales JSON bei, das Original packt dasselbe JSON
  komprimiert. Aufheben und Rechtsklick werden über Fabric-Events erkannt statt über eigene Mixins.
  Der eine Etherwarp-Wegpunkt im Paket wird angezeigt, aber nicht automatisch abgehakt.
- **Blood Camp Helper** (GUI → Dungeons): sagt voraus, wo Blood-Mobs spawnen, mit Kasten und
  Countdown (z. B. „2.4s“). Gleiche Werte wie im Original: 16,1 Blöcke / 3,9 s in der ersten Welle,
  danach 11,9 Blöcke / 1,9 s. Farben einstellbar.
  **Anders gelöst:** Das Original dekodiert die Kopf-Textur (Base-64), um den Skin zu erkennen. CleanSky
  dekodiert nichts: Die kodierten Formen der 32 bekannten Skins sind vorab berechnet
  (`assets/cleansky/dungeons/blood-camp-skin-patterns.json`) und werden im Text gesucht. Für diese
  Skins kommt dasselbe heraus, und es gibt keinen Dekodier-Code im Mod.
- Neu: `render/WorldText` für Text in der Welt (Nachbau von JynWorldTextRenderer),
  `render/Esp.tracer`, `render/EspColor`.
- Mixins: weiterhin acht. `ClientPacketListenerMixin` hat eine zweite, rein lesende Injektion
  bekommen, die Sound-Pakete an Secret Waypoints weitergibt (Fledermaus-Secrets). Sie bricht nichts
  ab, speichert nichts und sendet nichts.
- Im Singleplayer kaum testbar. Ausnahme Jerry ESP: einen Rüstungsständer „Steve's Golden Jerry“
  direkt nach einem Mob spawnen. Der Rest kommt auf die Hypixel-Testliste.

## Milestone 19: Slayer & Kampf
- **Slayer Clicker** (GUI → Slayer): Hältst du links mit einer Slayer-Waffe (gleiche Liste von 32
  Waffen wie im Original, auch mit Reforge-Präfix und Sternen), klickt es mit 5–20 CPS (Standard 10).
  ⚠ UAYOR.
- **Auto Soulcry** (GUI → Slayer): Greifst du mit Voidwalker/Voidedge/Vorpal/Atomsplit Katana an,
  macht es höchstens einmal pro Sekunde einen Rechtsklick für Soulcry. Nicht im Tick eines
  Slot-Wechsels; der Slayer Clicker pausiert 160 ms. Wie im Original. ⚠ UAYOR.
- **Slayer HP Display** (GUI → Slayer): zeigt Timer und HP **deines** Bosses über dem Fadenkreuz,
  z. B. „(02:09) Sven Packmaster 1.1M❤“. Namensschild-Zuordnung wie im Original (Entity-ID-Abstände
  3/4, 1, 2, sonst nächster Körper). Feste Position (Standard des Originals).
- **Slayer ESP** (GUI → Slayer): Kästen um Slayer-Bosse und Minis (13 Namen wie im Original), bis
  64 Blöcke, Farbe als #RRGGBB (Standard #32CD32), Deckkraft 1–100 % (Standard 60), optional durch
  Wände. Nur in SkyBlock.
- **Terminator Clicker** (GUI → Dungeons): Hältst du rechts mit dem Terminator, klickt es links mit
  5–20 CPS (Standard 5) für Salvation. ⚠ UAYOR.
- Neu im GUI: Textfeld-Einstellung (`Settings.Text`), z. B. für die ESP-Farbe; gespeichert wird nur
  ein gültiger Wert. Neu im `PlayerController`: `useItem()` (ein Rechtsklick).
- Vereinfacht wie beim Dojo-Clicker: Ein Klick zählt sofort als ausgeführt; das Original wartet auf
  eine Netzwerk-Bestätigung.

## Milestone 18: Sonstiges, Year-500-Events, Render-Grundlage
- **Auto Conversation** (GUI → General): Bei „[NPC] …“ oder „Select an option:“ führt es den
  anklickbaren Befehl der Nachricht einen Tick später aus, wenn es genau einen gibt. Mit
  „pick first option“ nimmt es bei mehreren den ersten. Regeln 1:1 aus dem Original. ⚠ UAYOR.
- **/cs rotate <yaw> <pitch> [step] [deadzone]**: dreht die Ansicht sanft (step × 60 °/s,
  1–720; Toleranz 0,02–0,5; Standard 5 / 0,15 wie im Original). Bricht ab, wenn du selbst die
  Maus bewegst, ein Menü öffnest oder nach 5 s.
- **/cs jerryopener**: schaltet den Jerry Box Opener um (wie Taste J).
- **Highlight cake players** (GUI → Events): Hältst du ein Kuchenstück, bekommen Spieler im selben
  Kuchenteam (bis 10 Blöcke) einen farbigen Kasten, durch Wände sichtbar. Teamerkennung wie im
  Original (Lore/Name/Item-Daten, farbiges ⛄/⛃ im Spielernamen).
- **Auto Cake Eater** (GUI → Events + eigene Taste, standardmäßig nicht belegt): dreht sich zum
  nächsten „CLICK TO EAT“-Kuchen (3,5 Blöcke) und klickt ihn, 8 s Sperre pro Kuchen, 250 ms
  zwischen Klicks. HUD mit gegessenen Kuchen und Raffle-Tickets. ⚠ UAYOR.
- **Auto Claim Raffles** (GUI → Events + eigene Taste): klickt sich über /sbmenu → „Year 500 Raffle
  of the Century“ → „All Raffles“ → „Previous Raffles“ und holt jeden fertigen Preis ab, auch auf
  weiteren Seiten. Gleiche Zustände, Wartezeiten und Texte wie im Original. Schließt du selbst ein
  Menü, stoppt es („Interrupted“), die Taste startet neu. ⚠ UAYOR.
- Vereinfachung bei beiden HUDs: feste Position (die Standardposition des Originals), nicht verschiebbar.
- **Render-Grundlage** (`render/`): `WorldRender` (Fabric `LevelRenderEvents.END_MAIN`),
  `CleanSkyRenderTypes` (gleiche Pipeline wie das Original: entity-translucent, für „durch Wände“
  ohne Tiefentest) und `Esp` (Kasten, Umriss, Linie; Geometrie aus dem Original-`RenderUtils`).
  Darauf bauen alle ESP-Features auf. Noch nicht im Spiel getestet.
- GUI: Auch die Kategorie-Leiste links scrollt jetzt mit dem Mausrad.
- **Skyblock Pack Disabler** (GUI → Skyblock Pack): Während Hypixels SkyBlock-Pack geladen ist,
  behalten SkyBlock-Items ihr altes Aussehen. Grundlage ist die Itemliste des Originals mit 8411
  Items samt Kopf-Texturen, als Datendatei unter `assets/cleansky/skyblock-pack/items.json`.
  Sonderfälle wie im Original: Köcher-Pfeil, Katana-Cooldown, Terminator-Attunement. Optional:
  Minecraft-Farben (schaltet den Farb-Shader des Packs ab) und Minecraft-Tooltip.
  `/cs pack vanilla|hypixel` legt fest, ob das gehaltene Item alt oder neu aussieht.
  **Weggelassen:** der „Pack-Cache“ des Originals. Der lädt das Pack selbst per HTTP herunter,
  meldet dem Server sofort „geladen“ und speichert es auf der Platte. Das spart nur Ladezeit beim
  Joinen, braucht aber eigenen Netzwerkcode. Hier lädt Minecraft das Pack ganz normal selbst.
  Sechs neue, rein optische Mixins: `SkyblockItemModelMixin`, `SkyblockHeadMixin`,
  `SkyblockShaderMixin`, `SkyblockTooltipMixin`, `SkyblockTooltipSpritesMixin` und
  `SkyblockPackPacketsMixin`. Letzterer merkt sich nur, ob Hypixel das Pack geschickt hat; er bricht
  nichts ab und antwortet nichts. Die Itemliste wird aus dem eigenen Jar gelesen, nicht von der Platte.
- **Auto-close secret chests** (GUI → Dungeons, eigener Wunsch, **nicht im Original**): Im Dungeon
  (Scoreboard zeigt „The Catacombs“, gleiche Prüfung wie das Original) wird ein Menü mit dem Titel
  genau „Chest“ oder „Large Chest“ sofort geschlossen, wie mit Esc. Reward-Chests („Wood Chest“,
  „Bedrock Chest“ …), Croesus und Terminals haben andere Titel und bleiben offen. Neu dafür:
  `ScoreboardUtil.inDungeon()`.
- **Custom Mob ESP** (GUI → Custom Mob ESP): Kästen um alle Mobs, deren Name (oder das Namensschild
  darüber) einen deiner Einträge enthält, in der Farbe des Eintrags. Wie im Original: nur in
  SkyBlock, Suche alle 2–20 Ticks (Standard 4), max. 100 Einträge, Farbe #RRGGBB (Standard #FF5555),
  optional durch Wände. „Add new mobs“ öffnet den Editor (Name eintippen + Enter/Add, Farbe als Hex
  ändern, Remove). Vereinfacht: kein Farbwähler, kein Rückgängig, keine Anleitungsseite.
  **Im Singleplayer testen:** Da es nur „in SkyBlock“ läuft, ein Scoreboard mit „SKYBLOCK“ im Titel
  anlegen: `/scoreboard objectives add sb dummy "SKYBLOCK"` und
  `/scoreboard objectives setdisplay sidebar sb`. Dann z. B. „Zombie“ eintragen und einen Zombie spawnen.

## Control + Dojo-Clicker (Milestone 17)
**Control** (`features/dojo/Control.java`) ist eine Portierung des Original-Control: Es zielt auf das
Wither-Skelett und rechnet dabei Ping und Sprünge vor. Es hält dich in der Mitte der Plattform aus
gemeißelten Steinziegeln und schlägt mit dem Holzschwert Zombies weg, die zu nah kommen. Übernommen
sind alle Konstanten, die 11 Zielpunkt-Proben samt Lernlogik (bewertet über Punkte-/Zeit-Änderung
in der Sidebar, gleiche Regexe), die eingebauten Tuning-Standardwerte und die Zielreihenfolge.
Pause per Schleichen. ⚠ UAYOR.
Bewusste Unterschiede: Das Original schickt eigene Ping-Pakete an den Server, CleanSky nimmt die
Latenz aus der Tab-Liste (der Rückfallwert des Originals). Gedreht wird mit dem einfacheren
`PlayerController`-Dreher (max. 720°/s wie im Original, aber ohne die Reaktionszeiten je Stufe).

**Dojo-Clicker** (`features/dojo/Clicker.java`): Solange du in Force (oder in Discipline ohne
Vollautomatik) die linke Maustaste hältst, klickt er mit 6–16 CPS (Standard 10). Der Takt folgt dem
`ClickCadence` des Originals. In Discipline wechselt er vor dem Klick auf das passende Schwert,
sofern der Schwert-Assistent an ist. ⚠ UAYOR.

Seit M17 führt `PlayerController.attack` auch die Schwungbewegung aus, wie bei einem echten Klick.
Das betrifft auch die Vollautomatiken für Discipline und Force.

## SimpleNavigator + Vollautomatik Discipline (Milestone 15)
Das Original braucht fürs Hinlaufen ein eigenes Pfadfindungssystem (`WalkingPathfinder` + mehrere
Begleitklassen, zusammen 7.864 Zeilen: Eckenerkennung, Verbindungssprünge, Boden-Material-Straf-Kosten).
(Stand damals; seit 23.12.2026 mit eigenem Wegfinder, siehe „Pathfinding und Custom Skins“.) `SimpleNavigator` ersetzt das durch simples Geradeaus-Laufen: zum Ziel drehen, vorwärts halten, bei
Bedarf sprinten, bei Stillstand über 600ms springen. Reicht für die offenen Dojo-Arenen, navigiert aber
nicht so geschickt um komplexes Gelände wie das Original.

`AutomaticDiscipline` darauf aufgebaut: sucht den nächsten Discipline-Zombie (36 Block Radius, wie im
Original), rüstet das passende Schwert, läuft hin, schlägt zu (2 Tick Cooldown, wie im Original),
wiederholt. `feature.attack(entity)` nutzt `gameMode.attack(player, entity)`; das ist nicht aus dem
Original übernommen (dessen Angriffslogik steckt tief in `PlayerControllerUtil`), kompiliert aber
gegen 26.2. Ob der Angriff im Spiel korrekt ankommt, ist noch per `runClient` zu testen.

## Discipline (Milestone 14, nur der Assistent)
`Discipline.java` selbst ist, anders als beim ersten Lesen vermutet, kein Kampf-Bot, sondern ein
halbautomatischer Helfer: Über das echte Fabric-Event `AttackEntityCallback` (kein Mixin nötig) fängt
es deinen eigenen Angriff ab. Trägt der Zombie einen Helm aus Leder/Eisen/Gold/Diamant und du greifst
mit dem falschen Schwertmaterial an, bricht es den Schlag ab und wechselt zum richtigen Schwert, statt
den Treffer zu verschwenden, du schlägst danach selbst erneut zu. Nur aktiv, wenn "Fully automatic
Discipline" (noch nicht gebaut, das ist `AutomaticDiscipline.java`, 2.385 Zeilen) aus ist, genau wie im
Original. Kein UAYOR, weil es nicht selbst angreift, nur dein eigenes Schwert korrigiert.

## PlayerController (Milestone 13)
Ersetzt das Original-`PlayerControllerUtil` (7.726 Zeilen, Token-/Generationen-/Session-basierte
Eingabe-Arbitrierung für beliebig viele gleichzeitige Features). CleanSky braucht immer nur eine
Disziplin gleichzeitig, deshalb ist das hier eine simple Prioritätsliste: `feature(name, enabled,
priority)`, `capture()/cancel()`, `getOwnsInput()`, `rotateTo(...)`, `pressUse(bool)`,
`selectHotbar(slot)`. Gleiche Methodennamen und, wo bekannt, gleiche Zahlenwerte wie im Original
(Mastery ruft `rotateTo` z. B. mit genau 95ms/720°/s/0.15 auf, identisch übernommen), aber ein viel
einfacheres Innenleben. Das ist eine bewusste Vereinfachung der Umsetzung, keine aus dem Original
übernommene Datei. Die Drehung selbst ist seit Milestone 27 die des Originals (siehe dort).

## Mastery (Milestone 13, seit Milestone 27 wie im Original)
Zielt automatisch auf gelbe Wollblöcke, spannt den Bogen, lässt los, wiederholt.
Schleichen pausiert/setzt fort, genau wie im Original. Seit Milestone 27:
- **Ziel-Erkennung** wie im Original über Block-Update-Pakete (`util/BlockUpdates`): gelbe Wolle = neues Ziel,
  wird 3 Sekunden später rot, alles andere entfernt es.
- **Loslassen** wie im Original: Bogen voll gespannt (`BowItem.getPowerForTime` = 1), Ziel wird in unter 330 ms rot,
  Blick sitzt. *Vereinfacht:* Das Loslassen wird nicht vom Server bestätigt (das Original wartet auf seine
  Paket-Quittung und pausiert, wenn sie fehlt); das Ziel fällt direkt danach aus der Liste.
Zielpunkt (Blockmitte + 0,92 nach oben) ist unverändert aus dem Original übernommen.
UAYOR, hier zielt und schießt der Mod wirklich selbst, das ist die bisher deutlichste
Automatisierungsstufe im ganzen Projekt.

## Dojo (Grundgerüst, Milestone 12)
Reine Erkennung + Anzeige, noch kein automatisches Kämpfen: Scoreboard-Zeile "Dojo Arena" und die
Chat-Nachricht "Test of ... OBJECTIVES" mit einem der sechs Challenge-Namen sind unverändert aus dem
Original. HUD zeigt verstrichene Zeit, Punkte, bei Control zusätzlich die Time Bank, per Regex exakt
wie im Original ausgelesen. Fehlt bewusst: das Original hat dafür ein verschiebbares HUD-System und
eine TPS-Zeile aus einem noch nicht gebauten Feature ("Melody"); beides fehlt hier, der Rest steht.
Als Nächstes: die vier Disziplinen selbst, klein nach groß (Mastery → Discipline → Force/Swiftness).

## Bazaar-Features: Stand der Dinge
- **Auto-Sell** (`BazaarAutoSell.java`) ist auf bestätigten Button-/Nachrichtentexten aus einem
  *unschädlichen* Teil des Original-Mods aufgebaut (`BazaarSaleRules`), sollte also zuverlässig sein.
- **Quick Trade** (`BazaarQuickTrade.java`) folgt jetzt dem echten, per Screenshots bestätigten Ablauf:
  Such-/Kategorie-Seite(n) → Produktseite mit "Custom Amount" → Schild zum Eintippen der Menge
  → "Confirm Instant Buy/Sell" mit demselben "Custom Amount"-Item → fertig. Der Mod klickt sich
  durch alle Seiten und klickt "Custom Amount" zweimal (einmal zum Öffnen des Schilds, einmal zum
  Bestätigen danach), tippt aber **nie selbst auf das Schild**. Das bleibt bewusst bei dir: Eine
  automatisierte Zahl auf dem Schild wäre eine Blackbox ohne bestätigte API, und ein Zahlendreher dort
  kostet echte Coins. Der Mod sagt dir im Chat, welche Menge du eintippen sollst.
- Beide Features laufen über generisches Scannen der Menü-Slots nach Itemnamen (`getHoverName()`),
  nicht über feste Slot-Nummern, das macht sie robuster gegen kleine Layout-Abweichungen.

## Button-Look
`ThemedButton` (`gui/ThemedButton.java`) ersetzt den Standard-MC-Button komplett, kein 9-Slice, keine vanilla Textur.
Farben stehen gesammelt in `gui/Theme.java`. `.asToggle(boolean)` zeigt zusätzlich eine ON/OFF-Pille rechts im Button.

## Neue Features anmelden (für spätere Meilensteine)
Ein Feature ruft in `Settings.init()` einmal `register("Kategorie", new Toggle(...))` bzw. `new IntValue(...)` auf,
dann erscheint es automatisch im GUI. Pro Kategorie passen aktuell ca. 6 Zeilen aufs Panel.

## Nicht geprüft (bitte beachten)
- `./gradlew build` läuft für den gesamten Stand (Milestone 16) fehlerfrei durch (geprüft am 18.12.2026).
  Mit `runClient` getestet wurde bisher nur Milestone 1; alle späteren Features sind kompiliert, aber im Spiel noch ungetestet.
- Pet-Slot-Layout: Taste N klickt Menü-Slot 9+N (wie im Original). Falls 8/9 nichts bewirken,
  `FIRST_SLOT`/Mapping in `PetKeybinds.java` anpassen.
- Wardrobe nutzt Slots 36-44 (Seite 1).

## Hinweis
Das Klicken von Menüs per Tastendruck ist Automatisierung. Ob Hypixel das in deinem Fall duldet, hängt von deren
aktuellen Regeln ab – das Risiko trägst du.

## Eigener Wunsch: Party-Finder-Liste (nicht im Original)

- **Party Finder list** (`features/dungeons/PartyFinderList`, Kategorie „Dungeons“, standardmäßig an): Solange Hypixels
  Menü „Party Finder“ offen ist, stehen alle Partys der aktuellen Seite als Liste links davon: Floor („F7“/„M7“, „E“),
  Leader, Mitgliederzahl, Mitglieder als farbige Klassen-Buchstaben mit Level, fehlende Klassen, Anforderungen
  („Cata 24“, „Class 30“) und die Note. Grüner Balken = beitretbar, roter = nicht („Requires …“). Hovern zeigt den
  echten Tooltip der Party, ein Klick auf eine Zeile klickt genau diesen Slot im Menü (normaler einzelner Klick).
  Seiten, Filter und Aktualisieren bleiben im Hypixel-Menü. Liest nur die Item-Lore; Lore-Formate wie in SkyHanni.

## Eigener Wunsch: No Fog, No Weather, Held Item, Swing speed (nicht im Original)

- **No Fog** (General): schiebt den Umgebungsnebel (Luft, Regen, Wasser, Lava, Schnee, Blindness/Darkness) weit weg,
  nachdem das Spiel ihn berechnet hat; der weiche Rand an der Sichtweite bleibt. Neuer Mixin `FogRendererMixin`
  (rein optisch, ändert nur die zurückgegebenen Nebelwerte).
- **No Weather** (General): Regen und Schnee werden nicht gezeichnet. Neuer Mixin `WeatherEffectRendererMixin`
  (rein optisch, bricht nur das Zeichnen ab).
- **No Fire** (General): das Feuer-Overlay vor den Augen beim Brennen wird nicht gezeichnet (Schaden bleibt).
  Neuer Mixin `ScreenEffectRendererMixin` (rein optisch, bricht nur das Zeichnen ab).
- **No Hurt Cam** / **No View Bobbing** (General, 23.12.2026, standardmäßig aus): kein Kamerawackeln bei Schaden (auch
  die Neigung beim Tod entfällt, gleiche Spielmethode) bzw. kein Schwanken von Kamera und Hand beim Laufen. Neuer Mixin
  `GameRendererBobMixin` (rein optisch, überspringt nur `bobHurt`/`bobView`).
- **Held Item** (eigene Kategorie): X/Y/Z-Verschiebung (in 1/100 Block, links gespiegelt) der ganzen Hand (auch leer)
  und Größe des gehaltenen Items in der Ich-Perspektive. Seit 21.12.2026 wirkt die Größe erst direkt vor dem Zeichnen
  des Items (skaliert um den Griff); vorher skalierte sie Minecrafts Arm-Verschiebung, Schwung und Laufen mit, sodass
  sich das Item beim Vergrößern verschob. Mixin `ItemInHandRendererMixin` (rein optisch, nur der lokale Pose-Stack).
- **Swing speed** (Held Item): Geschwindigkeit der eigenen Schwung-Animation in Prozent. Nur die Animation; das
  Swing-Paket schickt `LocalPlayer.swing` unverändert, Angriffe und Cooldowns bleiben gleich. Neuer Mixin
  `LivingEntitySwingMixin` (gilt nur für den eigenen Spieler).
- **Dungeon-Karte geht nicht mehr aus:** `ScoreboardUtil.inDungeon()`/`dungeonFloor()` merken sich die Dungeon-Welt
  und den Floor bis zum Weltwechsel; ein kurz flackerndes Scoreboard blendet die Karte nicht mehr aus.

## Eigener Wunsch: Infinite chat und neues Menü (nicht im Original)

- **Infinite chat** (Chat, standardmäßig an): Vanilla behält nur die letzten 100 Chatnachrichten; jetzt bleibt der
  ganze Verlauf der Sitzung zum Hochscrollen. Neuer Mixin `ChatComponentMixin` (rein optisch, hebt nur das Limit
  der lokalen Chat-Liste auf).
- **Menü-Umbau** (`gui/CleanSkyScreen`): Startseite mit Kacheln pro Gruppe (General, Chat, Visuals, Inventory,
  Dungeons, Combat, Islands; unbekannte Kategorien unter „Other“). Ein Klick öffnet die Gruppe: links ihre
  Unterpunkte (z. B. Dungeons → Dungeons, Dungeon Map, Terminals, Puzzles), rechts die Settings; „« Back“ (nur in den Gruppen, nicht
  auf der Startseite) oder ein Klick auf den Titel „CleanSky“ führt zur Startseite.
  Die Suche oben rechts durchsucht weiter alles. Titelzeile „CleanSky » Gruppe » Unterpunkt“.

## Eigener Wunsch: Chat-Extras, Zoom, Hide Armor, Cooldowns (nicht im Original)

- **Chat timestamps** (Chat, aus): „[21:42]“ dunkelgrau vor jeder Nachricht.
- **Compact chat** (Chat, an): dieselbe Nachricht direkt nacheinander wird eine Zeile mit „(x2)“, „(x3)“ …
  (Leerzeilen nie).
- **Copy chat** (Chat, an): Rechtsklick auf eine Nachricht im offenen Chat kopiert ihren Text (ohne Uhrzeit/Zähler).
  Die Zeile unter der Maus wird wie bei Minecrafts klickbaren Chat-Links gefunden (`captureClickableText`).
  `features/chat/ChatExtras`; Mixins: `ChatComponentMixin` (Limit, Uhrzeit, Zusammenfassen – nur die lokale
  Chat-Liste) und `ChatComponentAccessor` (liest nur die sichtbaren Chatzeilen).
- **Zoom** (General → „Zoom factor“ 2–10x): Taste „Zoom (hold)“, Standard C wie OptiFine. Neuer Mixin
  `CameraZoomMixin` (rein optisch, teilt nur das Sichtfeld).
- **Hide own armor** (Player Model, aus): eigene Rüstung und Kopf-Helme werden auf deinem Modell nicht gezeichnet;
  andere sehen sie weiter. Neue Mixins `HideArmorMixin` und `HideHeadItemMixin` (rein optisch, nur dein Spieler).
- **Ability cooldown HUD** (General, an; verschiebbar in `/cs huds`): nach „-50 Mana (Fähigkeit)“ in der
  Action-Bar wird „Cooldown: Ns“ dieser Fähigkeit aus der Lore des gehaltenen Items gelesen und heruntergezählt;
  „This ability is on cooldown for Ns.“ korrigiert die Restzeit. Vereinfacht: Fähigkeiten ohne Manakosten und
  Cooldown-Reduktionen werden nicht erkannt (`features/AbilityCooldowns`).

## Milestone 27: Rotation wie im Original, Run Splits, Drops, Reforges, Teammates

- **Rotation 1:1 wie im Original** (`dojo/PlayerController.rotateTo`): Statt einer festen Drehung pro Tick wird jetzt
  pro Bild gedreht, als künstliche Mausbewegung über Vanillas eigene Empfindlichkeits-Rechnung. Das entspricht
  `PlayerControllerUtil.turn` + `MouseHandlerSyntheticTurnMixin` des Originals: exponentielle Annäherung mit der
  Antwortzeit, gedeckelt auf Grad/Sekunde, optional weich anlaufend (Auto Fishing: 90 ms wie im Original), gleiche
  Grenzen (Antwortzeit 10–500 ms, 1–720 °/s, Toleranz 0,02–0,5°, Interaktions-Toleranz bis 15°). Echte Mausbewegung
  bricht die Drehung ab, Smooth Camera und Fernrohr ebenso. Ist das Fenster nicht im Fokus, wird ersatzweise pro Tick
  gedreht (das Original dreht dann nur bei bestimmten Features im Hintergrund). **Neuer Mixin (jetzt
  siebenundzwanzig):** `MouseHandlerTurnMixin` – addiert vor `turnPlayer` nur die eigene Drehbewegung zur
  Mausbewegung dieses Bildes; liest und sendet sonst nichts. Das schützt **nicht** vor Bans (siehe Auto Jax).
- **Werte aus dem Original übernommen:** Zombie Shootout (Antwortzeit 65 + Glättung × 9 ms, 240 °/s, 0,35°),
  Carnival Fishing (75 + Glättung × 8 ms), Fruit Digging (100 ms, 240 °/s), Auto Jax (Antwortzeit = Schuss-Cooldown
  ±10 ms, 240 °/s, 0,35°), Auto Fishing (90 ms/360 °/s/0,5°, Kampf mit 10° Interaktions-Toleranz, langsames Umsehen
  500 ms/24 °/s).
- **Mastery** wie im Original (Block-Update-Pakete, Loslassen bei voller Spannung kurz vor Rot), siehe oben.
  `ClientPacketListenerMixin` liest dafür zusätzlich Block-Update- und Abschnitts-Update-Pakete (nur lesend,
  `util/BlockUpdates`).
- **Leistung:** Sidebar- und Tab-Zeilen werden je einen Tick (50 ms) zwischengespeichert, statt bei jedem Aufruf
  neu gebaut zu werden (`ScoreboardUtil.getSidebarLines`, `TabList.lines`).
- **UI Features Only** schaltet weiterhin alle Automatiken auf einmal ab (ein zweiter „Alles aus“-Schalter ist
  deshalb nicht nötig).

### Eigener Wunsch: neue Anzeigen (nicht im Original)
Alles in diesem Abschnitt ist **nicht im Original** und auf Wunsch des Nutzers ergänzt; alles nur lesend/optisch.
- **Run splits** (Dungeons, an; `features/RunSplits`, verschiebbar): Dungeon-Splits (Blood Open, Blood Clear, Portal,
  Boss-Phasen je Floor, F7: Maxor/Storm/Terminals/Goldor/Necron) und Kuudra-Splits (Supplies, Build, Stun; T5 mit
  Eaten/DPS) mit Bestzeit je Abschnitt (`splitBests` in der Config) und Liste im Chat am Ende. Start bei „Starting
  in 1 second.“. Die Chat-Zeilen stammen aus Odins `SplitsManager` (BSD-3, Hinweis in `THIRD_PARTY_DATA.md`); der Code
  ist eigener. Die alten Kuudra-Phasen im Kuudra helper sind dafür entfernt.
- **Drop tracker** (General, aus; `features/DropTracker`, verschiebbar): zählt RARE / VERY RARE / CRAZY RARE / INSANE /
  RNGESUS / PET DROPs der Sitzung je Item. `/cs drops reset` leert ihn. Keine Preise (kein Netzwerk).
- **Reforge info** (Inventory, aus; `features/inventory/ReforgeInfo`): Tooltip-Zeile „Reforge: Fabled (Dragon Claw)“
  bzw. „(Blacksmith)“. Daten `reforges.json` aus dem NEU-REPO (MIT), erzeugt mit `tools/build-reforges.py`. Einen
  Hinweis „Max-Enchant“ gibt es nicht: Das NEU-REPO hat keine Tabelle der Höchststufen, raten wäre falsch.
- **Teammate highlight** (Dungeons, aus; `features/dungeons/TeammateHighlight`): Mitspieler im Dungeon mit Umriss in
  ihrer Klassenfarbe (wie Leap-Overlay), wahlweise durch Wände.
- **Party invite alert** (Chat, aus; `features/chat/PartyInviteAlert`): Banner „Party invite from Name“ mit Ping.
  Nimmt nichts an.
- **Chat tabs** (Chat, an; `features/chat/ChatTabs`): Reiter **All / Party / Guild / Private** über der Chat-Eingabe.
  Ein Reiter blendet nur die anderen Nachrichten aus (Vanillas eigenes `ChatComponent.setVisibleMessageFilter`, kein
  neuer Mixin); nichts wird gelöscht, „All“ zeigt wieder alles. Der Reiter bleibt auch bei geschlossenem Chat
  aktiv. Ein gelber Punkt zeigt ungelesene Nachrichten in einem anderen Reiter (Hinweis über den vorhandenen
  `ChatComponentMixin`). Zuordnung nach Hypixel-Format: „Party > …“/„Party Finder > …“ plus Party-Systemzeilen
  (Einladungen, Beitritt, Verlassen …), „Guild > …“/„Officer > …“ plus Gilden-Systemzeilen, „From …“/„To …“.
- **Chat tabs: send in tab channel** (Chat, an): Was du im Party-/Guild-/Private-Reiter tippst, geht als `/pc`, `/gc`
  bzw. `/msg <letzter Gesprächspartner>` raus statt in den allgemeinen Chat (Partner = Name aus der letzten
  „From …:“/„To …:“-Zeile; ohne Partner normal). Befehle mit „/“ bleiben unverändert. Über Fabrics
  `ClientSendMessageEvents.ALLOW_CHAT` + `sendCommand`, wie die anderen Befehls-Features; kein Mixin.

## Skins & Camo und Extras, 23.12.2026 (Nutzerwünsche, nicht im Original)

Alles unter „Skins & Camo“ ist nur auf dem eigenen Bildschirm zu sehen, es wird nichts gesendet.

- **Emotes** (`features/camo/Emotes`, `/cs emote`, Taste): Dab, Griddy, Floss, T-Pose, Sit, Wave, Helicopter. Einfache eigene Bewegungen, ohne Ellbogen/Knie.
- **Model Swap** (`features/camo/ModelSwap`, Skin-Fenster „For: …“): Dungeon-Party, andere Spieler, Mobs nach Namen, eigenes Pet als Skin/3D-Modell.
  F7-Wither auch über den letzten `[BOSS]`-Sprecher. Unsichtbare Mobs bleiben unsichtbar.
- **Kill Effects** (`KillEffects`, `Ragdolls`, `Jackpot`): Blitz, Konfetti, +1, Sounds. Kill = Tod innerhalb 3 s nach eigenem Schlag; Pfeile/Fähigkeiten
  nur mit „Every death nearby“. Ragdolls vereinfacht: der ganze Mob taumelt, Gliedmaßen sind steif. Jackpot nutzt nur schon geladene Preise.
- **Trails & Aura** (`Trails`): Regenbogen, Flammen, Herzen, Aura, Heiligenschein, Flügel.
- **Set arms (.glb)** (`gui/ArmScreen`): Schultern und Hände anklicken, dann bewegt ein Modell ohne Skelett auch die Arme (Kleidung daran dehnt sich mit).
- **Timer HUD** (`features/Timers`): Cookie, God Potion (Text unter der Tab-Liste), Forge (Tab-Widget, wird gemerkt), Events aus dem SkyBlock-Kalender.
- **Run statistics** (`features/RunStats`, `/cs runs`): jeder Dungeon-/Kuudra-Run in `config/cleansky-runs.json`; Secrets/Tode sind Team-Werte,
  Truhen zählen zum letzten Run.
- **Team summary** (`features/dungeons/TeamSummary`, `/cs team`): nach dem Run pro Spieler Räume, Secrets, Crypts, Tode, Terminals, Hebel, Devices.
  Secrets sind geschätzt (Hypixel nennt nur die Teamzahl; aufgeteilt auf Spieler in Räumen mit offenen Secrets), Crypts nach dem nächsten Spieler.
- **Profiles** (`features/Profiles`, `/cs profile`): Default, Dungeon, Slayer, Farming mit eigenen Schaltern, Zahlen und HUD-Plätzen, optional automatisch.
  Gilt auch für Automatiken, die im jeweiligen Profil an sind.
- Neue Mixins, rein optisch bzw. nur lesend: `HumanoidModelEmoteMixin`, `PlayerTabOverlayAccessor`; `LivingEntityRendererModelMixin` zeichnet jetzt auch
  getauschte Mobs, `EntityRendererMixin` blendet Mobs aus, die gerade als Ragdoll fliegen.

## Pathfinding und Custom Skins, 23.12.2026 (eigene Wünsche)

- **Wegfinder** (`dojo/PathFinder`): eigene Version des Original-`WalkingPathfinder` (A*, gleiche Gehzeiten als Kosten).
  Zusätzlich: echte Bodenhöhen (Halbblöcke, Teppiche), Treppen ohne Springen, Sprünge über 1–2 Blöcke Lücke, Umwege um
  Lava/Feuer/Kakteen, Teilwege bei weit entfernten oder nicht geladenen Zielen, gerade Linien statt 45°-Zickzack. Fehlt: Leitern,
  Ranken, Türen, Schwimmen, Blöcke abbauen/setzen.
- **Läufer** (`dojo/PathWalker`): folgt dem Weg, rundet Kurven, springt, plant neu, wenn er hängt oder herunterfällt. Die Suche läuft
  im Hintergrund. `SimpleNavigator` nutzt ihn; damit laufen **Discipline**, **Force** (mit Kantenschutz; seit 24.12.2026 eigener Planer) und
  **Fruit Digging** um Hindernisse. Nicht umgestellt: Swiftness, Control, Beach Baller, Dance Room, Ice Fill und Carnival Fishing
  (eigene, feste Bewegungen aus dem Original, kein Laufen zu einem Ziel).
- **Auto Walk** (Risiko-Badge, Standard aus): `/cs walk <x> <y> <z>`, `/cs walk npc <Name>`, `/cs walk stop`. Zeichnet den Weg.
  Jede Bewegungstaste bricht ab, Menüs pausieren. Als Befehl nicht im Original.
- **Custom Skins** (`/cs skin` oder Player Model → Choose skin; nicht im Original): Skin-PNGs aufs Fenster ziehen oder in
  `config/cleansky-skins` legen, dann anklicken. 64x64, alte 64x32 und HD-Skins; Arme auto/slim/wide. **Nur du siehst ihn**: Den
  echten Skin zu ändern bräuchte das Login-Token, das CleanSky nie anfasst. Neuer, rein optischer Mixin `PlayerInfoSkinMixin`
  (vergleicht nur die eigene Spieler-ID).
- **3D-Modelle** (nicht im Original, nur für dich sichtbar), im selben Fenster:
  - `.glb` (`features/GlbModel`): Texturen müssen in der Datei stecken (PNG/JPEG). Wird auf Spielergröße skaliert und nach vorn gedreht; Knochen-
    oder Objektnamen (Mixamo, Blender, VRoid, Unreal …) werden auf Kopf, Körper, Arme, Beine verteilt, T-Pose-Arme nach unten gedreht.
    Ohne erkennbare Namen: Aufrechte Figuren werden nach vorn gedreht, Beine und Kopf bewegen sich geschätzt nach Körperhöhe
    („Move 3D models without a skeleton“), Arme bleiben starr, First Person zeigt die normale Hand; alles andere steht starr.
    Große Modelle werden beim Laden (im Hintergrund) auf „3D model detail“ (Standard 60.000 Dreiecke) vereinfacht; Dateien bis 256 MB,
    6 Mio. Dreiecke. „Turn .glb“ dreht um 90°. Fehlt: eigene Animationen, Ellbogen/Knie, Morphs, Draco/meshopt.
  - Bedrock (`features/BedrockModel`): `name.geo.json` + `name.png` (Blockbench: Export Bedrock Geometry). Keine Animationen.
  - Rüstung sitzt weiter an den normalen Stellen; bei Bedarf „Hide own armor“ einschalten.
  - Mixins (rein optisch, nur eigenes Modell): `LivingEntityRendererModelMixin` (tauscht das Modell beim Zeichnen), `AvatarRendererSpinMixin`
    (Textur, Hand, Spin).
- **Spin** (`features/ModelSpin`, nicht im Original): eigenes Modell dreht sich schnell, **nur auf deinem Bildschirm** (F5). `/cs spin`, Taste oder
  Player Model → Spin; Tempo, Jitter, Kopf nach unten. Ändert nur die Kopie der Winkel im Renderer, nie die echte Blickrichtung; es geht nichts an den Server.

## Drops, Storage-Suche, Flips, Schutz, Leap-Menü und Fehlerbehebungen, 23.12.2026 (eigene Wünsche, nicht im Original)

**Behoben**
- **Ping:** Hypixel schreibt für alle etwa 1 ms in die Tab-Liste. `util/Ping` misst jetzt selbst: das normale Ping-Paket von
  Minecraft (wie bei F3+3, enthält nur einen Zeitstempel) an den Server, auf dem du bist, alle 2 s und nur solange etwas den
  Ping anzeigt oder braucht. `ClientPacketListenerMixin` liest die Antwort (nur lesend). Median der letzten fünf. Auch der
  Vorhalt in Dojo „Control“ nutzt ihn.
- **Terminal-Simulator** benutzt dieselbe Oberfläche wie echte Terminals (Custom terminal GUI, Terminal size) und „Block wrong clicks“.
- **Custom terminal GUI** und **Block wrong clicks** hingen am Schalter „Terminal Solvers“ und laufen jetzt auch ohne ihn (dann ohne Lösungsfarben).

**Neu**
- **Drop tracker: coins:** Wert pro Drop, Summe, Coins/Stunde (nur SkyBlock-Zeit) und Gewinn geöffneter Dungeon-Truhen.
  Slayer-Drops zählen über die Chat-Zeile; Quest-Kosten werden nicht abgezogen. „?“ = kein Preis bekannt.
- **Storage search:** `/cs find <Item>`, `/cs storage`. Merkt sich Ender Chest, Backpacks, Taschen und Insel-Truhen beim Öffnen
  (pro Profil, `config/cleansky-storage.json`, nur lokal). Zeigt den Stand vom letzten Öffnen.
- **Craft flips:** `/cs flips`, Verkaufspreis nach Gebühren minus Rohkosten. Nur Anzeige; Klick = `/viewrecipe`. Nicht geprüft:
  Rezept-Voraussetzungen, Forge-Zeit, wie schnell sich etwas verkauft.
- **Protect valuable items** und **Auction price warning** (`features/prices/ItemProtection`): halten den eigenen Klick einmal
  auf, derselbe Klick binnen 3 s geht durch. Q in Dungeons ist ausgenommen (Klassen-Fähigkeit). Items ohne Preis sind nicht geschützt.
- **Missing enchants** (Shift = Liste mit Preisen) und **Compare items** (Taste V halten; vergleicht die Werte aus der Lore, keine Set-Boni).
- **Etherwarp preview:** Zielblock grün/rot, Regeln wie `SecretEtherwarp` im Original.
- **Spring Boots height:** Sprunghöhe als HUD und Kasten (Tonhöhen und Tabelle nach Odin).
- **Leap menu in boss rooms** (Dungeons, an; `features/dungeons/LeapMenu`): im Bossraum statt des Spirit-Leap-Fensters bis zu vier
  große Karten (Kopf, Name, Klasse, tot; bei geladenen Spielern Entfernung und in der Terminal-Phase der ungefähre Abschnitt S1–S4).
  Klick auf das Viertel oder Tasten 1–4 = ein normaler Klick. Reihenfolge nach Klasse, bleibt den ganzen Run gleich.
  Außerhalb des Bossraums bleibt es bei der Leap-Karte. Köpfe werden jetzt auch mit Rang im Namen erkannt, ebenso das Menü „Teleport to Player“.
- **Simon Says behoben:** Die Anzeige liest echte Block-Änderungen (`LevelChunkMixin`, nur lesend, wie Odin) statt Pakete. Der Server
  schickt einen angeklickten Block bei jedem Klick erneut; der noch gedrückte Startknopf sah dadurch beim Skip wie ein Neustart aus und
  die Reihenfolge ging verloren.
- Der Storm-Säulen-Timer (P2) ist auf Wunsch wieder entfernt. Nicht gebaut: Timer-HUD und Garden-HUD (waren optional).

## Item-Preise, Slot-Locking überall und mehr, 23.12.2026 (eigene Wünsche, nicht im Original)

- **Slot lock überall** (`features/inventory/ContainerOverlays`): Taste „Lock slot“ über einem beliebigen Slot, auch in Truhen,
  Backpacks, Ender Chest und anderen Menüs. Solange die Taste nicht belegt ist, geht in Inventaren **L**. Menü-Slots werden
  über den Menü-Titel gemerkt, normale Truhen über ihre Position. Blockiert jetzt auch Offhand-Tausch, Doppelklick-Einsammeln
  und Slot-Binds auf gesperrte Slots; Auto Sell (Dungeon) lässt gesperrte Slots aus. Grenze: Knöpfe, die auf dem Server
  mehrere Items auf einmal verkaufen oder verschieben („Sell Inventory Now“), kann die Sperre nicht aufhalten.
- **Item prices** (Inventory, an; `features/prices/ItemPrices`): Tooltip mit Bazaar-Preis (Sofortkauf/-verkauf, auch für den
  ganzen Stack), sonst niedrigstem BIN, dazu NPC-Preis. Auch in der Item-Liste. „~“ = mitgelieferter Stand, solange geladen wird
  oder gerade niemand verkauft. Der BIN wird über den Namen zugeordnet und gilt fürs günstigste, meist nackte Item; Pets ab
  Level 100 werden getrennt gesucht.
- **Raw craft cost** (an): Materialkosten des Rezepts, jedes Material auf dem günstigsten Weg (kaufen oder selbst craften).
  „+ ?“ = mindestens ein Teil hat keinen Preis (z. B. Rift- oder Quest-Items).
- **Enchants & upgrades** (an): Enchants (Bazaar-Bücher), Recombobulator, Potato Books, Sterne und Master Stars, Reforge-Stein,
  Gems und Gem-Slots, Scrolls, Drill-Teile, Dye, Skin, Pet-Item und die Summe. Zaubertisch-Stufen, die niemand handelt,
  zählen 0; nicht gezählt werden Reforge-Gebühr, Kat-Upgrades und Pet-XP.
- **Container value** (an; `features/prices/ContainerValue`): Gesamtwert und teuerste Items links neben Truhen, Backpacks, Ender
  Chest, Accessory Bag, Wardrobe usw. Eine Schätzung.
- **Look up price** (Taste, Standard B): über einem Item `/bz <Name>` bzw. `/ahs <Name>`, ein Befehl pro Tastendruck.
- **Scroll long tooltips** (an; `features/inventory/TooltipScroll`): zu hohe Tooltips beginnen oben und scrollen mit dem Mausrad.
  Neuer Mixin `TooltipPositionMixin` (rein optisch, ändert nur die Y-Position).
- **Obtained date** (aus): Datum, an dem du das Item bekommen hast. **Inventory full alert** (aus): Banner mit Ping.
- **Netzwerk:** dieselben zwei öffentlichen Listen wie bei Croesus (`skyblock/bazaar`, `skyblock/auctions`), ohne API-Key und ohne
  Daten über dich, nur auf SkyBlock und nur, während Preise angezeigt werden: Bazaar höchstens jede Minute, Auktionshaus (ca. 50 MB)
  höchstens alle 10 Minuten und abschaltbar („Item prices: lowest BIN“). `LivePrices` liegt jetzt in `features/prices/`.
- Daten: `item-prices.json`, neu erzeugen mit `tools/build-item-prices.py` (NEU-REPO + Hypixels Item-Liste).

## Dungeon-Update vom 22.12.2026 (eigene Wünsche, nicht im Original)

- **Blood Door ESP** (Dungeons, an): Die Blood-Tür hat eine eigene Farbe (`Blood Door ESP Color`), einen dicken Rahmen,
  ein Schild mit Entfernung und ist unabhängig von „Wither Door Highlight“ immer sichtbar. Mit Blood-Key wird sie
  grün und bekommt eine Linie. Die Position kommt notfalls von der Dungeon-Karte, solange der Chunk nicht geladen ist.
  Wither- und Blood-Keys werden getrennt gezählt (Original: ein gemeinsamer Zähler).
- **Dungeon-Karte, Textfarben:** nicht gecleared = dunkel (`Uncleared room text`), gecleared = weiß, alle Secrets = grün,
  fehlgeschlagen = rot, noch nicht geöffnete Räume = grau wie bisher.
- **Dungeon-Karte, Spielerköpfe:** alle lebenden Mitspieler, auch außerhalb der Render-Distanz (Position und Blickrichtung
  von der Vanilla-Karte). Hypixel schreibt keine Namen an die Marker; zugeordnet wird wie im Original nach der Reihenfolge
  der Tab-Liste, geprüft an den geladenen Spielern. Zwei weit entfernte Spieler können dabei vertauscht sein.
- **Spirit Leap map** (Dungeons, an): die Karte neben dem Leap-Menü; ein Klick auf einen Kopf klickt den Slot dieses
  Spielers (ein normaler Klick). Im Bossraum gibt es keine Karte.
- **Simon Says:** Lampen und Knöpfe kommen jetzt aus den Block-Paketen (wie im Original) statt aus einer Abfrage pro Tick.
  Die Anzeige nutzt `SimonSaysSolver` und versteht den von Hand geklickten Skip (Regeln nach Odin). Eigene
  Klicks zählen sofort. „Automatic Simon Says“ läuft weiter über den 1:1-Zustand des Originals.
- **Terminals ohne Wartezeit:** Klick-Vorhersage wie im Original (ein geklickter Slot ist sofort erledigt, der nächste
  sofort klickbar; ohne Antwort nach 500 ms zurückgesetzt), Neuberechnung direkt beim Slot-Paket. Behoben: In der eigenen
  Terminal-GUI schickte Vanilla beim Loslassen der Maus einen zweiten Klick auf einen verdeckten Slot (Rubix).
- **Terminal locations:** alle offenen Terminals, Devices und Hebel des aktuellen Goldor-Abschnitts auf jede Entfernung,
  nicht mehr nur Armor-Stands in der Nähe. Grenze: Erledigt jemand außer Sicht ein Terminal, bleibt es markiert, bis du in
  die Nähe kommst oder alle dieser Art fertig sind (die Chatzeile nennt nicht, welches es war).
- **Sharp Shooter (Device 4):** schon getroffene Blöcke blau, der aktuelle grün.
- **Croesus** (Dungeons, an; `features/dungeons/CroesusHelper`): Läufe ohne geöffnete Chest grün, eine geöffnet = gold, fertig =
  dunkel. In der Chest-Auswahl und in einer Belohnungs-Chest steht links Wert, Kosten und Gewinn; beste Chest grün,
  zweitbeste gelb. Items ohne Preis zeigen „?“ und zählen als 0.
- **Croesus: live prices** (Dungeons, an; `features/prices/LivePrices`): aktuelle Preise von `api.hypixel.net`, ohne
  API-Key und ohne Daten über dich. Bazaar (Sofortverkauf, ca. 0,5 MB) höchstens jede Minute, solange ein Croesus-Menü
  offen ist; Auktionshaus (niedrigster BIN, ca. 50 MB) nur, wenn eine Chest ein Item enthält, das es nicht im Bazaar gibt,
  höchstens alle 10 Minuten. Uhrzeiten stehen unten im Fenster. „~“ vor einem Preis = mitgelieferter Stand
  (`dungeons/prices.json`, `tools/build-prices.py`), weil noch geladen wird oder gerade niemand das Item verkauft.
  Auktionen werden über den Item-Namen zugeordnet, nicht über die gepackten Item-Daten.
- **Key doors: until walked through** (Dungeons, an): alle Wither-Türen, die Fairy-Tür und die Blood-Tür bleiben markiert,
  auch wenn sie schon offen sind (dann blau), bis du selbst auf beiden Seiten warst. Türen, die Mitspieler öffnen, bevor
  du in der Nähe bist, kommen von der Dungeon-Karte. Ist nicht bekannt, welche Tür des Fairy-Raums die Key-Tür war,
  sind alle seine Türen markiert, bis du durch eine durch bist. Aus = Verhalten wie im Original.
- **Score HUD: Paul bonus** (Dungeons, aus): +10 Score für Pauls Perk EZPZ, von Hand einschalten, solange Paul Mayor ist.
- **Chat Tabs** wechseln nur noch per Mausklick; Pfeiltasten und Tab bleiben beim Eingabefeld (`ThemedButton.mouseOnly`).
- **Profile Viewer neu gestaltet** (`ProfileViewerScreen`): Kopfzeile mit Profilen, Tabs mit Icons, Karten. Overview mit
  drehbarem Spielermodell, Rüstung und Equipment; Backpacks mit eigenem Icon und Nummer; Slots und Pets in
  Seltenheitsfarbe, Mausrad blättert; Fortschritt bis zum nächsten Slayer-Level; Secrets pro Run. Passt sich der Fenstergröße an.
- **Welt-Texte:** Farbcodes werden angewendet statt als „§6“ angezeigt.
- `ClientPacketListenerMixin` liest zusätzlich (nur lesend, am Ende) Slot- und Inhalts-Pakete für den Terminal-Solver.

### Auf Hypixel zu testen
Im Test-Client nachgestellt (Menüs, Klicks mit Verzögerung, Block-Updates, Chatzeilen), aber noch nicht auf Hypixel geprüft:
SS-Skip mit echtem Timing, Reihenfolge der Köpfe, Terminals mit echtem Ping, Titel und Lore der Croesus-Menüs, Device 4.
