package dev.horrordirector.mixin;

import dev.horrordirector.core.Profile;
import dev.horrordirector.fabric.HorrorDirector;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.mars.serversidehorror.CommonClass", remap = false, priority = 900)
abstract class ServerHorrorMixin {
    @Shadow(remap = false) public static Map<ServerPlayerEntity,Integer> FAKE_PLAYERS;
    @Shadow(remap = false) public static Map<ServerPlayerEntity,Integer> FAKE_JOINERS;
    @Shadow(remap = false) public static Map<BlockPos,ServerPlayerEntity> TORCHES_TO_BE_BROKEN;
    @Shadow(remap = false) public static Map<BlockPos,ServerPlayerEntity> TORCHES_TO_BE_REPLACED;
    @Shadow(remap = false) public static Map<BlockPos,ServerPlayerEntity> BLOCKS_TO_BE_MINED_FAKE;
    @Shadow(remap = false) public static Map<BlockPos,ServerPlayerEntity> BLOCKS_TO_BE_STEPPED_ON_FAKE;

    @Unique private static boolean hd$owned(Iterable<ServerPlayerEntity> players, MinecraftServer server) {
        for (var player : players) if (player != null && player.getServer() == server) return true;
        return false;
    }

    @Unique private static boolean hd$visiting(MinecraftServer server) {
        return hd$owned(FAKE_PLAYERS.keySet(), server) || hd$owned(FAKE_JOINERS.keySet(), server);
    }

    @Unique private static boolean hd$queued(MinecraftServer server) {
        return hd$owned(TORCHES_TO_BE_BROKEN.values(), server) || hd$owned(TORCHES_TO_BE_REPLACED.values(), server)
                || hd$owned(BLOCKS_TO_BE_MINED_FAKE.values(), server) || hd$owned(BLOCKS_TO_BE_STEPPED_ON_FAKE.values(), server);
    }

    // Only the configured random fake-join path uses this overload. Keep its chat
    // text and leave the command and seen-player overload (last argument boolean) alone.
    @ModifyVariable(method = "addFakeJoiner(Lnet/minecraft/server/MinecraftServer;Ljava/lang/String;Ljava/lang/String;)Z",
            at = @At("HEAD"), argsOnly = true, ordinal = 0, remap = false)
    private static String hd$joinName(String original, MinecraftServer server, String name, String dialogue) {
        return HorrorDirector.castName(server, Profile.VISITORS, original);
    }

    @Inject(method = "spawnFakePlayer", at = @At("HEAD"), cancellable = true, remap = false)
    private static void hd$visitor(CallbackInfo ci) {
        if (!HorrorDirector.serverReady(Profile.VISITORS, ci.getId())) ci.cancel();
    }

    @Inject(method = "spawnFakePlayer", at = @At("TAIL"), remap = false)
    private static void hd$appeared(CallbackInfo ci) {
        HorrorDirector.serverStarted(Profile.VISITORS, ServerHorrorMixin::hd$visiting);
    }

    @Inject(method = "addFakeJoiner(Lnet/minecraft/server/MinecraftServer;Ljava/lang/String;Ljava/lang/String;)Z",
            at = @At("HEAD"), cancellable = true, remap = false)
    private static void hd$scriptedJoin(MinecraftServer server, String name, String dialogue,
                                        CallbackInfoReturnable<Boolean> cir) {
        if (!HorrorDirector.scriptedJoinAvailable(server)
                || !HorrorDirector.serverReady(Profile.VISITORS,cir.getId())) cir.setReturnValue(false);
    }

    @Inject(method = "addFakeJoiner(Lnet/minecraft/server/MinecraftServer;Ljava/lang/String;Z)Z",
            at = @At("HEAD"), cancellable = true, remap = false)
    private static void hd$join(CallbackInfoReturnable<Boolean> cir) {
        if (!HorrorDirector.serverReady(Profile.VISITORS, cir.getId())) cir.setReturnValue(false);
    }

    @Inject(method = {"addFakeJoiner(Lnet/minecraft/server/MinecraftServer;Ljava/lang/String;Z)Z",
            "addFakeJoiner(Lnet/minecraft/server/MinecraftServer;Ljava/lang/String;Ljava/lang/String;)Z"},
            at = @At("TAIL"), require = 2, remap = false)
    private static void hd$joined(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) HorrorDirector.serverStarted(Profile.VISITORS, ServerHorrorMixin::hd$visiting);
    }

    @Inject(method = {"breakTorches", "replaceTorches", "fakeMining", "fakeSteps", "particleJumpScare", "startFire"},
            at = @At("HEAD"), cancellable = true, require = 6, remap = false)
    private static void hd$scare(CallbackInfo ci) {
        if (!HorrorDirector.serverReady(Profile.SCARES, ci.getId())) ci.cancel();
    }

    // Earlier returns indicate failed selection. The queues can span many server ticks.
    @Inject(method = {"breakTorches", "replaceTorches", "fakeMining", "fakeSteps"},
            at = @At("TAIL"), require = 4, remap = false)
    private static void hd$enqueued(CallbackInfo ci) {
        HorrorDirector.serverStarted(Profile.SCARES, ServerHorrorMixin::hd$queued);
    }

    @Inject(method = {"particleJumpScare", "startFire"}, at = @At("TAIL"), require = 2, remap = false)
    private static void hd$fired(CallbackInfo ci) {
        HorrorDirector.serverStarted(Profile.SCARES, null);
    }

    @Inject(method = {"placeHead", "placeSign", "playScarySound"},
            at = @At("HEAD"), cancellable = true, require = 3, remap = false)
    private static void hd$placement(CallbackInfoReturnable<Boolean> cir) {
        if (!HorrorDirector.serverReady(Profile.SCARES, cir.getId())) cir.setReturnValue(false);
    }

    @Inject(method = "hitPlayerLightning", at = @At("HEAD"), cancellable = true, remap = false)
    private static void hd$lightning(CallbackInfoReturnable<Boolean> cir) {
        // A false result tells the native queue to retry on every tick. Consume a denied request.
        if (!HorrorDirector.serverReady(Profile.SCARES, cir.getId())) cir.setReturnValue(true);
    }

    @Inject(method = {"placeHead", "placeSign", "playScarySound", "hitPlayerLightning"},
            at = @At("RETURN"), require = 4, remap = false)
    private static void hd$success(CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) HorrorDirector.serverStarted(Profile.SCARES, null);
    }
}
