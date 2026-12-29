package com.ivanrojo.ivodiscord;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Server -> client: start the local OAuth callback server. Carries no data. */
public record ClientExecPayload() implements CustomPayload {
    public static final ClientExecPayload INSTANCE = new ClientExecPayload();
    public static final CustomPayload.Id<ClientExecPayload> ID =
            new CustomPayload.Id<>(Identifier.of(IvoDiscord.MOD_ID, "client_exec"));
    public static final PacketCodec<RegistryByteBuf, ClientExecPayload> CODEC = PacketCodec.unit(INSTANCE);

    @Override
    public CustomPayload.Id<ClientExecPayload> getId() {
        return ID;
    }

    public static void register() {
        PayloadTypeRegistry.playS2C().register(ID, CODEC);
    }
}
