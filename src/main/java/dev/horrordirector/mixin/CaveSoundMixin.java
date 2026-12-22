package dev.horrordirector.mixin;

import dev.horrordirector.client.DirectorClient;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SoundSystem.class, priority = 900)
abstract class CaveSoundMixin {
    @Inject(method = "play(Lnet/minecraft/client/sound/SoundInstance;)V", at = @At("HEAD"), cancellable = true)
    private void hd$caveAudio(SoundInstance sound, CallbackInfo ci) {
        if (sound != null && DirectorClient.holds(sound.getId())) ci.cancel();
    }
}
