package dev.obsidian.client.basefinder.analysis;

/**
 * Packt Blockkoordinaten in ein long – identisch zu {@code BlockPos.asLong()} in Minecraft
 * (26 Bit X, 26 Bit Z, 12 Bit Y). Dadurch sind beide Schreibweisen austauschbar.
 */
public final class PosKey {
    private PosKey() {}

    private static final int BITS_XZ = 26;
    private static final int BITS_Y = 12;
    private static final long MASK_XZ = (1L << BITS_XZ) - 1L;
    private static final long MASK_Y = (1L << BITS_Y) - 1L;
    private static final int SHIFT_Z = BITS_Y;
    private static final int SHIFT_X = BITS_Y + BITS_XZ;

    public static long pack(int x, int y, int z) {
        return ((long) x & MASK_XZ) << SHIFT_X | ((long) y & MASK_Y) | ((long) z & MASK_XZ) << SHIFT_Z;
    }

    public static int x(long key) { return (int) (key << (64 - SHIFT_X - BITS_XZ) >> (64 - BITS_XZ)); }
    public static int y(long key) { return (int) (key << (64 - BITS_Y) >> (64 - BITS_Y)); }
    public static int z(long key) { return (int) (key << (64 - SHIFT_Z - BITS_XZ) >> (64 - BITS_XZ)); }

    /** Chunk-Schlüssel wie {@code ChunkPos.toLong()}. */
    public static long chunk(int chunkX, int chunkZ) {
        return (long) chunkX & 0xFFFFFFFFL | ((long) chunkZ & 0xFFFFFFFFL) << 32;
    }
    public static long chunkOfBlock(long blockKey) { return chunk(x(blockKey) >> 4, z(blockKey) >> 4); }
    public static int chunkX(long chunkKey) { return (int) chunkKey; }
    public static int chunkZ(long chunkKey) { return (int) (chunkKey >>> 32); }

    public static long offset(long key, int dx, int dy, int dz) {
        return pack(x(key) + dx, y(key) + dy, z(key) + dz);
    }
}
