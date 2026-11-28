package dev.obsidian.client.basefinder.mc;

import dev.obsidian.client.basefinder.analysis.ActivityLog;
import dev.obsidian.client.basefinder.analysis.BlockEvent;
import dev.obsidian.client.basefinder.analysis.PosKey;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Zentrale für Chunk Finder und Activity Inspector.
 *
 * <p>Einbinden: in deinem {@code ClientModInitializer#onInitializeClient()} einmal
 * {@code BaseFinder.init();} aufrufen und {@code obsidian-basefinder.mixins.json} in der fabric.mod.json eintragen.
 *
 * <p>Alles läuft auf dem Client-Thread. Jede Methode, die von außen (Mixins, Events) aufgerufen wird,
 * fängt Fehler ab – ein Fehler im Modul kann das Spiel nicht abstürzen lassen. Nach zu vielen Fehlern
 * in kurzer Zeit schaltet sich die Erkennung bis zum nächsten Serverbeitritt selbst ab.
 */
public final class BaseFinder {

    public static final Logger LOG = LoggerFactory.getLogger("obsidian/basefinder");
    private static BaseFinder instance;

    private static final long SELF_HOLD_MS = 5_000L;
    private static final int MAX_EVENTS = 200_000;

    private BaseFinderConfig config;
    private final ScopeGuard scope = new ScopeGuard();
    private final BlockClassifier classifier = new BlockClassifier();
    private final ActivityLog log;
    private final ChunkFinderModule chunkFinder;
    private final ActivityInspectorModule activityInspector;

    /** Item-Entities, deren ItemStack noch nicht synchronisiert ist (kommt 1–2 Ticks nach dem Spawn). */
    private record PendingItem(ItemEntity entity, long time, int[] ticksLeft) {}
    private final List<PendingItem> pendingItems = new ArrayList<>();

    private ClientWorld lastWorld;
    private int tickCounter;
    private int errorCount;
    private long errorWindowStart;
    private boolean disabledByErrors;

    private BaseFinder() {
        config = BaseFinderConfig.load();
        log = new ActivityLog(windowMs(), MAX_EVENTS);
        chunkFinder = new ChunkFinderModule(classifier, log, config.chunkFinder);
        activityInspector = new ActivityInspectorModule(log, config.activityInspector);
        chunkFinderWasEnabled = config.chunkFinder.enabled;
    }

    public static BaseFinder get() { return instance; }

    /** Einmal beim Start aufrufen. Mehrfachaufrufe sind harmlos. */
    public static synchronized void init() {
        if (instance != null) return;
        instance = new BaseFinder();
        instance.registerEvents();
        LOG.info("Chunk Finder & Activity Inspector bereit (erlaubte Server: {})", instance.config.allowedServers);
    }

    private void registerEvents() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> guard("join", () -> {
            resetState();
            scope.evaluate(client, config.allowedServers);
            LOG.info("Server '{}': Module {}", scope.currentServer(), scope.isActive() ? "aktiv" : "inaktiv (nicht freigegeben)");
        }));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> guard("disconnect", () -> {
            resetState();
            scope.reset();
        }));
        ClientChunkEvents.CHUNK_LOAD.register((world, chunk) -> guard("chunkLoad", () -> {
            checkWorld(world);
            if (running() && config.chunkFinder.enabled) chunkFinder.onChunkLoad(chunk.getPos().toLong());
        }));
        ClientChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> guard("chunkUnload", () ->
                chunkFinder.onChunkUnload(chunk.getPos().toLong())));
        ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> guard("entityLoad", () -> {
            if (running() && config.activityInspector.enabled && config.activityInspector.itemAlarm
                    && entity instanceof ItemEntity item) {
                pendingItems.add(new PendingItem(item, now(), new int[]{10}));
            }
        }));
        ClientTickEvents.END_CLIENT_TICK.register(client -> guard("tick", () -> tick(client)));
    }

    /**
     * Dimensionswechsel (Nether/End) löst kein JOIN aus – Koordinaten würden sich sonst zwischen
     * den Welten vermischen. Deshalb bei jeder neuen ClientWorld die Daten leeren.
     */
    private void checkWorld(ClientWorld world) {
        if (world != null && world != lastWorld) {
            lastWorld = world;
            clearData();
        }
    }

    private void clearData() {
        log.clear();
        chunkFinder.clear();
        activityInspector.clear();
        pendingItems.clear();
    }

    private void resetState() {
        lastWorld = null;
        log.clear();
        chunkFinder.clear();
        activityInspector.clear();
        pendingItems.clear();
        classifier.clear();
        disabledByErrors = false;
        errorCount = 0;
    }

    // ---- Eingänge aus den Mixins ------------------------------------------------------------

    /** Vom Server gemeldete Blockänderung – wird VOR dem Anwenden aufgerufen, alter Zustand ist noch da. */
    public void onServerBlockChange(BlockPos pos, BlockState newState) {
        if (!running()) return;
        guard("blockChange", () -> {
            ClientWorld world = MinecraftClient.getInstance().world;
            if (world == null) return;
            checkWorld(world);
            BlockState old = world.getBlockState(pos);
            if (old == newState) return;
            long key = pos.asLong();
            BlockEvent ev = log.record(key, classifier.tags(old), classifier.tags(newState), now());
            if (ev == null) return;
            if (config.chunkFinder.enabled) chunkFinder.markDirty(PosKey.chunkOfBlock(key), ev.time());
            if (config.activityInspector.enabled) activityInspector.onEvent(ev);
        });
    }

    public void onExplosion(Vec3d center, float radius) {
        if (!running()) return;
        guard("explosion", () -> log.markExplosion(center.x, center.y, center.z, radius, now()));
    }

    /** Eigener Abbau: der Server bestätigt ihn später, das darf nicht als fremde Aktivität zählen. */
    public void onSelfBreak(BlockPos pos) {
        if (!running()) return;
        guard("selfBreak", () -> log.markSelf(pos.asLong(), now(), SELF_HOLD_MS));
    }

    public void onSelfInteract(BlockHitResult hit) {
        if (!running() || hit == null) return;
        guard("selfPlace", () -> {
            long t = now();
            BlockPos p = hit.getBlockPos();
            log.markSelf(p.asLong(), t, SELF_HOLD_MS);
            log.markSelf(p.offset(hit.getSide()).asLong(), t, SELF_HOLD_MS);
        });
    }

    // ---- Tick -----------------------------------------------------------------------------

    private void tick(MinecraftClient client) {
        if (!running() || client.world == null || client.player == null) return;
        checkWorld(client.world);
        long now = now();

        resolvePendingItems(now);
        if (config.chunkFinder.enabled) chunkFinder.tick(client.world, now);

        if (++tickCounter % 20 == 0) {
            log.prune(now);
            if (config.chunkFinder.enabled) chunkFinder.secondTick(client.world, now);
            if (config.activityInspector.enabled) activityInspector.secondTick(client.player, now);
        }
    }

    private void resolvePendingItems(long now) {
        if (pendingItems.isEmpty()) return;
        for (Iterator<PendingItem> it = pendingItems.iterator(); it.hasNext(); ) {
            PendingItem p = it.next();
            ItemEntity e = p.entity();
            boolean ready = !e.getStack().isEmpty();
            if (e.isRemoved() || ready || --p.ticksLeft()[0] <= 0) {
                it.remove();
                if (e.isRemoved()) continue;
                String name = ready ? e.getStack().getName().getString() : "Item";
                activityInspector.onItemSpawn(e.getX(), e.getY(), e.getZ(), name, p.time());
            }
        }
        if (pendingItems.size() > 2_000) pendingItems.subList(0, pendingItems.size() - 2_000).clear();
    }

    // ---- Hilfen ---------------------------------------------------------------------------

    private boolean running() { return scope.isActive() && !disabledByErrors; }

    private long windowMs() {
        return Math.max(config.activityInspector.windowMinutes, config.chunkFinder.activityMinutes) * 60_000L;
    }

    /** Monotone Uhr in ms – springt nicht bei Zeitumstellung. */
    static long now() { return System.nanoTime() / 1_000_000L; }

    private void guard(String where, Runnable r) {
        try {
            r.run();
        } catch (Throwable t) {
            long now = now();
            if (now - errorWindowStart > 10_000L) { errorWindowStart = now; errorCount = 0; }
            errorCount++;
            LOG.error("Fehler in {} ({}. in 10 s)", where, errorCount, t);
            if (errorCount >= 5 && !disabledByErrors) {
                disabledByErrors = true;
                LOG.error("Zu viele Fehler – Chunk Finder & Activity Inspector bis zum nächsten Beitritt pausiert");
                Notifier.post(Notifier.CHUNK_TOAST, true, true, "Obsidian: Module pausiert",
                        "Zu viele Fehler, siehe Log", net.minecraft.util.Formatting.RED);
            }
        }
    }

    // ---- Öffentliche API für GUI und Renderer ---------------------------------------------------

    public BaseFinderConfig config() { return config; }

    /** Nach Änderungen in der GUI aufrufen: prüft Werte, speichert und wendet sie sofort an. */
    public void applyConfig() {
        boolean wasScanning = running() && chunkFinderWasEnabled;
        config.sanitize();
        config.save();
        log.setWindowMs(windowMs());
        chunkFinder.setConfig(config.chunkFinder);
        activityInspector.setConfig(config.activityInspector);
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.getNetworkHandler() != null) scope.evaluate(mc, config.allowedServers);
        chunkFinderWasEnabled = config.chunkFinder.enabled;

        // Gerade eingeschaltet (oder Server neu freigegeben): bereits geladene Chunks nachholen
        if (running() && config.chunkFinder.enabled && !wasScanning && mc.player != null) {
            chunkFinder.requeueAround(mc.player.getBlockX() >> 4, mc.player.getBlockZ() >> 4, 32);
        }
        if (!config.chunkFinder.enabled) chunkFinder.clear();
        chunkFinder.reevaluateAll(now());
    }

    private boolean chunkFinderWasEnabled = true;

    public boolean isActive() { return running(); }
    public String scopeServer() { return scope.currentServer(); }
    public ChunkFinderModule chunkFinder() { return chunkFinder; }
    public ActivityInspectorModule activityInspector() { return activityInspector; }
    public int trackedEvents() { return log.size(); }
}
