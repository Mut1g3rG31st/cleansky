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
- **Kein Netzwerkcode**, keine Reflection, kein Prozessstart. Dateizugriff nur in `Config.java`.
- **Mixins nur minimal** und nur, wo kein Fabric-Event reicht. Aktuell genau zwei:
  `mixin/ClientPacketListenerMixin` und `mixin/SoundManagerMixin` (lesen nur Sound-ID/Lautstärke/Tonhöhe).
- Alles, was mehr als einen 1:1-Klick-Ersatz automatisiert, bekommt im GUI das
  **UAYOR-Badge**: `risky = true` im `Settings.register(...)`-Aufruf.
- Keine Features erfinden, die das Original nicht hat. Wo vereinfacht wird, das im Javadoc
  und README offen benennen.
- Nach jeder Änderung Sicherheits-Audit laufen lassen (muss 0 ergeben):
  ```bash
  grep -rnEi 'java\.net|HttpURLConnection|Socket|ProcessBuilder|Runtime\.|Class\.forName|ClassLoader|\.reflect\.|getAccessToken|getSessionId|Base64|webhook|\.exec\(' src | wc -l
  ```

## Architektur
- `CleanSkyClient` – Einstiegspunkt, ruft alle `init()` auf.
- `Config` – JSON in `.minecraft/config/cleansky.json`. `Settings` – Registry, aus der sich das
  GUI (`gui/CleanSkyScreen`, Kategorien links) selbst baut. Neues Feature = Config-Feld + `register(...)`.
- `gui/ThemedButton` + `gui/Theme` – eigener Button-Look (kein Vanilla-Button).
- `dojo/PlayerController` – vereinfachter Ersatz für das 7.726-Zeilen-`PlayerControllerUtil` des
  Originals: `feature(name, enabled, priority)`, `capture/cancel`, `rotateTo`, `pressUse`,
  `setKeyDown`, `selectHotbar`, `attack`.
- `dojo/SimpleNavigator` – Geradeaus-Laufen mit Sprung bei Stillstand und optionalem Kantenschutz;
  ersetzt das Pathfinding-Paket des Originals.
- `features/dojo/AutoDojo` – Challenge-Erkennung (Scoreboard „Dojo Arena“, Chat „Test of … OBJECTIVES“) + HUD.

## Bestätigte 26.2-API (aus Original oder vom Compiler des Nutzers)
- Rendering heißt `extract*`: `Screen.extractRenderState/extractBackground`,
  `AbstractButton.extractContents(GuiGraphicsExtractor,int,int,float)`, `onPress(InputWithModifiers)`.
- `GuiGraphicsExtractor.fill(x1,y1,x2,y2,argb)`, `.text(font, str, x, y, color)`.
- `mc.gui.screen()` / `mc.gui.setScreen(...)`, `mc.gameMode.handleContainerInput(id, slot, 0, ContainerInput.PICKUP, player)`.
- Farbblöcke: `Blocks.WOOL.yellow()`, `Items.DYED_TERRACOTTA.red()`, `Items.STAINED_GLASS.red()`, `Items.DYE.gray()`.
- `mc.options.hideGui` **existiert nicht**. `SoundInstance.getSound()` liefert `Sound`, nicht `SoundEvent`.
- HUD: `HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath("cleansky", ...), (ctx, delta) -> ...)`.

## Noch nicht vom Compiler bestätigt (zuerst prüfen!)
Der Nutzer hat seit Milestone 12 keinen erfolgreichen Build gemeldet. Verdächtig:
- `SoundManagerMixin`: `SoundEvents.GENERIC_EXPLODE.value().location()`
- `PlayerController.attack`: `mc.gameMode.attack(mc.player, target)`
- `KeyMapping.setDown`, `player.setYRot/setXRot`, `Screens.getWidgets`, `ScreenEvents.afterTick`
- `ClientReceiveMessageEvents.CHAT`-Lambda (5 Parameter) in `JerryAlert`

**Erster Schritt:** `./gradlew build` ausführen und alle Compilerfehler beheben, bevor neue Features kommen.

## Stand
Milestone 16. Die vollständige Paritäts-Checkliste aller 83 Original-Features steht in `README.md`.
Auf Wunsch des Nutzers **zurückgestellt**: AutoVisitor (Original hat keine Handelslogik; Nutzer will
sie später selbst entworfen haben), AutomaticSwiftness (Parkour, zu unpräzise ohne Original-Pathfinding),
Carnival/Jax/Beach Baller. Größte offene Blöcke: Dungeons und Fishing.
