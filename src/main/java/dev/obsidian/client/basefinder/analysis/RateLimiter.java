package dev.obsidian.client.basefinder.analysis;

import java.util.HashMap;
import java.util.Map;

/**
 * Verhindert Meldungsfluten: pro Schlüssel (z. B. Gebiet) höchstens eine Meldung je Abklingzeit,
 * zusätzlich eine globale Mindestpause. Unterdrückte Meldungen werden gezählt.
 */
public final class RateLimiter {
    private final Map<Long, Long> lastByKey = new HashMap<>();
    private long lastGlobal = Long.MIN_VALUE / 2;
    private int suppressed;

    public boolean allow(long key, long now, long keyCooldownMs, long globalGapMs) {
        Long last = lastByKey.get(key);
        if (last != null && now - last < keyCooldownMs) return false;
        if (now - lastGlobal < globalGapMs) { suppressed++; return false; }
        lastByKey.put(key, now);
        lastGlobal = now;
        return true;
    }

    /** Liefert die Zahl der global unterdrückten Meldungen seit dem letzten Aufruf und setzt sie zurück. */
    public int takeSuppressed() { int s = suppressed; suppressed = 0; return s; }

    public void prune(long now, long maxAgeMs) { lastByKey.values().removeIf(t -> now - t > maxAgeMs); }

    public void clear() { lastByKey.clear(); suppressed = 0; lastGlobal = Long.MIN_VALUE / 2; }

    /** Gebietsschlüssel: Raster aus {@code cell}×{@code cell} Blöcken. */
    public static long areaKey(int x, int z, int cell) {
        return PosKey.chunk(Math.floorDiv(x, cell), Math.floorDiv(z, cell));
    }
}
