package dev.horrordirector.mixin;

import dev.horrordirector.fabric.HorrorDirector;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "dev.yeldos.echoprotocol.audio.AudioResidueManager", remap = false)
abstract class EchoAudioMixin {
    @Inject(method = "play", at = @At("RETURN"), remap = false)
    private void hd$audioPlayed(ServerPlayerEntity player, @Coerce Object config, long tick,
                               boolean forced, boolean consume, CallbackInfoReturnable<Boolean> cir) {
        if (!forced && cir.getReturnValueZ()) HorrorDirector.echoAudio(player);
    }
}
