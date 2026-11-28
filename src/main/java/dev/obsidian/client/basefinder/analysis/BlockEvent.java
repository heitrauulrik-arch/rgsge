package dev.obsidian.client.basefinder.analysis;

/**
 * Eine vom Server gemeldete Blockänderung, bereits eingeordnet.
 *
 * @param time    Empfangszeit in ms
 * @param pos     {@link PosKey}
 * @param kind    Art der Änderung
 * @param fromTags Tags vorher
 * @param toTags   Tags nachher
 */
public record BlockEvent(long time, long pos, Kind kind, int fromTags, int toTags) {

    public enum Kind { MINED, PLACED, REPLACED }

    /**
     * Ordnet eine Änderung ein. Gibt {@code null} zurück, wenn sie für die Suche keine Rolle spielt
     * (Pflanzenwachstum, Laubzerfall, fließendes Wasser, fallender Kies, Kolben …).
     */
    public static Kind classify(int from, int to) {
        if (from == to) return null;
        boolean fromTransient = Tags.has(from, Tags.TRANSIENT);
        boolean toTransient = Tags.has(to, Tags.TRANSIENT);
        boolean fromSolid = Tags.has(from, Tags.SOLID) && !fromTransient;
        boolean toSolid = Tags.has(to, Tags.SOLID) && !toTransient;
        boolean toEmpty = Tags.has(to, Tags.AIR) || Tags.has(to, Tags.FLUID);

        if (fromSolid && toEmpty) {
            // Kies/Sand, der wegfällt, ist kein Abbau – sonst sieht jede Kiessäule wie ein Schacht aus.
            if (Tags.has(from, Tags.GRAVITY)) return null;
            return Kind.MINED;
        }
        if (toSolid && !fromSolid) {
            if (Tags.has(to, Tags.GRAVITY) && !Tags.has(to, Tags.PLAYER_MADE)) return null; // gelandeter Kies
            if (Tags.has(from, Tags.FLUID) && !Tags.has(to, Tags.PLAYER_MADE)) {
                return null;                                            // Lava+Wasser -> Stein/Obsidian
            }
            if (fromTransient && !Tags.has(to, Tags.PLAYER_MADE)) return null; // Kolben-Ende u. ä.
            return Kind.PLACED;
        }
        if (fromSolid && toSolid) return Kind.REPLACED;
        return null;
    }
}
