package dev.horrordirector.audio.mixin;

import dev.horrordirector.audio.Probe;
import net.minecraft.client.sound.SoundLoader;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(SoundLoader.class)
abstract class SoundLoaderMixin {
    @ModifyVariable(method = "loadStatic(Lnet/minecraft/util/Identifier;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Identifier hdAudio$sample(Identifier id) { return Probe.route(id); }

    @ModifyVariable(method = "loadStreamed(Lnet/minecraft/util/Identifier;Z)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Identifier hdAudio$stream(Identifier id) { return Probe.route(id); }
}
