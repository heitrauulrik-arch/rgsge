package dev.obsidian.client.basefinder.analysis;

import java.util.ArrayList;
import java.util.List;

/**
 * Bewertet einen Chunk und zählt „Verdachtsfälle“. Ab einer einstellbaren Anzahl gilt der Chunk als auffällig.
 *
 * <p>Jeder Hinweis bringt eine begrenzte Zahl Verdachtsfälle, damit ein einzelnes Merkmal
 * (z. B. 40 Schienen in einer Mineshaft) nicht allein Alarm auslöst. Hinweise auf natürliche Strukturen
 * (Spawner, Spinnweben, Glocke) dämpfen die typischen Fehlalarme von Dungeons, Mineshafts und Dörfern.
 */
public final class ChunkScorer {

    /** Blockzählung eines Chunks (Index = {@link Tags#index(int)}) plus weitere Zähler. */
    public static final class Features {
        public final int[] tagCounts = new int[Tags.BIT_COUNT];
        public int groundItems;

        public void addTags(int tags, int amount) {
            int t = tags & Tags.SCAN_RELEVANT;
            while (t != 0) {
                int bit = Integer.lowestOneBit(t);
                tagCounts[Tags.index(bit)] += amount;
                t &= ~bit;
            }
        }
        public int count(int bit) { return tagCounts[Tags.index(bit)]; }
    }

    public record Config(
            boolean useBlocks, boolean useActivity, boolean useItems,
            int minedForCase, int placedForCase, int itemsForCase
    ) {
        public static Config defaults() { return new Config(true, true, true, 6, 3, 6); }
    }

    public record Reason(String label, int cases) {}

    public record Verdict(int cases, List<Reason> reasons) {
        public boolean suspicious(int threshold) { return cases >= threshold; }
        public String summary(int max) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(max, reasons.size()); i++) {
                if (i > 0) sb.append(", ");
                sb.append(reasons.get(i).label());
            }
            if (reasons.size() > max) sb.append(" …");
            return sb.toString();
        }
    }

    /**
     * @param f        Blockzählung (darf null sein, wenn noch nicht gescannt)
     * @param activity [abgebaut, platziert, ersetzt, platziertSpielerblock] im Zeitfenster
     */
    public Verdict score(Features f, int[] activity, Config cfg) {
        List<Reason> r = new ArrayList<>();
        if (f != null && cfg.useBlocks()) {
            boolean dungeon = f.count(Tags.SPAWNER) > 0;
            boolean mineshaft = f.count(Tags.COBWEB) >= 3;
            boolean village = f.count(Tags.BELL) > 0;

            int rotated = f.count(Tags.ROTATED_DEEPSLATE);
            if (rotated > 0) r.add(new Reason("gedrehtes Deepslate ×" + rotated, cap(rotated, 1, 3)));

            int portal = f.count(Tags.PORTAL);
            if (portal > 0) r.add(new Reason("Netherportal", 2));

            int beds = f.count(Tags.BED);
            if (beds > 0 && !village) r.add(new Reason("Bett ×" + (beds / 2 + beds % 2), 2));

            int storage = f.count(Tags.STORAGE);
            if (storage > 0) {
                int c = cap(storage, 1, 3);
                if (dungeon || mineshaft) c = storage >= 4 ? 1 : 0;   // Dungeon-/Mineshaft-Truhe
                if (village) c = storage >= 4 ? 1 : 0;
                if (c > 0) r.add(new Reason("Lager ×" + storage, c));
            }

            int work = f.count(Tags.WORKSTATION);
            if (work > 0 && !village) r.add(new Reason("Werkbank/Ofen ×" + work, cap(work, 2, 2)));

            int signs = f.count(Tags.SIGN);
            if (signs > 0 && !village) r.add(new Reason("Schild ×" + signs, 1));

            int light = f.count(Tags.LIGHT);
            if (light >= 3 && !village) r.add(new Reason("Fackeln/Laternen ×" + light, cap(light, 3, 2)));

            int rails = f.count(Tags.RAIL);
            if (rails >= 8 && !mineshaft) r.add(new Reason("Schienen ×" + rails, 1));

            int decor = f.count(Tags.DECOR);
            if (decor >= 6 && !village) r.add(new Reason("Türen/Zäune/Deko ×" + decor, cap(decor, 6, 2)));
        }
        if (activity != null && cfg.useActivity()) {
            int mined = activity[0], placed = activity[1], placedPlayer = activity[3];
            if (mined >= cfg.minedForCase()) {
                r.add(new Reason("frisch abgebaut ×" + mined, cap(mined, cfg.minedForCase(), 3)));
            }
            if (placed >= cfg.placedForCase()) {
                r.add(new Reason("frisch platziert ×" + placed, cap(placed, cfg.placedForCase(), 2)));
            }
            if (placedPlayer > 0) r.add(new Reason("neue Spielerblöcke ×" + placedPlayer, cap(placedPlayer, 1, 2)));
        }
        if (f != null && cfg.useItems() && f.groundItems >= cfg.itemsForCase()) {
            r.add(new Reason("Items am Boden ×" + f.groundItems, 1));
        }
        r.sort((a, b) -> Integer.compare(b.cases(), a.cases()));
        int total = 0;
        for (Reason x : r) total += x.cases();
        return new Verdict(total, List.copyOf(r));
    }

    /** {@code value / per} Fälle, mindestens 1, höchstens {@code max}. */
    private static int cap(int value, int per, int max) {
        return Math.max(1, Math.min(max, value / Math.max(1, per)));
    }
}
