package dev.obsidian.client.basefinder.mc;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Alle Einstellungen in einer Datei: config/obsidian/basefinder.json.
 * Ungültige Werte werden beim Laden auf sinnvolle Grenzen gezogen, eine kaputte Datei wird gesichert
 * und durch Standardwerte ersetzt – der Client startet also immer.
 */
public final class BaseFinderConfig {

    private static final Logger LOG = LoggerFactory.getLogger("obsidian/basefinder");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    // ---- ScopeGuard -----------------------------------------------------------------------
    /** Server, auf denen die Module laufen dürfen (Host oder Host:Port, ohne Groß/Klein). Singleplayer ist immer erlaubt. */
    public List<String> allowedServers = new ArrayList<>(List.of("localhost", "127.0.0.1"));

    // ---- Chunk Finder ---------------------------------------------------------------------
    public static final class ChunkFinder {
        public boolean enabled = true;
        /** Anzahl Verdachtsfälle, ab der ein Chunk türkis leuchtet. */
        public int alarmThreshold = 3;
        public boolean notifyTopRight = true;
        public boolean chatLog = true;
        public boolean useBlocks = true;
        public boolean useActivity = true;
        public boolean useGroundItems = true;
        /** Zeitfenster für frische Aktivität im Chunk (Minuten). */
        public int activityMinutes = 15;
        /** Chunks pro Tick, die neu gescannt werden (Leistung). */
        public int scanBudgetPerTick = 3;
        /** Höhe der Markierungsfläche: -9999 = auf Spielerhöhe. */
        public int highlightY = -9999;
        public int colorArgb = 0x8000E5D4;   // Türkis, halbtransparent
    }
    public ChunkFinder chunkFinder = new ChunkFinder();

    // ---- Activity Inspector ---------------------------------------------------------------
    public static final class ActivityInspector {
        public boolean enabled = true;
        /** Nur Schächte melden, deren Abbau in diesem Fenster liegt (Minuten). */
        public int windowMinutes = 15;
        public int minDepth = 5;
        /** Füllgrad in Prozent (wie viel des Querschnitts abgebaut sein muss). */
        public int minFillPercent = 55;
        public boolean onlyDownward = true;
        /** Erneut melden, wenn der Schacht so viele Blöcke tiefer geworden ist. */
        public int reportDeeperBy = 8;
        /** Suchradius um den Spieler in Blöcken. */
        public int radius = 512;
        public boolean notifyTopRight = true;
        public boolean chatLog = true;
        public boolean itemAlarm = true;
        public int colorArgb = 0xCCFF8A1F;   // Orange, passend zum ESP
    }
    public ActivityInspector activityInspector = new ActivityInspector();

    // ---- Laden / Speichern ----------------------------------------------------------------

    private static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("obsidian").resolve("basefinder.json");
    }

    public static BaseFinderConfig load() {
        Path p = path();
        BaseFinderConfig cfg = null;
        if (Files.exists(p)) {
            try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
                cfg = GSON.fromJson(r, BaseFinderConfig.class);
            } catch (Exception e) {
                LOG.warn("Konfiguration {} ist beschädigt – sichere sie und nutze Standardwerte", p, e);
                try {
                    Files.move(p, p.resolveSibling("basefinder.broken.json"), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) { }
            }
        }
        if (cfg == null) cfg = new BaseFinderConfig();
        cfg.sanitize();
        cfg.save();
        return cfg;
    }

    public void save() {
        Path p = path();
        try {
            Files.createDirectories(p.getParent());
            Path tmp = p.resolveSibling("basefinder.json.tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(this, w);
            }
            try {
                Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOG.error("Konfiguration konnte nicht gespeichert werden", e);
        }
    }

    /** Zieht alle Werte in gültige Bereiche (auch nach Änderungen aus der GUI aufrufen). */
    public void sanitize() {
        if (allowedServers == null) allowedServers = new ArrayList<>();
        allowedServers.removeIf(s -> s == null || s.isBlank());
        if (chunkFinder == null) chunkFinder = new ChunkFinder();
        if (activityInspector == null) activityInspector = new ActivityInspector();

        ChunkFinder c = chunkFinder;
        c.alarmThreshold = clamp(c.alarmThreshold, 1, 50);
        c.activityMinutes = clamp(c.activityMinutes, 1, 120);
        c.scanBudgetPerTick = clamp(c.scanBudgetPerTick, 1, 16);
        if (c.highlightY != -9999) c.highlightY = clamp(c.highlightY, -64, 320);

        ActivityInspector a = activityInspector;
        a.windowMinutes = clamp(a.windowMinutes, 1, 120);
        a.minDepth = clamp(a.minDepth, 3, 128);
        a.minFillPercent = clamp(a.minFillPercent, 20, 100);
        a.reportDeeperBy = clamp(a.reportDeeperBy, 1, 256);
        a.radius = clamp(a.radius, 32, 4096);
    }

    private static int clamp(int v, int min, int max) { return Math.max(min, Math.min(max, v)); }
}
