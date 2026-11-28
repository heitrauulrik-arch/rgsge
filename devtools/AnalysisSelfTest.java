import dev.obsidian.client.basefinder.analysis.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Selbsttest für den Analyse-Kern – läuft ohne Minecraft und ohne JUnit.
 *
 *   javac -d out $(find src/main/java/dev/obsidian/client/basefinder/analysis -name '*.java') devtools/AnalysisSelfTest.java
 *   java -cp out AnalysisSelfTest
 */
public class AnalysisSelfTest {

    static int passed, failed;
    static final int STONE = Tags.SOLID, AIR = Tags.AIR, GRAVEL = Tags.SOLID | Tags.GRAVITY;
    static final long MIN = 60_000L;

    public static void main(String[] args) {
        posKey();
        classify();
        shaft1x1();
        shaft3x3();
        shaftWide();
        shaft2x1();
        shaftWithTunnelBelow();
        shaftWithCaveGap();
        noHorizontalTunnel();
        noStaircase();
        noRoom();
        noExplosionByTiming();
        noExplosionByMarker();
        noGravelColumn();
        noUpwardWhenOnlyDown();
        windowPruning();
        selfIgnored();
        drops();
        scorer();
        tracker();
        performance();
        System.out.printf("%n%d bestanden, %d fehlgeschlagen%n", passed, failed);
        if (failed > 0) System.exit(1);
    }

    // ---------------------------------------------------------------------------------------

    static void posKey() {
        int[][] pts = {{0,0,0},{-1,-64,-1},{29_999_999,319,-29_999_999},{-123456,-2048 + 1,98765},{15,2047,-16}};
        boolean ok = true;
        for (int[] p : pts) {
            long k = PosKey.pack(p[0], p[1], p[2]);
            ok &= PosKey.x(k) == p[0] && PosKey.y(k) == p[1] && PosKey.z(k) == p[2];
        }
        long ck = PosKey.chunkOfBlock(PosKey.pack(-1, 5, 17));
        ok &= PosKey.chunkX(ck) == -1 && PosKey.chunkZ(ck) == 1;
        check("PosKey: Hin- und Rückrechnung inkl. negativer Werte", ok);
    }

    static void classify() {
        check("Stein -> Luft = abgebaut", BlockEvent.classify(STONE, AIR) == BlockEvent.Kind.MINED);
        check("Kies -> Luft wird ignoriert", BlockEvent.classify(GRAVEL, AIR) == null);
        check("Laub -> Luft wird ignoriert", BlockEvent.classify(Tags.TRANSIENT, AIR) == null);
        check("Luft -> Wasser wird ignoriert", BlockEvent.classify(AIR, Tags.FLUID) == null);
        check("Lava -> Stein (Generator) wird ignoriert", BlockEvent.classify(Tags.FLUID, STONE) == null);
        check("Luft -> Truhe = platziert",
                BlockEvent.classify(AIR, Tags.SOLID | Tags.STORAGE) == BlockEvent.Kind.PLACED);
    }

    /** Gräbt einen Schacht der Größe w×l von topY abwärts, depth tief, ein Block alle stepMs. */
    static long dig(ActivityLog log, int x0, int z0, int w, int l, int topY, int depth, long t, long stepMs, boolean down) {
        for (int d = 0; d < depth; d++) {
            int y = down ? topY - d : topY - depth + 1 + d;
            for (int dx = 0; dx < w; dx++)
                for (int dz = 0; dz < l; dz++) {
                    log.record(PosKey.pack(x0 + dx, y, z0 + dz), STONE, AIR, t);
                    t += stepMs;
                }
        }
        return t;
    }

    static List<ShaftDetector.Shaft> run(ActivityLog log, long now, ShaftDetector.Config cfg) {
        return new ShaftDetector().detect(log.minedNear(now - 15 * MIN, 0, 0, 100_000), cfg);
    }
    static List<ShaftDetector.Shaft> run(ActivityLog log, long now) { return run(log, now, ShaftDetector.Config.defaults()); }

    static void shaft1x1() {
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        long t = dig(log, 100, 200, 1, 1, 60, 10, 1_000, 700, true);
        var r = run(log, t);
        check("1×1-Schacht, 10 tief, wird erkannt", r.size() == 1 && r.get(0).depth() == 10
                && r.get(0).width() == 1 && r.get(0).length() == 1 && r.get(0).downward());
    }

    static void shaft3x3() {
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        long t = dig(log, -50, -50, 3, 3, 40, 8, 1_000, 300, true);
        var r = run(log, t);
        check("3×3-Schacht, 8 tief, wird erkannt", r.size() == 1 && r.get(0).sizeLabel().equals("3×3") && r.get(0).depth() == 8);
    }

    static void shaftWide() {
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        long t = dig(log, 0, 0, 7, 7, 70, 12, 1_000, 60, true);
        var r = run(log, t);
        check("7×7-Schacht, 12 tief, wird erkannt (egal wie breit)",
                r.size() == 1 && r.get(0).sizeLabel().equals("7×7") && r.get(0).depth() == 12);
    }

