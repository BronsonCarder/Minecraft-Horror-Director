package com.mrbysco.distantfriends.entity;

import com.mrbysco.distantfriends.FriendNamesCache;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.SpawnReason;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;

public class DistantFriend {
    public String chosen;
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason reason, EntityData data) {
        var candidates = FriendNamesCache.nameList;
        if (!candidates.isEmpty()) chosen = candidates.getFirst().name();
        return data;
    }
}
