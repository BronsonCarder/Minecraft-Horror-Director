package dev.horrordirector.mixin;

import dev.horrordirector.fabric.HorrorDirector;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.ancientbuilders.mod.guide.GuideVoice", remap = false)
abstract class GuideVoiceMixin {
    // In 0.5.2-dev a single player send is immediately followed by the only return.
    @Inject(method = "sendGuideLine", at = @At("TAIL"), remap = false)
    private static void hd$guideSent(ServerPlayerEntity player, CallbackInfo ci) {
        HorrorDirector.guideSent(player);
    }
}
