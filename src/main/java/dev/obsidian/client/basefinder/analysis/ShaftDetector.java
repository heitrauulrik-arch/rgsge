package dev.obsidian.client.basefinder.analysis;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Erkennt frisch gegrabene, gerade Schächte nach unten – unabhängig von der Breite.
 *
 * <p>Ablauf:
 * <ol>
 *   <li>Abbau-Ereignisse aus dem Zeitfenster zu zusammenhängenden Gruppen verbinden (6er-Nachbarschaft).</li>
 *   <li>Pro Gruppe die Y-Schichten von oben nach unten durchgehen und den längsten Abschnitt suchen,
 *       in dem Schwerpunkt und Fläche gleich bleiben. So stört ein Gang, der unten seitlich weitergeht,
 *       oder eine Treppe oben nicht.</li>
 *   <li>Den Abschnitt prüfen: Tiefe, Lückenanteil, Füllgrad, Tiefe ≥ Breite, Grabrichtung,
 *       kein Explosionsmuster.</li>
 * </ol>
 */
public final class ShaftDetector {

    public record Config(
            int minDepth,          // Mindesttiefe in Blöcken
            double minFill,        // Anteil abgebauter Blöcke im Querschnitt (0..1)
            double minLayerCoverage, // Anteil vorhandener Schichten im Abschnitt (Lücken durch Höhlen/Erze erlaubt)
            boolean onlyDownward,  // nur von oben nach unten gegraben
            int maxComponent       // Schutz gegen riesige Gruppen
    ) {
        public static Config defaults() { return new Config(5, 0.55, 0.75, true, 30_000); }
    }

    public record Shaft(
            int minX, int minY, int minZ, int maxX, int maxY, int maxZ,
            int width, int length, int depth, int blocks,
            long firstTime, long lastTime, boolean downward
    ) {
        public int centerX() { return (minX + maxX) >> 1; }
        public int centerZ() { return (minZ + maxZ) >> 1; }
        public boolean overlapsXZ(Shaft o, int margin) {
            return minX - margin <= o.maxX && o.minX - margin <= maxX
                    && minZ - margin <= o.maxZ && o.minZ - margin <= maxZ;
        }
        public String sizeLabel() { return width + "×" + length; }
    }

