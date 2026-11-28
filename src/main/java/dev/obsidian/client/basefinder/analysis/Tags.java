package dev.obsidian.client.basefinder.analysis;

/**
 * Bitmasken, mit denen ein Blockzustand beschrieben wird.
 * Die Minecraft-Seite (BlockClassifier) übersetzt BlockState -> int,
 * die Analyse arbeitet nur mit diesen Bits und kennt keine Minecraft-Klassen.
 */
public final class Tags {
    private Tags() {}

    // Grundzustand (genau eins davon ist immer gesetzt)
    public static final int AIR        = 1;
    public static final int FLUID      = 1 << 1;
    public static final int SOLID      = 1 << 2;
    /** Pflanzen, Laub, Schnee, Feuer, Eis, Kolben in Bewegung … – Änderungen daran zählen nicht. */
    public static final int TRANSIENT  = 1 << 3;

    // Zusatzeigenschaften
    /** Sand, Kies, Betonpulver … – fallen von selbst, erzeugen sonst falsche Schächte. */
    public static final int GRAVITY    = 1 << 4;
    public static final int STORAGE    = 1 << 5;
    public static final int BED        = 1 << 6;
    public static final int WORKSTATION= 1 << 7;
    public static final int LIGHT      = 1 << 8;
    public static final int SIGN       = 1 << 9;
    /** Deepslate mit axis=x oder axis=z – generiert immer axis=y, also fast sicher platziert. */
    public static final int ROTATED_DEEPSLATE = 1 << 10;
    public static final int PORTAL     = 1 << 11;
    public static final int RAIL       = 1 << 12;
    public static final int DECOR      = 1 << 13;

    // Hinweise auf natürliche Strukturen (dämpfen Fehlalarme)
    public static final int SPAWNER    = 1 << 14;
    public static final int COBWEB     = 1 << 15;
    public static final int BELL       = 1 << 16;

    /** Alles, was ein Spieler typischerweise baut. */
    public static final int PLAYER_MADE = STORAGE | BED | WORKSTATION | LIGHT | SIGN
            | ROTATED_DEEPSLATE | PORTAL | RAIL | DECOR;

    /** Alle Bits, die der Chunk-Scanner zählen muss. */
    public static final int SCAN_RELEVANT = PLAYER_MADE | SPAWNER | COBWEB | BELL;

    /** Anzahl der Bits, für Zähl-Arrays. */
    public static final int BIT_COUNT = 17;

    public static boolean has(int tags, int bit) { return (tags & bit) != 0; }

    /** Index eines einzelnen Bits (für Arrays). */
    public static int index(int singleBit) { return Integer.numberOfTrailingZeros(singleBit); }
}
