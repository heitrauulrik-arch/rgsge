# Chunk Finder & Activity Inspector – Einbau in den Obsidian Client

Ziel: Minecraft Java 1.21.11 · Fabric Loader · Fabric API · **Yarn-Mappings**

## 1. Dateien kopieren

| Aus diesem Paket | In dein Repo |
|---|---|
| `src/main/java/dev/obsidian/client/basefinder/` | `src/main/java/dev/obsidian/client/basefinder/` |
| `src/main/resources/obsidian-basefinder.mixins.json` | `src/main/resources/` |

Wenn dein Client ein anderes Basis-Paket nutzt, kannst du `dev.obsidian.client` überall ersetzen. Passe dann auch `"package"` in der Mixin-JSON an.

## 2. fabric.mod.json

```json
"mixins": [
  "deine-bisherige.mixins.json",
  "obsidian-basefinder.mixins.json"
]
```

## 3. Starten

In deinem `ClientModInitializer`:

```java
@Override
public void onInitializeClient() {
    // … dein bisheriger Code …
    dev.obsidian.client.basefinder.mc.BaseFinder.init();
}
```

## 4. Alte Module ersetzen

Entferne die alte Logik von Chunk Finder und Activity Inspector (oder schalte sie ab), sonst kommt jede Meldung doppelt.

Die Kacheln in deiner GUI verbindest du so:

```java
var cf = BaseFinderSettings.chunkFinder();        // List<Setting>
var ai = BaseFinderSettings.activityInspector();

for (var s : cf) {
    if (s instanceof BaseFinderSettings.Toggle t)  { /* ovaler Schalter: t.get(), t.toggle() */ }
    if (s instanceof BaseFinderSettings.Slider sl) { /* Regler: sl.min(), sl.max(), sl.get(), sl.set() */ }
}
```

Jede Änderung wird sofort geprüft, gespeichert und übernommen.

## 5. Rendering an dein Block ESP hängen

Dein Block-ESP-Renderer zeichnet schon Boxen durch Wände. Dort einfügen:

```java
BaseFinderRenderData.collect(box ->
    deineBoxZeichnen(matrices, box.minX(), box.minY(), box.minZ(),
                     box.maxX(), box.maxY(), box.maxZ(), box.argb(), box.filled()));
```

- Auffällige Chunks: türkise Fläche (`filled = true`) und Rahmen, auf Spielerhöhe
- Schächte: oranger Rahmen um den ganzen Schacht

## 6. Server freigeben

Beim ersten Start entsteht `config/obsidian/basefinder.json`. Trag dort die Adresse deines Servers ein:

```json
"allowedServers": ["localhost", "127.0.0.1", "dein.server.de"]
```

Singleplayer ist immer freigegeben. Auf anderen Servern bleiben beide Module aus.

## 7. Testen ohne Minecraft

```bash
javac -encoding UTF-8 -d out $(find src/main/java/dev/obsidian/client/basefinder/analysis -name '*.java') devtools/AnalysisSelfTest.java
java -cp out AnalysisSelfTest
```

Erwartet: `35 bestanden, 0 fehlgeschlagen`.

## Bekannte Grenzen

- Ein Schacht, der durch Sand oder Kies führt, hat dort Lücken (fallende Blöcke werden bewusst ignoriert). Eine Schicht Lücke wird toleriert.
- Gemeldet wird nur, was dein Client live mitbekommt. Schächte, die gegraben wurden, als der Chunk nicht geladen war, tauchen nicht auf (gewollt: nur frische Gänge).
- Der Minecraft-Teil ist gegen die geprüften 1.21.11-Signaturen kompiliert, aber nicht im echten Spiel gebaut. Die erste echte Prüfung ist dein GitHub-Actions-Build.
