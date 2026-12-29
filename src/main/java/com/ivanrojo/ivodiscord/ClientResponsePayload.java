package com.ivanrojo.ivodiscord;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * Client -> server: the OAuth2 authorization code captured by the client's local callback.
 * The server exchanges it for the Discord identity, so the client never sees the client secret
 * and cannot claim someone else's Discord account.
 */
public record ClientResponsePayload(String code) implements CustomPayload {
    public static final CustomPayload.Id<ClientResponsePayload> ID =
            new CustomPayload.Id<>(Identifier.of(IvoDiscord.MOD_ID, "client_response"));
    public static final PacketCodec<RegistryByteBuf, ClientResponsePayload> CODEC =
            PacketCodecs.STRING.<RegistryByteBuf>cast().xmap(ClientResponsePayload::new, ClientResponsePayload::code);

    @Override
    public CustomPayload.Id<ClientResponsePayload> getId() {
        return ID;
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(ID, CODEC);
    }
}