    private static final int[][] N6 = {{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};

    public List<Shaft> detect(List<BlockEvent> mined, Config cfg) {
        // Position -> letzte Abbauzeit
        Map<Long, Long> times = new HashMap<>(mined.size() * 2);
        for (BlockEvent e : mined) {
            if (e.kind() != BlockEvent.Kind.MINED) continue;
            times.merge(e.pos(), e.time(), Math::max);
        }
        List<Shaft> result = new ArrayList<>();
        Map<Long, Boolean> visited = new HashMap<>(times.size() * 2);
        ArrayDeque<Long> queue = new ArrayDeque<>();

        for (Long start : times.keySet()) {
            if (visited.containsKey(start)) continue;
            List<Long> comp = new ArrayList<>();
            queue.add(start);
            visited.put(start, Boolean.TRUE);
            while (!queue.isEmpty()) {
                long p = queue.poll();
                comp.add(p);
                if (comp.size() > cfg.maxComponent()) break;
                for (int[] d : N6) {
                    long n = PosKey.offset(p, d[0], d[1], d[2]);
                    if (times.containsKey(n) && visited.putIfAbsent(n, Boolean.TRUE) == null) queue.add(n);
                }
            }
            queue.clear();
            if (comp.size() < cfg.minDepth()) continue;
            Shaft s = analyse(comp, times, cfg);
            if (s != null) result.add(s);
        }
        return result;
    }

    /** Eine Schicht: alle Blöcke einer Höhe. */
    private static final class Layer {
        final int y; int count; long sumX, sumZ; int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE,
                minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE; long sumTime; long firstT = Long.MAX_VALUE, lastT;
        Layer(int y) { this.y = y; }
        void add(int x, int z, long t) {
            count++; sumX += x; sumZ += z; sumTime += t;
            minX = Math.min(minX, x); maxX = Math.max(maxX, x);
            minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
            firstT = Math.min(firstT, t); lastT = Math.max(lastT, t);
        }
        double cx() { return (double) sumX / count; }
        double cz() { return (double) sumZ / count; }
        double avgTime() { return (double) sumTime / count; }
        int spanX() { return maxX - minX + 1; }
        int spanZ() { return maxZ - minZ + 1; }
    }

    private Shaft analyse(List<Long> comp, Map<Long, Long> times, Config cfg) {
        TreeMap<Integer, Layer> layers = new TreeMap<>();
        for (long p : comp) {
            int y = PosKey.y(p);
            layers.computeIfAbsent(y, Layer::new).add(PosKey.x(p), PosKey.z(p), times.get(p));
        }
        if (layers.size() < 2) return null;

        // Längster stabiler Abschnitt von oben nach unten
        List<Layer> top = new ArrayList<>(layers.descendingMap().values());
        List<Layer> best = List.of();
        int i = 0;
        while (i < top.size()) {
            List<Layer> run = new ArrayList<>();
            run.add(top.get(i));
            int j = i + 1;
            while (j < top.size()) {
                Layer prev = run.get(run.size() - 1);
                Layer cur = top.get(j);
                if (prev.y - cur.y > 2) break;                     // mehr als 1 Schicht Lücke
                if (!similar(run, cur)) break;
                run.add(cur);
                j++;
            }
            if (span(run) > span(best)) best = run;
            i = Math.max(i + 1, j);
        }
        if (best.isEmpty()) return null;

        int depth = span(best);
        if (depth < cfg.minDepth()) return null;
        if ((double) best.size() / depth < cfg.minLayerCoverage()) return null;

        int[] spans = best.stream().mapToInt(l -> Math.max(l.spanX(), l.spanZ())).sorted().toArray();
        int width = spans[spans.length / 2];
        int[] spansMin = best.stream().mapToInt(l -> Math.min(l.spanX(), l.spanZ())).sorted().toArray();
        int narrow = spansMin[spansMin.length / 2];
        if (depth < width) return null;                            // eher Raum/Grube als Schacht

        int blocks = 0, minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE,
                maxZ = Integer.MIN_VALUE;
        long first = Long.MAX_VALUE, last = 0;
        double area = 0;
        for (Layer l : best) {
            blocks += l.count;
            minX = Math.min(minX, l.minX); maxX = Math.max(maxX, l.maxX);
            minZ = Math.min(minZ, l.minZ); maxZ = Math.max(maxZ, l.maxZ);
            first = Math.min(first, l.firstT); last = Math.max(last, l.lastT);
            area += (double) l.spanX() * l.spanZ();
        }
        double fill = blocks / area;
        if (fill < cfg.minFill()) return null;

        // Explosion/WorldEdit: schneller als ~40 Blöcke pro Sekunde kann kein Spieler graben
        if (blocks >= 12 && (last - first) * 40L < blocks * 1_000L) return null;

        // Richtung: oberes Drittel früher gegraben als unteres?
        int third = Math.max(1, best.size() / 3);
        double topT = 0, botT = 0;
        for (int k = 0; k < third; k++) {
            topT += best.get(k).avgTime();
            botT += best.get(best.size() - 1 - k).avgTime();
        }
        boolean downward = topT <= botT;
        if (cfg.onlyDownward() && !downward) return null;

        // width = schmale Seite, length = lange Seite (Median über die Schichten)
        return new Shaft(minX, best.get(best.size() - 1).y, minZ, maxX, best.get(0).y, maxZ,
                narrow, width, depth, blocks, first, last, downward);
    }

    /** Passt die neue Schicht zum bisherigen Abschnitt (gleiche Lage, ähnliche Fläche)? */
    private static boolean similar(List<Layer> run, Layer cur) {
        double cx = 0, cz = 0; int[] counts = new int[run.size()]; int maxSpan = 1;
        for (int k = 0; k < run.size(); k++) {
            Layer l = run.get(k);
            cx += l.cx(); cz += l.cz(); counts[k] = l.count;
            maxSpan = Math.max(maxSpan, Math.max(l.spanX(), l.spanZ()));
        }
        cx /= run.size(); cz /= run.size();
        java.util.Arrays.sort(counts);
        int median = counts[counts.length / 2];
        double tol = Math.max(1.0, 0.35 * maxSpan);
        double dx = cur.cx() - cx, dz = cur.cz() - cz;
        if (Math.sqrt(dx * dx + dz * dz) > tol) return false;
        return cur.count >= Math.max(1, median * 0.4) && cur.count <= median * 2.5 + 1;
    }

    private static int span(List<Layer> run) {
        return run.isEmpty() ? 0 : run.get(0).y - run.get(run.size() - 1).y + 1;
    }
}
