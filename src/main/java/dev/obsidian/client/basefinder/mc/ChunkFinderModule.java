package dev.obsidian.client.basefinder.mc;

import dev.obsidian.client.basefinder.analysis.ActivityLog;
import dev.obsidian.client.basefinder.analysis.ChunkScorer;
import dev.obsidian.client.basefinder.analysis.PosKey;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.Formatting;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.EmptyChunk;
import net.minecraft.world.chunk.WorldChunk;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * Chunk Finder: markiert auffällige Chunks türkis, sobald genug Verdachtsfälle zusammenkommen.
 *
 * <p>Quellen: Blockzählung beim Laden (über die Palette, sehr schnell), frische Abbau-/Bau-Aktivität
 * aus dem {@link ActivityLog} und Items am Boden. Gescannt wird mit festem Budget pro Tick, damit
 * auch beim schnellen Fliegen keine Ruckler entstehen.
 */
public final class ChunkFinderModule {

    private static final long ALERT_COOLDOWN_MS = 10 * 60_000L;
    private static final long ALERT_GLOBAL_GAP_MS = 1_500L;
    private static final long RESCAN_DELAY_MS = 2_000L;

    private final BlockClassifier classifier;
    private final ActivityLog log;
    private final ChunkScorer scorer = new ChunkScorer();
    private final LinkedHashSet<Long> pendingAlerts = new LinkedHashSet<>();
    private final Map<Long, Long> alertedAt = new HashMap<>();
    private long lastToast = Long.MIN_VALUE / 2;

    private final LinkedHashSet<Long> scanQueue = new LinkedHashSet<>();
    private final Map<Long, Long> rescanDue = new HashMap<>();
    private final Map<Long, ChunkScorer.Features> features = new HashMap<>();
    private final Map<Long, ChunkScorer.Verdict> verdicts = new HashMap<>();
    private final Map<Long, Integer> groundItems = new HashMap<>();

    private BaseFinderConfig.ChunkFinder cfg;

    public ChunkFinderModule(BlockClassifier classifier, ActivityLog log, BaseFinderConfig.ChunkFinder cfg) {
        this.classifier = classifier;
        this.log = log;
        this.cfg = cfg;
    }

    public void setConfig(BaseFinderConfig.ChunkFinder cfg) { this.cfg = cfg; }
    public boolean enabled() { return cfg.enabled; }

    // ---- Ereignisse -----------------------------------------------------------------------

    public void onChunkLoad(long chunkKey) { scanQueue.add(chunkKey); }

    public void onChunkUnload(long chunkKey) {
        scanQueue.remove(chunkKey);
        rescanDue.remove(chunkKey);
        features.remove(chunkKey);
        verdicts.remove(chunkKey);
        groundItems.remove(chunkKey);
    }

    /** Nach einer Blockänderung den Chunk verzögert neu zählen (mehrere Änderungen = ein Scan). */
    public void markDirty(long chunkKey, long now) {
        if (features.containsKey(chunkKey)) rescanDue.putIfAbsent(chunkKey, now + RESCAN_DELAY_MS);
    }

    // ---- Tick -----------------------------------------------------------------------------

    public void tick(ClientWorld world, long now) {
        if (!rescanDue.isEmpty()) {
            for (Iterator<Map.Entry<Long, Long>> it = rescanDue.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<Long, Long> e = it.next();
                if (e.getValue() <= now) { scanQueue.add(e.getKey()); it.remove(); }
            }
        }
        int budget = cfg.scanBudgetPerTick;
        for (Iterator<Long> it = scanQueue.iterator(); it.hasNext() && budget > 0; ) {
            long key = it.next();
            it.remove();
            ChunkScorer.Features f = scan(world, key);
            if (f == null) continue;
            features.put(key, f);
            evaluate(key, now);
            budget--;
        }
        flushAlerts(now);
    }

    /** Einmal pro Sekunde: Items zählen und Chunks mit Aktivität neu bewerten. */
    public void secondTick(ClientWorld world, long now) {
        groundItems.clear();
        for (Entity e : world.getEntities()) {
            if (e instanceof ItemEntity) {
                long key = PosKey.chunk(e.getBlockX() >> 4, e.getBlockZ() >> 4);
                groundItems.merge(key, 1, Integer::sum);
            }
        }
        java.util.Set<Long> keys = new java.util.HashSet<>(groundItems.keySet());
        log.forEachChunkWithActivity(keys::add);
        // auch Chunks mit bisherigen Fällen, damit abgelaufene Aktivität die Markierung wieder entfernt
        for (Map.Entry<Long, ChunkScorer.Verdict> e : verdicts.entrySet()) {
            if (e.getValue().cases() > 0) keys.add(e.getKey());
        }
        for (long key : keys) {
            if (features.containsKey(key)) evaluate(key, now);
        }
        alertedAt.values().removeIf(t -> now - t > ALERT_COOLDOWN_MS);
    }

