package dev.horrordirector.mixin;

import dev.horrordirector.fabric.HorrorDirector;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.World;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "tfar.whiteenderman.WhiteEnderman", remap = false)
abstract class WhiteEndermanMixin {
    // The native chance roll passed. Returning false here lets vanilla finish adding the original.
    @Inject(method = "onEntityJoinLevel", at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC,
            target = "Ltfar/whiteenderman/WhiteEnderman;WHITE_ENDERMAN:Ljava/util/function/Supplier;",
            remap = false), cancellable = true, remap = false)
    private static void hd$beforeConversion(Entity original, World world, boolean loaded,
                                             CallbackInfoReturnable<Boolean> cir) {
        if (!loaded && world instanceof ServerWorld serverWorld &&
                !HorrorDirector.allowWhite(serverWorld, original.getUuid())) cir.setReturnValue(false);
    }
}
