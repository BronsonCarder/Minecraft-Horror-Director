package dev.horrordirector.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.horrordirector.fabric.HorrorDirector;
import java.util.List;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.SpawnReason;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.mrbysco.distantfriends.entity.DistantFriend", remap = false, priority = 900)
abstract class FriendNamesMixin {
    // Optional target, so list both the development and intermediary names explicitly.
    @ModifyExpressionValue(method = {"initialize", "method_5943"}, remap = false, require = 1,
            at = @At(value = "FIELD", remap = false,
                    target = "Lcom/mrbysco/distantfriends/FriendNamesCache;nameList:Ljava/util/List;"))
    private List<?> hd$friendNames(List<?> original, ServerWorldAccess world, LocalDifficulty difficulty,
                                   SpawnReason reason, EntityData data) {
        return reason == SpawnReason.NATURAL
                ? HorrorDirector.friendNames(world.toServerWorld().getServer(), original) : original;
    }
}