    private ChunkScorer.Features scan(ClientWorld world, long key) {
        int cx = PosKey.chunkX(key), cz = PosKey.chunkZ(key);
        if (!world.getChunkManager().isChunkLoaded(cx, cz)) return null;
        WorldChunk chunk = world.getChunk(cx, cz);
        if (chunk == null || chunk instanceof EmptyChunk) return null;

        ChunkScorer.Features f = new ChunkScorer.Features();
        for (ChunkSection section : chunk.getSectionArray()) {
            if (section == null || section.isEmpty()) continue;
            // Palette-Vorfilter: die meisten Sections enthalten nichts Relevantes und kosten so fast nichts
            if (!section.hasAny(classifier::scanRelevant)) continue;
            section.getBlockStateContainer().count((state, n) -> f.addTags(classifier.tags(state), n));
        }
        return f;
    }

    private void evaluate(long key, long now) {
        ChunkScorer.Features f = features.get(key);
        if (f == null) return;
        f.groundItems = groundItems.getOrDefault(key, 0);
        int[] activity = log.chunkCounts(key, now - cfg.activityMinutes * 60_000L);
        ChunkScorer.Config sc = new ChunkScorer.Config(cfg.useBlocks, cfg.useActivity, cfg.useGroundItems, 6, 3, 6);
        ChunkScorer.Verdict v = scorer.score(f, activity, sc);
        ChunkScorer.Verdict old = verdicts.put(key, v);

        boolean nowSuspicious = v.suspicious(cfg.alarmThreshold);
        boolean wasSuspicious = old != null && old.suspicious(cfg.alarmThreshold);
        if (nowSuspicious && !wasSuspicious && (cfg.notifyTopRight || cfg.chatLog)) {
            Long last = alertedAt.get(key);
            // gleicher Chunk nach Ent-/Neuladen: erst nach Abklingzeit wieder melden
            if (last == null || now - last >= ALERT_COOLDOWN_MS) pendingAlerts.add(key);
        }
    }

    /**
     * Meldet wartende Chunks. Kommen viele gleichzeitig (z. B. beim Einloggen), gibt es eine Meldung
     * für den stärksten Chunk plus „+N weitere“ statt einer Flut – verloren geht dabei keiner.
     */
    private void flushAlerts(long now) {
        if (pendingAlerts.isEmpty() || now - lastToast < ALERT_GLOBAL_GAP_MS) return;
        long bestKey = 0; ChunkScorer.Verdict best = null; int count = 0;
        for (long key : pendingAlerts) {
            ChunkScorer.Verdict v = verdicts.get(key);
            if (v == null || !v.suspicious(cfg.alarmThreshold)) continue;   // inzwischen entladen/abgekühlt
            count++;
            alertedAt.put(key, now);
            if (best == null || v.cases() > best.cases()) { best = v; bestKey = key; }
        }
        pendingAlerts.clear();
        if (best == null) return;
        lastToast = now;
        int x = (PosKey.chunkX(bestKey) << 4) + 8, z = (PosKey.chunkZ(bestKey) << 4) + 8;
        String detail = "X " + x + "  Z " + z + " · " + best.cases() + " Fälle: " + best.summary(2)
                + (count > 1 ? "  (+" + (count - 1) + " weitere)" : "");
        Notifier.post(Notifier.CHUNK_TOAST, cfg.notifyTopRight, cfg.chatLog,
                count > 1 ? count + " auffällige Chunks" : "Auffälliger Chunk", detail, Formatting.AQUA);
    }

    /** Alle Chunks im Umkreis neu einreihen (nach dem Einschalten; nicht geladene werden übersprungen). */
    public void requeueAround(int centerChunkX, int centerChunkZ, int radius) {
        for (int dx = -radius; dx <= radius; dx++)
            for (int dz = -radius; dz <= radius; dz++)
                scanQueue.add(PosKey.chunk(centerChunkX + dx, centerChunkZ + dz));
    }

    // ---- Abfragen für Renderer / GUI --------------------------------------------------------

    /** Alle Chunks, die gerade über der Schwelle liegen. */
    public Map<Long, ChunkScorer.Verdict> highlighted() {
        Map<Long, ChunkScorer.Verdict> out = new HashMap<>();
        for (Map.Entry<Long, ChunkScorer.Verdict> e : verdicts.entrySet()) {
            if (e.getValue().suspicious(cfg.alarmThreshold)) out.put(e.getKey(), e.getValue());
        }
        return out;
    }

    public int pendingScans() { return scanQueue.size() + rescanDue.size(); }

    public void clear() {
        scanQueue.clear(); rescanDue.clear(); features.clear(); verdicts.clear(); groundItems.clear();
        pendingAlerts.clear(); alertedAt.clear(); lastToast = Long.MIN_VALUE / 2;
    }

    /** Nach Änderung der Einstellungen alle geladenen Chunks neu bewerten. */
    public void reevaluateAll(long now) {
        for (long key : new ArrayList<>(features.keySet())) evaluate(key, now);
    }
}
