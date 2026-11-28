package dev.obsidian.client.basefinder.mc.settings;

import dev.obsidian.client.basefinder.mc.BaseFinder;
import dev.obsidian.client.basefinder.mc.BaseFinderConfig;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Beschreibung aller Einstellungen für deine Kachel-GUI. Jede Zeile kennt Name, Typ, Grenzen,
 * Lesen und Schreiben – deine Detailseite kann daraus Schalter und Regler bauen.
 * Nach jeder Änderung wird automatisch geprüft, gespeichert und übernommen.
 */
public final class BaseFinderSettings {

    public sealed interface Setting permits Toggle, Slider {
        String name();
        String description();
    }

    public record Toggle(String name, String description, Supplier<Boolean> get, Consumer<Boolean> set) implements Setting {
        public void toggle() { set.accept(!get.get()); }
    }

    public record Slider(String name, String description, int min, int max, String unit,
                         Supplier<Integer> get, Consumer<Integer> set) implements Setting {}

    private BaseFinderSettings() {}

    private static BaseFinderConfig c() { return BaseFinder.get().config(); }

    private static <T> Consumer<T> apply(Consumer<T> setter) {
        return v -> { setter.accept(v); BaseFinder.get().applyConfig(); };
    }

    public static List<Setting> chunkFinder() {
        return List.of(
                new Toggle("Aktiv", "Chunk Finder an/aus",
                        () -> c().chunkFinder.enabled, apply(v -> c().chunkFinder.enabled = v)),
                new Slider("Alarm ab", "Verdachtsfälle, ab denen ein Chunk türkis leuchtet", 1, 15, "Fälle",
                        () -> c().chunkFinder.alarmThreshold, apply(v -> c().chunkFinder.alarmThreshold = v)),
                new Toggle("Meldung oben rechts", "Toast, wenn ein Chunk auffällig wird",
                        () -> c().chunkFinder.notifyTopRight, apply(v -> c().chunkFinder.notifyTopRight = v)),
                new Toggle("Im Chat protokollieren", "Nur lokal, wird nicht gesendet",
                        () -> c().chunkFinder.chatLog, apply(v -> c().chunkFinder.chatLog = v)),
                new Toggle("Spielerblöcke", "Truhen, Betten, gedrehtes Deepslate, Portale …",
                        () -> c().chunkFinder.useBlocks, apply(v -> c().chunkFinder.useBlocks = v)),
                new Toggle("Frische Aktivität", "Abgebaute und platzierte Blöcke",
                        () -> c().chunkFinder.useActivity, apply(v -> c().chunkFinder.useActivity = v)),
                new Toggle("Items am Boden", "Viele Items in einem Chunk",
                        () -> c().chunkFinder.useGroundItems, apply(v -> c().chunkFinder.useGroundItems = v)),
                new Slider("Aktivitätsfenster", "Wie lange Abbau/Bau zählt", 1, 60, "min",
                        () -> c().chunkFinder.activityMinutes, apply(v -> c().chunkFinder.activityMinutes = v)),
                new Slider("Scan-Tempo", "Chunks pro Tick (höher = schneller, mehr Last)", 1, 16, "",
                        () -> c().chunkFinder.scanBudgetPerTick, apply(v -> c().chunkFinder.scanBudgetPerTick = v))
        );
    }

    public static List<Setting> activityInspector() {
        return List.of(
                new Toggle("Aktiv", "Activity Inspector an/aus",
                        () -> c().activityInspector.enabled, apply(v -> c().activityInspector.enabled = v)),
                new Slider("Zeitfenster", "Nur Schächte, die in dieser Zeit gegraben wurden", 1, 60, "min",
                        () -> c().activityInspector.windowMinutes, apply(v -> c().activityInspector.windowMinutes = v)),
                new Slider("Mindesttiefe", "Ab dieser Tiefe wird gemeldet", 3, 64, "Blöcke",
                        () -> c().activityInspector.minDepth, apply(v -> c().activityInspector.minDepth = v)),
                new Slider("Füllgrad", "Wie vollständig der Querschnitt abgebaut sein muss", 20, 100, "%",
                        () -> c().activityInspector.minFillPercent, apply(v -> c().activityInspector.minFillPercent = v)),
                new Toggle("Nur nach unten", "Nach oben gegrabene Schächte ignorieren",
                        () -> c().activityInspector.onlyDownward, apply(v -> c().activityInspector.onlyDownward = v)),
                new Slider("Erneut melden ab", "Zusätzliche Tiefe für eine neue Meldung", 1, 64, "Blöcke",
                        () -> c().activityInspector.reportDeeperBy, apply(v -> c().activityInspector.reportDeeperBy = v)),
                new Slider("Suchradius", "Um deine Position", 32, 2048, "Blöcke",
                        () -> c().activityInspector.radius, apply(v -> c().activityInspector.radius = v)),
                new Toggle("Item-Alarm", "Nur wenn gerade ein Block abgebaut wird und droppt",
                        () -> c().activityInspector.itemAlarm, apply(v -> c().activityInspector.itemAlarm = v)),
                new Toggle("Meldung oben rechts", "Toast bei neuen Schächten",
                        () -> c().activityInspector.notifyTopRight, apply(v -> c().activityInspector.notifyTopRight = v)),
                new Toggle("Im Chat protokollieren", "Nur lokal, wird nicht gesendet",
                        () -> c().activityInspector.chatLog, apply(v -> c().activityInspector.chatLog = v))
        );
    }
}
