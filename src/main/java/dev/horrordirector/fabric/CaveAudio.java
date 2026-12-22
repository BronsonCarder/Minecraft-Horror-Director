package dev.horrordirector.fabric;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** A server may hold new Claustrophobia cues. Clients never control scheduler state. */
public record CaveAudio(boolean held) implements CustomPayload {
    public static final Id<CaveAudio> ID = new Id<>(Identifier.of("horrordirector", "cave_audio"));
    public static final PacketCodec<RegistryByteBuf,CaveAudio> CODEC =
            PacketCodec.tuple(PacketCodecs.BOOL, CaveAudio::held, CaveAudio::new);

    @Override public Id<CaveAudio> getId() { return ID; }
}
