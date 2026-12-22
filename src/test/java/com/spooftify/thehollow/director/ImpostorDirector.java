package com.spooftify.thehollow.director;

import com.spooftify.thehollow.config.HollowConfig;
import net.minecraft.server.network.ServerPlayerEntity;

public final class ImpostorDirector {
    private static String pickName(ServerPlayerEntity player, HollowConfig config) {
        if (!config.impostorName.isBlank()) return config.impostorName;
        return config.impostorUseOtherPlayerName ? "Other" : "Self";
    }
    public static String select(HollowConfig config) { return pickName(null, config); }
}
