package dev.horrordirector.mixin;

import dev.horrordirector.fabric.HorrorDirector;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.SpawnHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = SpawnHelper.class, priority = 900)
abstract class NaturalSpawnMixin {
    @Inject(method = "isValidSpawn", at = @At("RETURN"), cancellable = true)
    private static void hd$natural(ServerWorld world, MobEntity mob, double squaredDistance,
                                   CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && !HorrorDirector.allowNatural(world, mob)) cir.setReturnValue(false);
    }
}
