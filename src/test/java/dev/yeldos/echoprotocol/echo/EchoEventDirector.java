package dev.yeldos.echoprotocol.echo;

import net.minecraft.server.network.ServerPlayerEntity;

public final class EchoEventDirector {
    private boolean canRunEvent(ServerPlayerEntity player, String state, Integer config) { return false; }
    private void registerEcho(ServerPlayerEntity player, String echo) {}
    public boolean nativeVeto() { return canRunEvent(null, "", 1); }
}
