package dev.obsidian.client.basefinder.mc.render;

import dev.obsidian.client.basefinder.analysis.ChunkScorer;
import dev.obsidian.client.basefinder.analysis.PosKey;
import dev.obsidian.client.basefinder.analysis.ShaftDetector;
import dev.obsidian.client.basefinder.mc.BaseFinder;
import dev.obsidian.client.basefinder.mc.BaseFinderConfig;
import net.minecraft.client.MinecraftClient;

import java.util.Map;
import java.util.function.Consumer;

/**
 * Liefert pro Frame die Boxen, die gezeichnet werden sollen – ohne selbst zu zeichnen.
 *
 * <p>Warum so: Das Welt-Rendering wurde in 1.21.9–1.21.11 komplett umgebaut. Dein Client hat bereits
 * einen funktionierenden Renderer für ESP/Block ESP (durch Wände). Diesen einfach hier anschließen:
 *
 * <pre>{@code
 * // in deinem Block-ESP-Renderer, dort wo du die Boxen zeichnest:
 * BaseFinderRenderData.collect(box -> drawBox(matrices, box.minX(), box.minY(), box.minZ(),
 *         box.maxX(), box.maxY(), box.maxZ(), box.argb(), box.filled()));
 * }</pre>
 */
public final class BaseFinderRenderData {

    public record Box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
                      int argb, boolean filled, String label) {}

    private BaseFinderRenderData() {}

    public static void collect(Consumer<Box> out) {
        BaseFinder bf = BaseFinder.get();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (bf == null || !bf.isActive() || mc.player == null) return;
        BaseFinderConfig cfg = bf.config();

        if (cfg.chunkFinder.enabled) {
            double y = cfg.chunkFinder.highlightY == -9999 ? Math.floor(mc.player.getY()) - 1 : cfg.chunkFinder.highlightY;
            int argb = cfg.chunkFinder.colorArgb;
            for (Map.Entry<Long, ChunkScorer.Verdict> e : bf.chunkFinder().highlighted().entrySet()) {
                double x0 = PosKey.chunkX(e.getKey()) << 4, z0 = PosKey.chunkZ(e.getKey()) << 4;
                String label = e.getValue().cases() + " Fälle";
                out.accept(new Box(x0, y, z0, x0 + 16, y + 0.05, z0 + 16, argb, true, label));
                out.accept(new Box(x0, y, z0, x0 + 16, y + 0.05, z0 + 16, argb | 0xFF000000, false, null));
            }
        }
        if (cfg.activityInspector.enabled) {
            int argb = cfg.activityInspector.colorArgb;
            for (ShaftDetector.Shaft s : bf.activityInspector().shafts()) {
                out.accept(new Box(s.minX(), s.minY(), s.minZ(), s.maxX() + 1, s.maxY() + 1, s.maxZ() + 1,
                        argb, false, s.sizeLabel() + " · " + s.depth() + " tief"));
            }
        }
    }
}
