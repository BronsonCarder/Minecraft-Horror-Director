package dev.horrordirector.audio.mixin;

import dev.horrordirector.audio.Probe;
import dev.horrordirector.audio.Routes;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.client.sound.SoundManager$SoundList")
abstract class SoundListMixin {
    @Shadow private Map<Identifier, Resource> foundSounds;
    @Unique private Routes<Identifier> hdAudio$routes;

    @Inject(method = "findSounds", at = @At("RETURN"))
    private void hdAudio$prepare(ResourceManager manager, CallbackInfo ci) {
        var staged = new HashMap<>(foundSounds);
        hdAudio$routes = Probe.prepare(staged, manager);
        if (hdAudio$routes.size() > 0) foundSounds = staged;
    }

    // A discarded preparation must never switch the live client's lookup table.
    @Inject(method = "reload", at = @At("HEAD"))
    private void hdAudio$reset(CallbackInfo ci) {
        // Any preloading during the handover must use the original keys.
        Probe.reset();
    }

    @Inject(method = "reload", at = @At("RETURN"))
    private void hdAudio$install(CallbackInfo ci) {
        Probe.publish(hdAudio$routes == null ? Routes.empty() : hdAudio$routes);
    }
}
