package dev.obsidian.client.basefinder.mc;

import dev.obsidian.client.basefinder.analysis.Tags;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.FallingBlock;
import net.minecraft.block.FluidBlock;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.Direction;

import java.util.Set;

/**
 * Übersetzt BlockState -> {@link Tags}-Bitmaske. Ergebnisse werden pro Zustand zwischengespeichert,
 * jeder Zustand wird also nur einmal bewertet. Nur auf dem Client-Thread benutzen.
 */
public final class BlockClassifier {

    private final Reference2IntOpenHashMap<BlockState> cache = new Reference2IntOpenHashMap<>();

    private static final Set<Block> STORAGE = Set.of(
            Blocks.CHEST, Blocks.TRAPPED_CHEST, Blocks.BARREL, Blocks.ENDER_CHEST,
            Blocks.HOPPER, Blocks.DISPENSER, Blocks.DROPPER);

    private static final Set<Block> WORKSTATION = Set.of(
            Blocks.CRAFTING_TABLE, Blocks.FURNACE, Blocks.BLAST_FURNACE, Blocks.SMOKER,
            Blocks.ENCHANTING_TABLE, Blocks.BREWING_STAND, Blocks.SMITHING_TABLE, Blocks.CARTOGRAPHY_TABLE,
            Blocks.FLETCHING_TABLE, Blocks.LOOM, Blocks.STONECUTTER, Blocks.GRINDSTONE, Blocks.LECTERN,
            Blocks.CRAFTER, Blocks.BEACON);

    private static final Set<Block> LIGHT = Set.of(
            Blocks.TORCH, Blocks.WALL_TORCH, Blocks.SOUL_TORCH, Blocks.SOUL_WALL_TORCH,
            Blocks.REDSTONE_TORCH, Blocks.REDSTONE_WALL_TORCH, Blocks.LANTERN, Blocks.SOUL_LANTERN,
            Blocks.JACK_O_LANTERN, Blocks.REDSTONE_LAMP);

    private static final Set<Block> DECOR = Set.of(Blocks.GLASS_PANE);

    /** Wächst oder verschwindet von selbst – Änderungen daran sagen nichts über Spieler aus. */
    private static final Set<Block> GROWING = Set.of(
            Blocks.ICE, Blocks.FROSTED_ICE, Blocks.FIRE, Blocks.SOUL_FIRE, Blocks.SNOW,
            Blocks.MOVING_PISTON, Blocks.PISTON_HEAD,
            Blocks.BAMBOO, Blocks.SUGAR_CANE, Blocks.CACTUS, Blocks.KELP, Blocks.KELP_PLANT,
            Blocks.CHORUS_PLANT, Blocks.CHORUS_FLOWER, Blocks.POINTED_DRIPSTONE,
            Blocks.SMALL_AMETHYST_BUD, Blocks.MEDIUM_AMETHYST_BUD, Blocks.LARGE_AMETHYST_BUD, Blocks.AMETHYST_CLUSTER,
            Blocks.BROWN_MUSHROOM_BLOCK, Blocks.RED_MUSHROOM_BLOCK, Blocks.MUSHROOM_STEM,
            Blocks.CAVE_VINES, Blocks.CAVE_VINES_PLANT, Blocks.TWISTING_VINES, Blocks.TWISTING_VINES_PLANT,
            Blocks.WEEPING_VINES, Blocks.WEEPING_VINES_PLANT, Blocks.SCAFFOLDING, Blocks.FROGSPAWN,
            Blocks.TURTLE_EGG, Blocks.SNIFFER_EGG);

    public int tags(BlockState state) {
        int cached = cache.getOrDefault(state, -1);
        if (cached >= 0) return cached;
        int t = compute(state);
        cache.put(state, t);
        return t;
    }

    /** Prüft schnell, ob ein Zustand für den Chunk-Scan überhaupt zählt. */
    public boolean scanRelevant(BlockState state) {
        return (tags(state) & Tags.SCAN_RELEVANT) != 0;
    }

    public void clear() { cache.clear(); }

    private static int compute(BlockState s) {
        Block b = s.getBlock();
        if (s.isAir()) return Tags.AIR;
        if (b instanceof FluidBlock || b == Blocks.BUBBLE_COLUMN) return Tags.FLUID;

        int t;
        if (s.isReplaceable() || s.isIn(BlockTags.REPLACEABLE) || s.isIn(BlockTags.LEAVES)
                || s.isIn(BlockTags.SAPLINGS) || s.isIn(BlockTags.CROPS) || s.isIn(BlockTags.FLOWERS)
                || s.isIn(BlockTags.LOGS) || GROWING.contains(b)) {
            t = Tags.TRANSIENT;
        } else {
            t = Tags.SOLID;
        }
        if (b instanceof FallingBlock) t |= Tags.GRAVITY;

        if (STORAGE.contains(b) || s.isIn(BlockTags.SHULKER_BOXES)) t |= Tags.STORAGE;
        if (s.isIn(BlockTags.BEDS)) t |= Tags.BED;
        if (WORKSTATION.contains(b) || s.isIn(BlockTags.ANVIL)) t |= Tags.WORKSTATION;
        if (LIGHT.contains(b)) t |= Tags.LIGHT;
        if (s.isIn(BlockTags.ALL_SIGNS)) t |= Tags.SIGN;
        if (b == Blocks.NETHER_PORTAL) t |= Tags.PORTAL;
        if (s.isIn(BlockTags.RAILS)) t |= Tags.RAIL;
        if (DECOR.contains(b) || s.isIn(BlockTags.DOORS) || s.isIn(BlockTags.TRAPDOORS)
                || s.isIn(BlockTags.BANNERS) || s.isIn(BlockTags.WOOL_CARPETS) || s.isIn(BlockTags.CANDLES)
                || s.isIn(BlockTags.FENCE_GATES)) t |= Tags.DECOR;

        if (b == Blocks.DEEPSLATE && s.contains(Properties.AXIS)
                && s.get(Properties.AXIS) != Direction.Axis.Y) t |= Tags.ROTATED_DEEPSLATE;

        if (b == Blocks.SPAWNER || b == Blocks.TRIAL_SPAWNER) t |= Tags.SPAWNER;
        if (b == Blocks.COBWEB) t |= Tags.COBWEB;
        if (b == Blocks.BELL) t |= Tags.BELL;

        // Spielerblöcke sind nie "flüchtig", auch wenn sie ersetzbar sind (z. B. Fackeln, Teppiche)
        if ((t & Tags.PLAYER_MADE) != 0 && (t & Tags.TRANSIENT) != 0) {
            t = (t & ~Tags.TRANSIENT) | Tags.SOLID;
        }
        return t;
    }
}
