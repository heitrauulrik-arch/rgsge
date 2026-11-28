package dev.obsidian.client.basefinder.mixin;

import dev.obsidian.client.basefinder.mc.BaseFinder;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.ChunkDeltaUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.ExplosionS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Liest Blockänderungen mit, BEVOR der Client sie anwendet – so ist der alte Zustand noch bekannt.
 *
 * <p>Wichtig: Diese Methoden werden zweimal betreten. Beim ersten Mal auf dem Netty-Thread, dort wirft
 * {@code NetworkThreadUtils.forceMainThread} und plant das Paket auf dem Client-Thread neu ein. Deshalb
 * wird nur auf dem Client-Thread gearbeitet. Nichts wird verändert oder abgebrochen.
 */
@Mixin(ClientPlayNetworkHandler.class)
public abstract class ClientPlayNetworkHandlerMixin {

    @Inject(method = "onBlockUpdate", at = @At("HEAD"))
    private void obsidian$onBlockUpdate(BlockUpdateS2CPacket packet, CallbackInfo ci) {
        BaseFinder bf = BaseFinder.get();
        if (bf == null || !MinecraftClient.getInstance().isOnThread()) return;
        bf.onServerBlockChange(packet.getPos(), packet.getState());
    }

    @Inject(method = "onChunkDeltaUpdate", at = @At("HEAD"))
    private void obsidian$onChunkDeltaUpdate(ChunkDeltaUpdateS2CPacket packet, CallbackInfo ci) {
        BaseFinder bf = BaseFinder.get();
        if (bf == null || !MinecraftClient.getInstance().isOnThread()) return;
        // pos ist ein wiederverwendetes Mutable – onServerBlockChange liest es sofort aus
        packet.visitUpdates(bf::onServerBlockChange);
    }

    @Inject(method = "onExplosion", at = @At("HEAD"))
    private void obsidian$onExplosion(ExplosionS2CPacket packet, CallbackInfo ci) {
        BaseFinder bf = BaseFinder.get();
        if (bf == null || !MinecraftClient.getInstance().isOnThread()) return;
        bf.onExplosion(packet.center(), packet.radius());
    }
}
