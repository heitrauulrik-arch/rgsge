package dev.obsidian.client.basefinder.analysis;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.function.Consumer;

/**
 * Item-Alarm: meldet nur, wenn ein Block gerade abgebaut wurde UND an dieser Stelle ein Item auftaucht.
 * Mehr gerenderte Items allein (Mob-Drops, Item-Haufen beim Näherkommen) lösen nichts aus.
 *
 * <p>Die Reihenfolge der Pakete ist nicht garantiert (Blockupdate und Item-Spawn können in beliebiger
 * Reihenfolge ankommen), deshalb wird in beide Richtungen verglichen.
 */
public final class DropCorrelator {

    public record DropAlert(long time, int x, int y, int z, String itemName, int fromTags) {}

    private record Spawn(long time, double x, double y, double z, String name) {}

    private static final long MATCH_MS = 1_200L;
    private static final double MATCH_DIST = 1.6;

    private final ArrayDeque<BlockEvent> recentMined = new ArrayDeque<>();
    private final ArrayDeque<Spawn> recentSpawns = new ArrayDeque<>();
    private final Consumer<DropAlert> sink;

    public DropCorrelator(Consumer<DropAlert> sink) { this.sink = sink; }

    public void onMined(BlockEvent e) {
        if (e.kind() != BlockEvent.Kind.MINED) return;
        prune(e.time());
        for (Iterator<Spawn> it = recentSpawns.iterator(); it.hasNext(); ) {
            Spawn s = it.next();
            if (matches(e, s.x, s.y, s.z)) {
                it.remove();
                emit(e, s.name, e.time());
                return;
            }
        }
        recentMined.addLast(e);
    }

    public void onItemSpawn(double x, double y, double z, String name, long now) {
        prune(now);
        for (Iterator<BlockEvent> it = recentMined.iterator(); it.hasNext(); ) {
            BlockEvent e = it.next();
            if (matches(e, x, y, z)) {
                it.remove();             // ein Block -> höchstens ein Alarm
                emit(e, name, now);
                return;
            }
        }
        recentSpawns.addLast(new Spawn(now, x, y, z, name));
    }

    private static boolean matches(BlockEvent e, double x, double y, double z) {
        double dx = x - (PosKey.x(e.pos()) + 0.5);
        double dy = y - (PosKey.y(e.pos()) + 0.25);
        double dz = z - (PosKey.z(e.pos()) + 0.5);
        return Math.abs(dx) <= MATCH_DIST && Math.abs(dy) <= MATCH_DIST && Math.abs(dz) <= MATCH_DIST;
    }

    private void emit(BlockEvent e, String name, long now) {
        sink.accept(new DropAlert(now, PosKey.x(e.pos()), PosKey.y(e.pos()), PosKey.z(e.pos()), name, e.fromTags()));
    }

    private void prune(long now) {
        while (!recentMined.isEmpty() && now - recentMined.peekFirst().time() > MATCH_MS) recentMined.pollFirst();
        while (!recentSpawns.isEmpty() && now - recentSpawns.peekFirst().time() > MATCH_MS) recentSpawns.pollFirst();
    }

    public void clear() { recentMined.clear(); recentSpawns.clear(); }
}
