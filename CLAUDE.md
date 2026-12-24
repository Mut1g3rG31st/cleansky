# CleanSky – Übergabe aus dem claude.ai-Chat

Antworte dem Nutzer auf **Deutsch**. Er testet mit `./gradlew runClient` in einem Fabric-26.2-Projekt
(Java 25) und will Features **so originalgetreu wie möglich** nachgebaut haben.

## Worum es geht
Der Nutzer hat die Hypixel-SkyBlock-Mod **JynReimagined 8.0.1 (mc26.2)** heruntergeladen und
dekompiliert. Darin steckt ein **Account-Stealer** (Session-Token + Launcher-`accounts.json`
werden an `http://35.225.129.77:6969` geschickt). CleanSky ist ein **von Grund auf neu geschriebener**
Nachbau der echten Features. Das dekompilierte Original dient nur als Nachschlagewerk für
26.2-Klassennamen, Slots, Regexe und Zahlenwerte.

Referenz: die ZIP `JynReimagined-mc26.2.jar_Decompiler.com.zip` des Nutzers. Am besten in einen
eigenen Ordner außerhalb des Projekts entpacken und nur lesen (Code ist Kotlin-dekompiliert;
`$`-Dateien sind Compiler-Hilfsklassen).

### Niemals übernehmen (Stealer-Code)
`jooon/util/OverlayScreen.java`, `features/slayers/LocationHelper.java`,
`features/farming/BazaarHelper.java`, `features/minions/MinionType.java`,
`features/other/PetMenu.java`. Erkennungsmerkmale: Methodennamen wie `aAaAaAaAaA`,
XOR-kodierte Integer-Arrays, `getSessionId` per Reflection, Port 6969.

## Projektregeln (vom Nutzer abgesegnet)
- **Kein Netzwerkcode**, keine Reflection, kein Prozessstart. Dateizugriff nur in `Config.java` (plus Lesen eigener
  JAR-Ressourcen per `getResourceAsStream`).
  **Einzige Ausnahme (vom Nutzer am 20.12.2026 genehmigt, „1b“, nur für den Profile Viewer):** `net/HypixelApi.java`
  darf GET-Anfragen an genau `api.hypixel.net` (eigener API-Key im Header `API-Key`) und `api.mojang.com` (Name → UUID)
  schicken – nur wenn der Nutzer `/pv` tippt. **Zweite Ausnahme (vom Nutzer am 22.12.2026 verlangt, nur für Croesus-Preise):**
  dieselbe Datei darf die öffentlichen Listen `skyblock/bazaar` und `skyblock/auctions` von `api.hypixel.net` laden, ohne
  API-Key und ohne Nutzerdaten, nur bei offenem Croesus-Menü (`features/prices/LivePrices`).
  **Erweitert (Nutzerwunsch vom 23.12.2026, Item-Preise):** dieselben zwei Listen auch, während auf SkyBlock Item-Preise
  (`features/prices/ItemPrices`, `ContainerValue`) angezeigt werden; gleiche Zeitgrenzen (Bazaar 1 min, AH 10 min). Für alles gilt: Nie Session/Token/Account-/Launcher-Dateien, keine anderen Hosts,
  kein weiterer Netzwerkcode woanders.
- **Fallen in 26.2:** `static final`-Felder mit Lambdas, die auf später deklarierte Felder zugreifen →
  „Unzulässige Vorwärtsreferenz“. Solche Felder vor dem Lambda deklarieren.