    static void shaft2x1() {
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        long t = dig(log, 5, 5, 2, 1, 30, 9, 1_000, 400, true);
        var r = run(log, t);
        check("1×2-Schacht wird erkannt", r.size() == 1 && r.get(0).sizeLabel().equals("1×2"));
    }

    static void shaftWithTunnelBelow() {
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        long t = dig(log, 0, 0, 1, 1, 60, 15, 1_000, 500, true);   // y 60..46
        for (int i = 1; i <= 12; i++) {                           // Gang 1×2 nach Osten auf y 46/47
            log.record(PosKey.pack(i, 46, 0), STONE, AIR, t += 400);
            log.record(PosKey.pack(i, 47, 0), STONE, AIR, t += 400);
        }
        var r = run(log, t);
        check("Schacht mit seitlichem Gang unten wird trotzdem erkannt",
                r.size() == 1 && r.get(0).depth() >= 13 && r.get(0).width() == 1);
    }

    static void shaftWithCaveGap() {
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        long t = 1_000;
        for (int y = 60; y > 48; y--) {
            if (y == 54) continue;                                // Höhle kreuzt: Schicht fehlt
            for (int dx = 0; dx < 3; dx++) for (int dz = 0; dz < 3; dz++)
                log.record(PosKey.pack(dx, y, dz), STONE, AIR, t += 250);
        }
        // Lücke trennt die 6er-Nachbarschaft – deshalb zwei Gruppen; mindestens eine muss erkannt werden
        var r = run(log, t);
        check("3×3-Schacht mit Höhlenlücke wird erkannt", !r.isEmpty());
    }

    static void noHorizontalTunnel() {
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        long t = 1_000;
        for (int i = 0; i < 40; i++) {
            log.record(PosKey.pack(i, 12, 0), STONE, AIR, t += 300);
            log.record(PosKey.pack(i, 13, 0), STONE, AIR, t += 300);
        }
        check("Waagerechter Gang ist kein Schacht", run(log, t).isEmpty());
    }

    static void noStaircase() {
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        long t = 1_000;
        for (int i = 0; i < 20; i++) {                             // Treppe: 1 vor, 1 runter, 2 hoch frei
            for (int h = 0; h < 3; h++) log.record(PosKey.pack(i, 60 - i + h, 0), STONE, AIR, t += 200);
        }
        check("Schräge Treppe ist kein gerader Schacht", run(log, t).isEmpty());
    }

    static void noRoom() {
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        long t = dig(log, 0, 0, 10, 10, 30, 3, 1_000, 100, true);
        check("Flacher Raum 10×10×3 ist kein Schacht", run(log, t).isEmpty());
    }

    static void noExplosionByTiming() {
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        long t = 5_000;
        for (int x = -3; x <= 3; x++) for (int y = -3; y <= 3; y++) for (int z = -3; z <= 3; z++)
            if (x * x + y * y + z * z <= 9) log.record(PosKey.pack(x, 50 + y, z), STONE, AIR, t);
        check("Explosionskrater (gleichzeitig) ist kein Schacht", run(log, t).isEmpty());
    }

    static void noExplosionByMarker() {
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        log.markExplosion(0.5, 50.5, 0.5, 4.0, 1_000);
        BlockEvent e = log.record(PosKey.pack(1, 50, 1), STONE, AIR, 1_100);
        check("Blöcke im Explosionsradius werden verworfen", e == null && log.size() == 0);
    }

    static void noGravelColumn() {
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        long t = 1_000;
        for (int y = 70; y > 55; y--) log.record(PosKey.pack(0, y, 0), GRAVEL, AIR, t += 100);
        check("Fallende Kiessäule erzeugt keinen Schacht", log.size() == 0 && run(log, t).isEmpty());
    }

    static void noUpwardWhenOnlyDown() {
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        long t = dig(log, 0, 0, 1, 1, 60, 10, 1_000, 700, false);
        check("Nach oben gegrabener Schacht wird bei 'nur nach unten' ignoriert", run(log, t).isEmpty());
        var cfg = new ShaftDetector.Config(5, 0.55, 0.75, false, 30_000);
        var r = run(log, t, cfg);
        check("… und ohne Filter als 'nach oben' erkannt", r.size() == 1 && !r.get(0).downward());
    }

    static void windowPruning() {
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        dig(log, 0, 0, 1, 1, 60, 10, 1_000, 700, true);
        long now = 1_000 + 16 * MIN;
        log.prune(now);
        check("Abbau älter als 15 min fällt raus", log.size() == 0 && run(log, now).isEmpty());
    }

    static void selfIgnored() {
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        long p = PosKey.pack(3, 40, 3);
        log.markSelf(p, 1_000, 5_000);
        check("Eigener Abbau wird ignoriert", log.record(p, STONE, AIR, 1_500) == null);
        check("… aber nach Ablauf wieder gezählt", log.record(p, STONE, AIR, 7_000) != null);
    }

