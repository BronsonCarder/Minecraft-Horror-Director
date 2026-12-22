package dev.horrordirector.mixin;

import dev.horrordirector.fabric.HorrorDirector;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.yeldos.echoprotocol.echo.EchoEventDirector", remap = false, priority = 900)
abstract class EchoDirectorMixin {
    // Both automatic paths consult this after maintenance, before selection and rescheduling.
    @Inject(method = "canRunEvent", at = @At("RETURN"), cancellable = true, remap = false)
    private void hd$echoReady(ServerPlayerEntity player, @Coerce Object state, @Coerce Object config,
                              CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && !HorrorDirector.echoReady(player)) cir.setReturnValue(false);
    }

    @Inject(method = "registerEcho", at = @At("TAIL"), remap = false)
    private void hd$registered(ServerPlayerEntity player, @Coerce Object echo, CallbackInfo ci) {
        if (echo instanceof Entity entity) HorrorDirector.echoRegistered(player, entity.getUuid());
    }
}
