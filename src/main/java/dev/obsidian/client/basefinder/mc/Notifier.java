package dev.obsidian.client.basefinder.mc;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.toast.SystemToast;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * Meldungen oben rechts (Vanilla-Toast) und optional als Chatzeile für den Verlauf.
 * Jede Modulart hat einen eigenen Toast-Typ, damit sich Meldungen nicht gegenseitig verdrängen.
 */
public final class Notifier {

    public static final SystemToast.Type CHUNK_TOAST = new SystemToast.Type(6_000L);
    public static final SystemToast.Type SHAFT_TOAST = new SystemToast.Type(8_000L);
    public static final SystemToast.Type DROP_TOAST = new SystemToast.Type(4_000L);

    private static final Text PREFIX = Text.literal("[Obsidian] ").formatted(Formatting.DARK_AQUA);

    private Notifier() {}

    /**
     * @param type   Toast-Typ (bestimmt, welche Meldung ersetzt wird)
     * @param toast  oben rechts anzeigen
     * @param chat   zusätzlich im Chat protokollieren (nur lokal, wird nicht gesendet)
     */
    public static void post(SystemToast.Type type, boolean toast, boolean chat,
                            String title, String detail, Formatting color) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null) return;
        if (toast) {
            SystemToast.show(mc.getToastManager(), type,
                    Text.literal(title).formatted(color), Text.literal(detail));
        }
        if (chat && mc.inGameHud != null) {
            MutableText line = Text.empty().append(PREFIX)
                    .append(Text.literal(title + ": ").formatted(color))
                    .append(Text.literal(detail).formatted(Formatting.GRAY));
            mc.inGameHud.getChatHud().addMessage(line);
        }
    }
}