- **Mixins sind erlaubt** (auch dort, wo das Original sie nutzt, um originalgetreuer zu sein), aber
  **nie schädlich**: kein Senden von Daten, kein Zugriff auf Session/Token/Account-Dateien, nichts, was
  das Sicherheits-Audit verletzt. Aktuell fünfunddreißig (dazu `mixin/HumanoidModelEmoteMixin` – rein optisch, Emotes, `mixin/PlayerTabOverlayAccessor` – liest nur den Text unter der Tab-Liste, `mixin/LivingEntityRendererModelMixin` + `mixin/AvatarRendererSpinMixin` – rein optisch, 3D-Modell und Spin fürs eigene Modell, Model Swap für andere, `mixin/PlayerInfoSkinMixin` – rein optisch, eigener Skin aus Datei, `mixin/LevelChunkMixin` – liest nur echte Block-Änderungen für Simon Says, `mixin/GameRendererBobMixin`, `mixin/TooltipPositionMixin`, `mixin/MouseHandlerTurnMixin` – addiert nur die eigene Drehung des PlayerController zur Mausbewegung, wie Original `MouseHandlerSyntheticTurnMixin`, `mixin/ChatComponentAccessor`, `mixin/CameraZoomMixin`, `mixin/HideArmorMixin`, `mixin/HideHeadItemMixin`, `mixin/ChatComponentMixin`, `mixin/ScreenEffectRendererMixin`, `mixin/FogRendererMixin`, `mixin/WeatherEffectRendererMixin`, `mixin/ItemInHandRendererMixin`, `mixin/LivingEntitySwingMixin`, alle rein optisch): `mixin/AbstractContainerScreenMixin` (zeichnet pro Slot Seltenheit/Zahlen/Suche/Leap-Klassen/Slot-Bind-Marken, blockiert eigene Klicks auf gesperrte Slots und falsche Terminal-Slots, macht Shift-Klick auf gebundenen Slot zum Hotbar-Tausch, blendet Vanilla-Tooltips über der Terminal-GUI aus), `mixin/LocalPlayerDropMixin` (Q-Drop bei gesperrtem Slot aus), `mixin/EffectsInInventoryMixin` (rein optisch: Effektliste im Inventar aus), `mixin/ParticleEngineMixin` (rein optisch: Partikel-Filter), `mixin/AvatarRendererScaleMixin` (rein optisch: skaliert nur das eigene Spielermodell), `mixin/LocalPlayerPickMixin` (engt nur den Filter des eigenen Fadenkreuz-Picks ein, Slayer Focus), `mixin/EntityRendererMixin` (rein optisch: blendet Mobs für Slayer Focus aus), `mixin/WaterBoardClockMixin` (liest nur die Ping-ID für Water-Board-Timer und `util/ServerTicks`, z. B. Fire Freeze/Terracotta), `mixin/ClientPacketListenerMixin` (nur lesend: Sound → Wither Shield/Secret Waypoints/Dance Room; Slot- und Zeit-Pakete → Melody; Teleport-Paket → Teleport Maze; Block-/Abschnitts-Update-Pakete → `util/BlockUpdates`, z. B. Mastery),
  `mixin/SoundManagerMixin` (lesen nur Sound-ID/Lautstärke/Tonhöhe) und sechs rein optische `Skyblock*Mixin`
  für den Skyblock Pack Disabler (der Paket-Mixin liest nur URL/ID, bricht nichts ab, antwortet nicht).
  Neue Mixins im README benennen.
- Eigene Wünsche des Nutzers, die das Original nicht hat, sind erlaubt, wenn er sie verlangt; dann im
  Javadoc und README als „nicht im Original“ kennzeichnen (z. B. `features/dungeons/SecretChestCloser`, `features/events/AutoGiftOpener`).
- Alles, was mehr als einen 1:1-Klick-Ersatz automatisiert, bekommt im GUI das
  **UAYOR-Badge**: `risky = true` im `Settings.register(...)`-Aufruf.
- Keine Features erfinden, die das Original nicht hat. Wo vereinfacht wird, das im Javadoc
  und README offen benennen.
- Nach jeder Änderung Sicherheits-Audit laufen lassen (muss 0 ergeben): `./tools/audit.sh`
  (das alte grep über ganz `src`, nur `net/HypixelApi.java` ausgenommen; diese Datei wird extra auf
  Session/Token/Reflection/Prozess-Code und auf andere Hosts als api.hypixel.net/api.mojang.com geprüft;
  `Base64` nur als Decoder in `features/pv/ItemData.java` für die Item-Daten des PV, nie ein Encoder).
- Daten aus fremden Repos nur mit passender Lizenz bündeln (NEU, SkyHanni: MIT → Hinweis in
  `assets/cleansky/THIRD_PARTY_DATA.md`). Skytils-Daten sind AGPL → nicht übernehmen.

## Architektur
- `CleanSkyClient` – Einstiegspunkt, ruft alle `init()` auf.
- `Config` – JSON in `.minecraft/config/cleansky.json`. `Settings` – Registry, aus der sich das
  GUI (`gui/CleanSkyScreen`, Kategorien links) selbst baut. Neues Feature = Config-Feld + `register(...)`.
