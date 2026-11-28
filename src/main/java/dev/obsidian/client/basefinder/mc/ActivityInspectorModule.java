package dev.obsidian.client.basefinder.mc;

import dev.obsidian.client.basefinder.analysis.ActivityLog;
import dev.obsidian.client.basefinder.analysis.BlockEvent;
import dev.obsidian.client.basefinder.analysis.DropCorrelator;
import dev.obsidian.client.basefinder.analysis.RateLimiter;
import dev.obsidian.client.basefinder.analysis.ShaftDetector;
import dev.obsidian.client.basefinder.analysis.ShaftTracker;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.Formatting;

import java.util.List;

/**
 * Activity Inspector:
 * <ul>
 *   <li>meldet neu gegrabene, gerade Schächte nach unten – jede Breite, nur Abbau der letzten X Minuten,</li>
 *   <li>meldet erneut, wenn ein Schacht deutlich tiefer wird,</li>
 *   <li>Item-Alarm nur dann, wenn genau in dem Moment ein Block abgebaut wird und dort ein Item droppt.</li>
 * </ul>
 */
public final class ActivityInspectorModule {

    private static final long FULL_RESCAN_MS = 10_000L;

    private final ActivityLog log;
    private final ShaftDetector detector = new ShaftDetector();
    private final ShaftTracker tracker = new ShaftTracker();
    private final RateLimiter dropLimiter = new RateLimiter();
    private final DropCorrelator drops = new DropCorrelator(this::onDrop);

    private BaseFinderConfig.ActivityInspector cfg;
    private boolean dirty;
    private long lastFullRun;
    private long lastDetectNanos;

    public ActivityInspectorModule(ActivityLog log, BaseFinderConfig.ActivityInspector cfg) {
        this.log = log;
        this.cfg = cfg;
    }

    public void setConfig(BaseFinderConfig.ActivityInspector cfg) { this.cfg = cfg; dirty = true; }
    public boolean enabled() { return cfg.enabled; }

    // ---- Ereignisse -----------------------------------------------------------------------

    public void onEvent(BlockEvent e) {
        if (e.kind() != BlockEvent.Kind.MINED) return;
        dirty = true;
        if (cfg.itemAlarm) drops.onMined(e);
    }

    public void onItemSpawn(double x, double y, double z, String name, long time) {
        if (cfg.itemAlarm) drops.onItemSpawn(x, y, z, name, time);
    }

    private void onDrop(DropCorrelator.DropAlert a) {
        long area = RateLimiter.areaKey(a.x(), a.z(), 8);
        if (!dropLimiter.allow(area, a.time(), 10_000L, 1_000L)) return;
        Notifier.post(Notifier.DROP_TOAST, cfg.notifyTopRight, cfg.chatLog,
                "Abbau mit Drop", a.itemName() + " bei " + a.x() + " " + a.y() + " " + a.z(), Formatting.GOLD);
    }

    // ---- Tick (einmal pro Sekunde) ------------------------------------------------------------

    public void secondTick(ClientPlayerEntity player, long now) {
        if (player == null) return;
        boolean due = dirty || now - lastFullRun >= FULL_RESCAN_MS;
        if (!due) return;
        dirty = false;
        lastFullRun = now;

        long windowMs = cfg.windowMinutes * 60_000L;
        long t0 = System.nanoTime();
        List<BlockEvent> mined = log.minedNear(now - windowMs, player.getBlockX(), player.getBlockZ(), cfg.radius);
        ShaftDetector.Config dc = new ShaftDetector.Config(cfg.minDepth, cfg.minFillPercent / 100.0, 0.75,
                cfg.onlyDownward, 30_000);
        List<ShaftDetector.Shaft> found = detector.detect(mined, dc);
        List<ShaftTracker.Update> updates = tracker.update(found, cfg.reportDeeperBy, now, windowMs);
        lastDetectNanos = System.nanoTime() - t0;

        for (ShaftTracker.Update u : updates) {
            ShaftDetector.Shaft s = u.shaft();
            long agoSec = Math.max(0, (now - s.lastTime()) / 1000);
            String when = agoSec < 5 ? "gerade aktiv" : "vor " + formatAgo(agoSec);
            String title = u.change() == ShaftTracker.Change.NEW ? "Neuer Schacht nach unten" : "Schacht wird tiefer";
            String depth = u.change() == ShaftTracker.Change.NEW
                    ? s.depth() + " tief"
                    : u.previousDepth() + " → " + s.depth() + " tief";
            String detail = s.sizeLabel() + ", " + depth + " · X " + s.centerX() + " Y " + s.minY()
                    + " Z " + s.centerZ() + " · " + when;
            Notifier.post(Notifier.SHAFT_TOAST, cfg.notifyTopRight, cfg.chatLog, title, detail, Formatting.GOLD);
        }
        dropLimiter.prune(now, 60_000L);
    }

    private static String formatAgo(long sec) {
        return sec < 60 ? sec + " s" : (sec / 60) + " min";
    }

    // ---- Abfragen -------------------------------------------------------------------------

    public List<ShaftDetector.Shaft> shafts() { return tracker.current(); }

    /** Dauer des letzten Suchlaufs in Millisekunden (für die Diagnose-Anzeige). */
    public double lastDetectMs() { return lastDetectNanos / 1e6; }

    public void clear() { tracker.clear(); drops.clear(); dropLimiter.clear(); dirty = false; }
}