    static void drops() {
        List<DropCorrelator.DropAlert> alerts = new ArrayList<>();
        DropCorrelator dc = new DropCorrelator(alerts::add);
        BlockEvent mined = new BlockEvent(1_000, PosKey.pack(10, 20, 30), BlockEvent.Kind.MINED, STONE, AIR);
        dc.onMined(mined);
        dc.onItemSpawn(10.4, 20.2, 30.6, "Cobblestone", 1_050);
        check("Item-Alarm: Abbau, dann Item", alerts.size() == 1 && alerts.get(0).itemName().equals("Cobblestone"));

        dc.onItemSpawn(50.5, 20.0, 50.5, "Stone", 2_000);
        dc.onMined(new BlockEvent(2_020, PosKey.pack(50, 20, 50), BlockEvent.Kind.MINED, STONE, AIR));
        check("Item-Alarm: Item, dann Abbau", alerts.size() == 2);

        dc.onItemSpawn(200.5, 64.0, 200.5, "Rotten Flesh", 3_000);
        check("Kein Alarm für Items ohne Abbau", alerts.size() == 2);

        dc.onMined(new BlockEvent(4_000, PosKey.pack(0, 10, 0), BlockEvent.Kind.MINED, STONE, AIR));
        dc.onItemSpawn(0.5, 10.2, 0.5, "Stone", 9_000);
        check("Kein Alarm, wenn Item viel später kommt", alerts.size() == 2);

        dc.onMined(new BlockEvent(20_000, PosKey.pack(80, 10, 80), BlockEvent.Kind.MINED, STONE, AIR));
        dc.onItemSpawn(86.5, 10.2, 80.5, "Stone", 20_050);
        check("Kein Alarm, wenn Item zu weit weg ist", alerts.size() == 2);
    }

    static void scorer() {
        ChunkScorer sc = new ChunkScorer();
        var cfg = ChunkScorer.Config.defaults();

        ChunkScorer.Features base = new ChunkScorer.Features();
        base.addTags(Tags.SOLID | Tags.ROTATED_DEEPSLATE, 2);
        base.addTags(Tags.SOLID | Tags.STORAGE, 1);
        var v = sc.score(base, new int[4], cfg);
        check("2× gedrehtes Deepslate + Truhe = 3 Verdachtsfälle", v.cases() == 3);

        ChunkScorer.Features dungeon = new ChunkScorer.Features();
        dungeon.addTags(Tags.SOLID | Tags.STORAGE, 2);
        dungeon.addTags(Tags.SOLID | Tags.SPAWNER, 1);
        check("Dungeon-Truhen lösen nichts aus", sc.score(dungeon, new int[4], cfg).cases() == 0);

        ChunkScorer.Features village = new ChunkScorer.Features();
        village.addTags(Tags.SOLID | Tags.BED, 6);
        village.addTags(Tags.SOLID | Tags.WORKSTATION, 3);
        village.addTags(Tags.SOLID | Tags.BELL, 1);
        check("Dorf (Glocke) löst nichts aus", sc.score(village, new int[4], cfg).cases() == 0);

        var act = sc.score(null, new int[]{20, 4, 0, 2}, cfg);
        check("Frische Aktivität zählt", act.cases() >= 4 && act.suspicious(3));
    }

    static void tracker() {
        ShaftTracker tr = new ShaftTracker();
        ActivityLog log = new ActivityLog(15 * MIN, 100_000);
        long t = dig(log, 0, 0, 1, 1, 60, 6, 1_000, 700, true);
        var u1 = tr.update(run(log, t), 8, t, 15 * MIN);
        t = dig(log, 0, 0, 1, 1, 54, 4, t, 700, true);
        var u2 = tr.update(run(log, t), 8, t, 15 * MIN);
        t = dig(log, 0, 0, 1, 1, 50, 6, t, 700, true);
        var u3 = tr.update(run(log, t), 8, t, 15 * MIN);
        check("Tracker: neu -> still -> tiefer",
                u1.size() == 1 && u1.get(0).change() == ShaftTracker.Change.NEW
                        && u2.isEmpty()
                        && u3.size() == 1 && u3.get(0).change() == ShaftTracker.Change.DEEPER
                        && tr.current().size() == 1);
    }

    static void performance() {
        ActivityLog log = new ActivityLog(15 * MIN, 60_000);
        Random rnd = new Random(42);
        long t = 1_000;
        for (int i = 0; i < 40_000; i++) {
            log.record(PosKey.pack(rnd.nextInt(400) - 200, rnd.nextInt(100), rnd.nextInt(400) - 200), STONE, AIR, t += 5);
        }
        for (int i = 0; i < 20; i++) t = dig(log, i * 15, 300, 1 + i % 4, 1 + i % 4, 60, 10, t, 50, true);
        long start = System.nanoTime();
        List<ShaftDetector.Shaft> r = null;
        for (int k = 0; k < 5; k++) r = run(log, t);
        double ms = (System.nanoTime() - start) / 5e6;
        System.out.printf("   (Durchlauf mit %d Ereignissen: %.1f ms, %d Schächte)%n", log.size(), ms, r.size());
        check("Performance: 60k Ereignisse < 150 ms, alle 20 Schächte gefunden", ms < 150 && r.size() == 20);
    }

    static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("✔ " + name); }
        else { failed++; System.out.println("✘ " + name); }
    }
}
