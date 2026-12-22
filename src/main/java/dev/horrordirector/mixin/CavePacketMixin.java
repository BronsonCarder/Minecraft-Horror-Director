package dev.horrordirector.mixin;

import dev.horrordirector.core.EncounterEngine;
import dev.horrordirector.fabric.HorrorDirector;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.mysterouswafle.claustrophobia.packets.ModPackets", remap = false, priority = 900)
abstract class CavePacketMixin {
    @Inject(method = "lambda$registerServer$0", at = @At("HEAD"), cancellable = true, remap = false)
    private static void hd$head(@Coerce Object payload, ServerPlayNetworking.Context ctx, CallbackInfo ci) {
        if (!HorrorDirector.beginCave(ctx.server(), EncounterEngine.HEAD)) ci.cancel();
    }

    @Inject(method = "lambda$registerServer$1", at = @At("HEAD"), cancellable = true, remap = false)
    private static void hd$miner(@Coerce Object payload, ServerPlayNetworking.Context ctx, CallbackInfo ci) {
        if (!HorrorDirector.beginCave(ctx.server(), EncounterEngine.GHOST)) ci.cancel();
    }

    @Inject(method = {"lambda$registerServer$0", "lambda$registerServer$1"}, at = @At("RETURN"),
            require = 2, remap = false)
    private static void hd$closeCave(@Coerce Object payload, ServerPlayNetworking.Context ctx, CallbackInfo ci) {
        HorrorDirector.closeCave(ctx.server());
    }
}
