package dev.horrordirector.mixin;

import dev.horrordirector.fabric.HorrorDirector;
import java.util.UUID;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.spooftify.thehollow.director.WhispererDirector", remap = false)
abstract class WhispererMixin {
    // Audio-only whispers do not call EventGate.note in 1.3.0.
    @Inject(method = "fire", at = @At("TAIL"), remap = false)
    private static void hd$whisper(ServerWorld world, ServerPlayerEntity player, @Coerce Object config,
                                   long time, UUID id, CallbackInfo ci) {
        HorrorDirector.hollowFired(id);
    }
}
