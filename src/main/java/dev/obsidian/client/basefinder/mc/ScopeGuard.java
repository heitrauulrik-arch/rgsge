package dev.obsidian.client.basefinder.mc;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;

import java.util.List;
import java.util.Locale;

/**
 * Lässt die Module nur in der eigenen Umgebung laufen: Singleplayer oder Server aus {@code allowedServers}.
 * Wird bei jedem Beitritt neu bewertet.
 */
public final class ScopeGuard {

    private volatile boolean active;
    private volatile String currentServer = "";

    public void evaluate(MinecraftClient mc, List<String> allowed) {
        if (mc.isInSingleplayer()) {
            active = true;
            currentServer = "Singleplayer";
            return;
        }
        ServerInfo info = mc.getCurrentServerEntry();
        if (info == null || info.address == null) {
            active = false;
            currentServer = "";
            return;
        }
        String addr = normalize(info.address);
        currentServer = addr;
        active = false;
        for (String a : allowed) {
            String n = normalize(a);
            if (n.equals(addr) || n.equals(hostOnly(addr))) { active = true; break; }
        }
    }

    public void reset() { active = false; currentServer = ""; }

    public boolean isActive() { return active; }

    public String currentServer() { return currentServer; }

    static String normalize(String s) {
        String n = s.trim().toLowerCase(Locale.ROOT);
        if (n.endsWith(".")) n = n.substring(0, n.length() - 1);
        if (n.endsWith(":25565")) n = n.substring(0, n.length() - 6);   // Standardport weglassen
        return n;
    }

    private static String hostOnly(String addr) {
        if (addr.startsWith("[")) {                       // IPv6 [::1]:25565
            int end = addr.indexOf(']');
            return end > 0 ? addr.substring(0, end + 1) : addr;
        }
        int colon = addr.lastIndexOf(':');
        return colon > 0 && addr.indexOf(':') == colon ? addr.substring(0, colon) : addr;
    }
}
