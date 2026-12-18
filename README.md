# CleanSky (Milestone 1)

Kleine, selbst geschriebene Hypixel-SkyBlock-QoL-Mod für Fabric / Minecraft 26.2.
Reines Java, **keine Mixins, keine Netzwerkzugriffe, keine Dateizugriffe außer der eigenen Config**.

## Features
| Feature | Bedienung |
|---|---|
| Fullbright | `/cs fullbright` (Nachtsicht-Effekt, unsichtbar) |
| Ping | `/cs ping` (Latenz laut Tab-Liste) |
| Pet-Tasten | Im Pets-Menü Tasten `1`-`9` klicken Pet-Slots · `/cs pets` an/aus |
| Wardrobe-Tasten | Tasten unter *Optionen > Steuerung > CleanSky* belegen · sendet `/wardrobe`, klickt den Slot, schließt das Menü · `/cs wardrobe` an/aus · `/cs delay <ticks>` |

Config: `.minecraft/config/cleansky.json`

## Einrichten (empfohlen)
1. Kopiere dein funktionierendes 26.2-Fabric-Testprojekt.
2. Ersetze dessen `src/` durch den `src/`-Ordner hier (oder füge `dev/cleansky` und die Resources hinzu).
3. Passe in `fabric.mod.json` nichts an; in deinem `build.gradle` höchstens `archivesName`.
4. `./gradlew build` → JAR liegt in `build/libs/` (die ohne `-sources`).

`build.gradle` / `gradle.properties` in diesem Ordner sind nur eine Vorlage, falls du kein Testprojekt hast.

## Nicht geprüft (bitte beachten)
- Der Code wurde **nicht kompiliert**. Alle Klassennamen stammen aus der 26.2-API, wie sie die Referenz-Mod benutzt.
  Falls der Compiler etwas bemängelt: Fehlermeldung kopieren und an Claude schicken, dann wird es korrigiert.
- Pet-Slot-Layout: Taste N klickt Menü-Slot 9+N (wie im Original). Falls 8/9 nichts bewirken,
  `FIRST_SLOT`/Mapping in `PetKeybinds.java` anpassen.
- Wardrobe nutzt Slots 36-44 (Seite 1).

## Hinweis
Das Klicken von Menüs per Tastendruck ist Automatisierung. Ob Hypixel das in deinem Fall duldet, hängt von deren
aktuellen Regeln ab – das Risiko trägst du.