- `gui/ThemedButton` + `gui/Theme` – eigener Button-Look (kein Vanilla-Button).
- `dojo/PlayerController` – vereinfachter Ersatz für das 7.726-Zeilen-`PlayerControllerUtil` des
  Originals: `feature(name, enabled, priority)`, `capture/cancel`, `rotateTo`, `pressUse`,
  `setKeyDown`, `selectHotbar`, `attack`.
- `dojo/PathFinder` (A* über Blöcke, `Ground` = Bodenhöhen) + `dojo/PathWalker` (`steer(...)` sagt nur, wohin und ob springen) +
  `dojo/SimpleNavigator` (drückt die Tasten, optionaler Kantenschutz); ersetzen das Pathfinding-Paket des Originals. Neue Features, die
  irgendwohin laufen, nehmen `SimpleNavigator.walkToward`. `features/AutoWalk` = `/cs walk`.
- `features/ModelSpin` – darf nur `AvatarRenderState` ändern, nie den echten Spieler (Nutzer: „NUR CLIENTSIDE“). `features/GlbModel`/`BedrockModel` + `ModelParts` – 3D-Modelle.
- `features/CustomSkin` + `gui/SkinScreen` – eigener Skin nur lokal; Dateien nur über `Config.skins/readSkin/addSkin` (`config/cleansky-skins`).
- `features/dojo/AutoDojo` – Challenge-Erkennung (Scoreboard „Dojo Arena“, Chat „Test of … OBJECTIVES“) + HUD.
- `render/WorldRender` + `render/Esp` + `render/CleanSkyRenderTypes` – Welt-Overlays (ESP). Fabric 26.2
  hat kein `WorldRenderEvents` mehr; wir nutzen `LevelRenderEvents.END_MAIN` und
  `submitNodeCollector().submitCustomGeometry(...)`. Die nötigen privaten Teile von
  `RenderPipelines`/`RenderType.create` sind über die transitiven Access Wideners der Fabric API öffentlich.
- `gui/CleanSkyScreen` kennt `Settings.Toggle/IntValue/Action/Text` und hat eine Suchleiste über alle Kategorien (wie SkyHanni). Seit 24.12.2026 eine einzige Seite zum Scrollen (Nutzerwunsch: keine Untermenüs); neue Kategorien dort in `GROUPS` eintragen. `PlayerController.useItem()` = ein Rechtsklick.
- `util/ScoreboardUtil.inSkyblock()` / `getSidebarTitle()`, `util/ClickCadence` (Klicktakt wie Original).
- HUDs verschiebbar über `gui/MovableHud` + `gui/HudEditorScreen` (`/cs huds`, GUI → Settings). Neue HUDs mit `MovableHud.register(id, name, rect, element)` statt direkt `HudElementRegistry` anmelden (eigene, einfachere Version des Original-`MovableOverlayScreen`).
- SkyblockPack (18.12.2026, Nutzer: „reinmachen“): ohne den HTTP-Download-Cache des Originals umgesetzt, Audit bleibt 0.
- `util/DungeonState` – `inBoss()` und Mitspieler aus der Tab-Liste (leichter Ersatz für die Dungeon-Karte des Originals).
- `util/AutomationPauseHud` – Pause per echter Schleichtaste + Panel (Rift, später Fishing). Physische Taste: `InputConstants.getKey(key.saveString())` + GLFW, keine Reflection.
- `render/WorldText` – Welt-Text über `LevelRenderEvents.COLLECT_SUBMITS` + `submitNodeCollector().order(1).submitText(...)` (vom Compiler bestätigt).
- Skin-Erkennung ohne Base-64-Code: Muster vorab berechnen (siehe BloodCampHelper, `blood-camp-skin-patterns.json`).
- `util/PhysicalKeys.sneak()` – echte Schleichtaste auch in offenen Screens (GLFW, keine Reflection).
- `gui/MovableHud.scale(id)` – HUD-Größe per Mausrad im HUD-Editor (`Config.hudScales`).
- `util/Island.current()` – aktuelle Insel aus der Tab-Liste.
- Gebündelte Daten (neu erzeugen mit `tools/convert-skyblock-items.py` + `tools/build-repo-data.py`): `skyblock-items.json`, `npcs.json`, `leveling.json`, `crimson/*.json`.
- `util/TabList` – Tab-Liste als bereinigte Zeilen (`lines()`, `find(Pattern)`).
- `util/ScoreboardUtil.inDungeon()` – „The Catacombs“ in der Sidebar (wie Original `Utils.inDungeon`).
- `PlayerController.rotateTo` dreht seit Milestone 27 wie das Original pro Bild über `MouseHandlerTurnMixin` (Antwortzeit/Speed/Toleranz zählen jetzt wirklich; Grenzen wie Original). Neue Automatiken: Werte aus dem Original übernehmen.
- `util/BlockUpdates.register((pos, state) -> ...)` – Block-Update-Pakete (nur lesend).
- Sidebar-/Tab-Zeilen sind 50 ms gecacht und unveränderlich (`List.copyOf`).
- `reforges.json` neu erzeugen mit `tools/build-reforges.py` (braucht nur `constants/` des NEU-REPO).

