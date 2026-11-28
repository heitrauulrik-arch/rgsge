package dev.obsidian.client.basefinder.mixin;

import dev.obsidian.client.basefinder.mc.BaseFinder;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Merkt sich eigene Abbau- und Bauaktionen, damit sie nicht als fremde Aktivität gemeldet werden. */
@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientPlayerInteractionManagerMixin {

    @Inject(method = "breakBlock", at = @At("HEAD"))
    private void obsidian$breakBlock(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        BaseFinder bf = BaseFinder.get();
        if (bf != null) bf.onSelfBreak(pos);
    }

    @Inject(method = "interactBlock", at = @At("HEAD"))
    private void obsidian$interactBlock(ClientPlayerEntity player, Hand hand, BlockHitResult hit,
                                        CallbackInfoReturnable<ActionResult> cir) {
        BaseFinder bf = BaseFinder.get();
        if (bf != null) bf.onSelfInteract(hit);
    }
}
