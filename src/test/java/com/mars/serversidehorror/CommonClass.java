package com.mars.serversidehorror;

import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;

/** Test-only method shapes. No mod implementation or assets. */
public class CommonClass {
    public static Map<ServerPlayerEntity,Integer> FAKE_PLAYERS = Map.of(), FAKE_JOINERS = Map.of();
    public static Map<BlockPos,ServerPlayerEntity> TORCHES_TO_BE_BROKEN = Map.of(), TORCHES_TO_BE_REPLACED = Map.of(),
            BLOCKS_TO_BE_MINED_FAKE = Map.of(), BLOCKS_TO_BE_STEPPED_ON_FAKE = Map.of();
    public static void spawnFakePlayer(ServerPlayerEntity p, String name, int n, boolean look) {}
    public static boolean addFakeJoiner(MinecraftServer server, String name, boolean talk) { return true; }
    public static boolean addFakeJoiner(MinecraftServer server, String name, String text) { return false; }
    public static void breakTorches(ServerPlayerEntity p, int min, int max) {}
    public static void replaceTorches(ServerPlayerEntity p, int min, int max) {}
    public static void fakeMining(ServerPlayerEntity p) {}
    public static void fakeSteps(ServerPlayerEntity p) {}
    public static void particleJumpScare(ServerPlayerEntity p) {}
    public static void startFire(ServerPlayerEntity p, int size) {}
    public static boolean placeHead(ServerPlayerEntity p, String name, int min, int max) { return true; }
    public static boolean placeSign(ServerPlayerEntity p, int min, int max) { return false; }
    public static boolean playScarySound(ServerPlayerEntity p, int sound) { return true; }
    public static boolean hitPlayerLightning(ServerPlayerEntity p) { return false; }
}