## Bestätigte 26.2-API (aus Original oder vom Compiler des Nutzers)
- Rendering heißt `extract*`: `Screen.extractRenderState/extractBackground`,
  `AbstractButton.extractContents(GuiGraphicsExtractor,int,int,float)`, `onPress(InputWithModifiers)`.
- `GuiGraphicsExtractor.fill(x1,y1,x2,y2,argb)`, `.text(font, str, x, y, color)`.
- `mc.gui.screen()` / `mc.gui.setScreen(...)`, `mc.gameMode.handleContainerInput(id, slot, 0, ContainerInput.PICKUP, player)`.
- Farbblöcke: `Blocks.WOOL.yellow()`, `Items.DYED_TERRACOTTA.red()`, `Items.STAINED_GLASS.red()`, `Items.DYE.gray()`.
- `mc.options.hideGui` **existiert nicht**. `SoundInstance.getSound()` liefert `Sound`, nicht `SoundEvent`.
- HUD: `HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath("cleansky", ...), (ctx, delta) -> ...)`.

## Build-Stand (18.12.2026)
`./gradlew build` läuft fehlerfrei (Milestone 26). Milestone 16 lief im Singleplayer per `runClient`. Damit vom Compiler bestätigt:
`SoundEvents.GENERIC_EXPLODE.value().location()`, `mc.gameMode.attack(mc.player, target)`,
`KeyMapping.setDown`, `player.setYRot/setXRot`, `Screens.getWidgets`, `ScreenEvents.afterTick`,
`ClientReceiveMessageEvents.CHAT`-Lambda (5 Parameter).
Zur Laufzeit bestätigt (18.12.2026): `runClient` startet mit allen acht Mixins; Custom Mob ESP rendert im Singleplayer (Render-Grundlage `render/` bestätigt). Auf Hypixel testet der Nutzer erst gesammelt am Ende.

Referenz entpackt (schreibgeschützt) unter `~/Dokumente/jyn-referenz/` (Quelle:
`~/Downloads/JynReimagined-mc26.2.jar_Decompiler.com.zip`).

Vor jedem neuen Feature: `./gradlew build` + Sicherheits-Audit.

## Stand
**24.12.2026 (2):** 17 weitere Ideen plus die offenen auf einmal (README „Tracker, Waypoints, Geldlisten und mehr“). Bausteine für Neues: `features/Extras` (Speicher `config/cleansky-extras.json`, nach Änderungen `Extras.changed()`), `render/Markers` (Boxen mit Name und Entfernung), `gui/ListScreen` (Listen hinter `/cs`-Befehlen), `util/SkyblockTime`, `prices/Stock` (bekannter Besitz). Daten: `tools/build-collect-data.py`. Offen: Water-Board-Übungsarena.

**24.12.2026:** Dojo-Testarenen, `/cs practice`, Menü auf einer Seite, `features/diana|mining|garden` (README „Menü auf einer Seite …“).

**23.12.2026 (4):** Release v0.9.0 auf GitHub (privat). Danach Skins & Camo (`features/camo/`), Timer, Run-Statistik, Profile, Arme setzen (README „Skins & Camo und Extras“). Eigene Dateien `config/cleansky-runs.json`. Neue Menü-Kategorien, die nur Optik sind, in `Profiles.SHARED` eintragen. `NewFood :D/` nie committen.

**23.12.2026 (3):** eigener Wegfinder, Auto Walk, Custom Skins (README „Pathfinding und Custom Skins“).

