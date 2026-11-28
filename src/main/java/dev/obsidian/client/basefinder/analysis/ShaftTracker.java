package dev.obsidian.client.basefinder.analysis;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Hält erkannte Schächte über mehrere Durchläufe stabil und entscheidet, wann gemeldet wird:
 * einmal beim ersten Erkennen und erneut, wenn der Schacht deutlich tiefer geworden ist.
 */
public final class ShaftTracker {

    public enum Change { NEW, DEEPER }

    public record Update(Change change, ShaftDetector.Shaft shaft, int previousDepth) {}

    private static final class Known {
        ShaftDetector.Shaft shaft;
        int reportedDepth;
        Known(ShaftDetector.Shaft s) { shaft = s; reportedDepth = s.depth(); }
    }

    private final List<Known> known = new ArrayList<>();

    /**
     * @param detected  Ergebnis des aktuellen Durchlaufs
     * @param deeperBy  ab wie vielen zusätzlichen Blöcken Tiefe erneut gemeldet wird
     */
    public List<Update> update(List<ShaftDetector.Shaft> detected, int deeperBy, long now, long windowMs) {
        List<Update> out = new ArrayList<>();
        for (ShaftDetector.Shaft s : detected) {
            Known match = null;
            for (Known k : known) {
                if (k.shaft.overlapsXZ(s, 1) && rangesTouch(k.shaft, s)) { match = k; break; }
            }
            if (match == null) {
                known.add(new Known(s));
                out.add(new Update(Change.NEW, s, 0));
            } else {
                match.shaft = s;
                if (s.depth() >= match.reportedDepth + Math.max(1, deeperBy)) {
                    out.add(new Update(Change.DEEPER, s, match.reportedDepth));
                    match.reportedDepth = s.depth();
                }
            }
        }
        // Schächte vergessen, deren letzter Abbau aus dem Zeitfenster gefallen ist
        for (Iterator<Known> it = known.iterator(); it.hasNext(); ) {
            if (now - it.next().shaft.lastTime() > windowMs) it.remove();
        }
        return out;
    }

    private static boolean rangesTouch(ShaftDetector.Shaft a, ShaftDetector.Shaft b) {
        return a.minY() - 3 <= b.maxY() && b.minY() - 3 <= a.maxY();
    }

    public List<ShaftDetector.Shaft> current() {
        List<ShaftDetector.Shaft> l = new ArrayList<>(known.size());
        for (Known k : known) l.add(k.shaft);
        return l;
    }

    public void clear() { known.clear(); }
}
