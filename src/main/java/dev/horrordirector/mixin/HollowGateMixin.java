package dev.horrordirector.mixin;

import dev.horrordirector.fabric.HorrorDirector;
import java.util.UUID;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.spooftify.thehollow.director.EventGate", remap = false)
abstract class HollowGateMixin {
    @Inject(method = "ready", at = @At("RETURN"), cancellable = true, remap = false)
    private static void hd$hollowReady(UUID player, long dayTime, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && !HorrorDirector.hollowReady(player)) cir.setReturnValue(false);
    }

    @Inject(method = "note", at = @At("TAIL"), remap = false)
    private static void hd$hollowNote(UUID player, long dayTime, CallbackInfo ci) {
        HorrorDirector.hollowFired(player);
    }
}
