package dev.obsidian.client.basefinder.analysis;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Zeitfenster aller relevanten Blockänderungen, nach Chunk sortiert.
 * Wird nur vom Client-Thread benutzt (keine Synchronisierung nötig).
 */
public final class ActivityLog {

    /** Merkt sich Positionen, die der eigene Spieler gerade abgebaut oder bebaut hat. */
    private final Map<Long, Long> selfUntil = new HashMap<>();
    /** Explosionen: Mittelpunkt + Radius + Ablaufzeit. */
    private final ArrayList<long[]> explosions = new ArrayList<>(); // {x*100, y*100, z*100, r*100, until}

    private final Map<Long, ArrayDeque<BlockEvent>> byChunk = new HashMap<>();
    private final ArrayDeque<BlockEvent> all = new ArrayDeque<>();

    private long windowMs;
    private final int maxEvents;

    public ActivityLog(long windowMs, int maxEvents) {
        this.windowMs = windowMs;
        this.maxEvents = Math.max(1000, maxEvents);
    }

    public void setWindowMs(long windowMs) { this.windowMs = Math.max(60_000L, windowMs); }
    public long windowMs() { return windowMs; }

    // ---- Eigene Aktionen & Explosionen ---------------------------------------------------

    public void markSelf(long pos, long now, long holdMs) {
        selfUntil.put(pos, now + holdMs);
    }

    public void markExplosion(double x, double y, double z, double radius, long now) {
        double r = Math.max(2.0, radius * 1.5 + 1.0);
        explosions.add(new long[]{Math.round(x * 100), Math.round(y * 100), Math.round(z * 100),
                Math.round(r * 100), now + 3_000L});
    }

    private boolean isSelf(long pos, long now) {
        Long until = selfUntil.get(pos);
        return until != null && until >= now;
    }

    private boolean inExplosion(long pos, long now) {
        if (explosions.isEmpty()) return false;
        double bx = PosKey.x(pos) + 0.5, by = PosKey.y(pos) + 0.5, bz = PosKey.z(pos) + 0.5;
        for (long[] e : explosions) {
            if (e[4] < now) continue;
            double dx = bx - e[0] / 100.0, dy = by - e[1] / 100.0, dz = bz - e[2] / 100.0, r = e[3] / 100.0;
            if (dx * dx + dy * dy + dz * dz <= r * r) return true;
        }
        return false;
    }

    // ---- Eingang ---------------------------------------------------------------------------

    /**
     * Nimmt eine Änderung auf. Gibt das eingeordnete Ereignis zurück oder {@code null},
     * wenn es verworfen wurde (unwichtig, eigene Aktion, Explosion).
     */
    public BlockEvent record(long pos, int fromTags, int toTags, long now) {
        BlockEvent.Kind kind = BlockEvent.classify(fromTags, toTags);
        if (kind == null) return null;
        if (isSelf(pos, now)) return null;
        if (kind == BlockEvent.Kind.MINED && inExplosion(pos, now)) return null;

        BlockEvent ev = new BlockEvent(now, pos, kind, fromTags, toTags);
        all.addLast(ev);
        byChunk.computeIfAbsent(PosKey.chunkOfBlock(pos), k -> new ArrayDeque<>()).addLast(ev);
        if (all.size() > maxEvents) evictOldest();
        return ev;
    }

    private void evictOldest() {
        BlockEvent old = all.pollFirst();
        if (old == null) return;
        long ck = PosKey.chunkOfBlock(old.pos());
        ArrayDeque<BlockEvent> q = byChunk.get(ck);
        if (q != null) {
            q.pollFirst();               // gleiche Reihenfolge wie "all"
            if (q.isEmpty()) byChunk.remove(ck);
        }
    }

    /** Entfernt alles außerhalb des Zeitfensters. Einmal pro Sekunde aufrufen. */
    public void prune(long now) {
        long cutoff = now - windowMs;
        while (!all.isEmpty() && all.peekFirst().time() < cutoff) evictOldest();
        selfUntil.values().removeIf(until -> until < now);
        explosions.removeIf(e -> e[4] < now);
    }

    public void clear() {
        all.clear();
        byChunk.clear();
        selfUntil.clear();
        explosions.clear();
    }

    // ---- Abfragen --------------------------------------------------------------------------

    public int size() { return all.size(); }

    /** Alle Abbau-Ereignisse seit {@code since} im Umkreis (horizontal, in Blöcken). */
    public List<BlockEvent> minedNear(long since, int cx, int cz, int radius) {
        List<BlockEvent> out = new ArrayList<>();
        long r2 = (long) radius * radius;
        for (Iterator<BlockEvent> it = all.descendingIterator(); it.hasNext(); ) {
            BlockEvent e = it.next();
            if (e.time() < since) break;   // absteigend sortiert -> fertig
            if (e.kind() != BlockEvent.Kind.MINED) continue;
            long dx = PosKey.x(e.pos()) - cx, dz = PosKey.z(e.pos()) - cz;
            if (dx * dx + dz * dz <= r2) out.add(e);
        }
        return out;
    }

    /** Zählt Ereignisse eines Chunks seit {@code since}: [abgebaut, platziert, ersetzt, platziertSpielerblock]. */
    public int[] chunkCounts(long chunkKey, long since) {
        int[] c = new int[4];
        ArrayDeque<BlockEvent> q = byChunk.get(chunkKey);
        if (q == null) return c;
        for (Iterator<BlockEvent> it = q.descendingIterator(); it.hasNext(); ) {
            BlockEvent e = it.next();
            if (e.time() < since) break;
            c[e.kind().ordinal()]++;
            if (e.kind() == BlockEvent.Kind.PLACED && Tags.has(e.toTags(), Tags.PLAYER_MADE)) c[3]++;
        }
        return c;
    }

    public void forEachChunkWithActivity(Consumer<Long> action) {
        new ArrayList<>(byChunk.keySet()).forEach(action);
    }
}
