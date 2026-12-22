package dev.horrordirector.mixin;

import dev.horrordirector.core.Profile;
import dev.horrordirector.fabric.HorrorDirector;
import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.spooftify.thehollow.director.ImpostorDirector", remap = false, priority = 900)
abstract class ImpostorNameMixin {
    // The configured fixed name returns before this point. Only replace the dynamic
    // choice. The mod stores the result once and reuses it until the impostor leaves.
    @Inject(method = "pickName", at = @At(value = "FIELD", remap = false,
            target = "Lcom/spooftify/thehollow/config/HollowConfig;impostorUseOtherPlayerName:Z"),
            remap = false, cancellable = true)
    private static void hd$impostorName(ServerPlayerEntity player, @Coerce Object config,
                                        CallbackInfoReturnable<String> cir) {
        String chosen = HorrorDirector.castName(player == null ? null : player.getServer(), Profile.HOLLOW, null);
        if (chosen != null) cir.setReturnValue(chosen);
    }
}
