package dev.horrordirector.client;

import dev.horrordirector.core.EncounterEngine;
import dev.horrordirector.fabric.CaveAudio;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.util.Identifier;

public final class DirectorClient implements ClientModInitializer {
    private static volatile boolean held;

    @Override public void onInitializeClient() {
        ClientPlayConnectionEvents.INIT.register((handler, client) -> held = false);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> held = false);
        ClientPlayNetworking.registerGlobalReceiver(CaveAudio.ID, (payload, context) -> held = payload.held());
    }

    public static boolean holds(Identifier id) {
        return held && EncounterEngine.caveSound(id.getNamespace(), id.getPath());
    }
}