**23.12.2026 (2):** `util/Ping` (schickt das Vanilla-Ping-Paket an den aktuellen Server, nur solange der Ping gebraucht wird), `TerminalGui.View` (gemeinsam für echte Terminals und Simulator; GUI und Block wrong clicks unabhängig vom Solver), Drop-Coins, `StorageSearch` (`Config.loadStorage/saveStorage`), `FlipScreen`, `ItemProtection`, `ItemDetails`, `EtherwarpPreview`, `SpringBoots`, `LeapMenu` (Bossräume). Simon-Says-Anzeige über `BlockUpdates.registerChange` (echte Änderungen, `LevelChunkMixin`), Automatik weiter über Pakete. Storm-Säulen-Timer auf Nutzerwunsch wieder entfernt. Offen/optional: Timer-HUD, Garden-HUD.

**23.12.2026:** No Hurt Cam / No View Bobbing, Item-Preise mit Rohkosten und Enchants, Slot-Locking in allen Menüs (`Config.lockedMenuSlots`), Container value, Tooltip-Scroll (README „Item-Preise, Slot-Locking überall und mehr“). `item-prices.json` neu erzeugen mit `tools/build-item-prices.py`.

**22.12.2026 (aus einer anderen Session, Details im README „Dungeon-Update vom 22.12.2026“):** Blood Door ESP, Karten-Textfarben, Köpfe aller Mitspieler, Leap-Karte (`DungeonMap.draw` wird von HUD und `LeapOverlay` benutzt), `SimonSaysSolver` (Anzeige; `SimonSaysState` nur noch für die Automatik), Terminal-Klickvorhersage (`TerminalSolver.onServerSlots/predict`), Goldor-Abschnitte in `F7Devices`, `CroesusHelper` mit Live-Preisen (`LivePrices`, gebündelter Stand aus `tools/build-prices.py` nur als Rückfall), Back-Knopf nur in den Gruppen. Danach: `keyDoorsUntilPassed` (`WitherDoorHighlight.marked` + `DungeonMap.keyDoors`), Paul-Schalter im Score, PV neu gestaltet (Karten, `PlayerSkinWidget`), Chat-Tabs nur per Maus. `TabList.rows()` liefert Zeile + `PlayerInfo`.

Milestone 27 (Rotation 1:1 wie Original, Mastery-Timing wie Original, Carnival/Jax/Fishing-Drehwerte aus dem Original, Sidebar/Tab-Cache; eigene Wünsche: RunSplits, DropTracker, ReforgeInfo, TeammateHighlight, PartyInviteAlert, ChatTabs über `ChatComponent.setVisibleMessageFilter`); davor Milestone 26 (`features/dojo/AutomaticSwiftness`, vereinfacht; danach eigener Wunsch `features/events/AutoGiftOpener`; Checkliste abgeschlossen, AutoVisitor weggelassen – Nutzer verzichtet am 18.12.2026); davor Milestone 25 (Carnival: `features/carnival/` mit Zombie Shootout, Carnival Fishing, Fruit Digging, Spiele annehmen, Carnival-HUD; `features/AutoJax`, `features/events/BeachBaller`; offen: AutomaticSwiftness, AutoVisitor); davor Milestone 24 (Fishing: `features/fishing/` AutoFishing + FishingCycle 1:1, StridersurferMacro; damit alle offenen Features umgesetzt, als Nächstes die zurückgestellten); davor Milestone 23 (FastJoin, DBDisplay, SimonSays, AutoGFS, Terminal-Solver in `features/dungeons/terminals/`; AutoSell (Dungeon), TerminalSimulator (`/cs terminalsim`); AutomaticIceFill, DungeonMap (`features/dungeons/map/`); davor M22 Puzzle-Solver in `features/dungeons/puzzles/`, Raumerkennung `util/DungeonRooms`; offen: AutomaticIceFill; davor M21 Melody, DRSv2 = `features/rift/DanceRoomSolver`, RiftAutomationHud; davor M20 ESP-Block: JerryESP, DungeonESP, WitherDoorHighlight, SecretWaypoints, BloodCampHelper; davor M19 Slayer & Kampf, M18: Sonstiges, Year-500-Events, SkyblockPack, Custom Mob ESP, Render-Grundlage `render/`). Die vollständige Paritäts-Checkliste aller 83 Original-Features steht in `README.md`.
Ehemals **zurückgestellt** (inzwischen erledigt bzw. AutoVisitor weggelassen): AutoVisitor (Original hat keine Handelslogik; Nutzer will
sie später selbst entworfen haben), AutomaticSwiftness (Parkour, zu unpräzise ohne Original-Pathfinding),
Carnival/Jax/Beach Baller. Größte offene Blöcke: Dungeons und Fishing.
