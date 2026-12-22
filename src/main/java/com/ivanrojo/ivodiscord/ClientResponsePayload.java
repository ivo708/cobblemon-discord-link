package com.ivanrojo.ivodiscord;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * Client -> server: the OAuth2 authorization code captured by the client's local callback.
 * The server exchanges it for the Discord identity, so the client never sees the client secret
 * and cannot claim someone else's Discord account.
 */
public class ClientResponsePayload implements CustomPayload {
    public static final CustomPayload.Id<ClientResponsePayload> ID =
            new CustomPayload.Id<>(Identifier.of(IvoDiscord.MOD_ID, "client_response"));

    final String code;

    public ClientResponsePayload(String code) {
        this.code = code;
    }

    public ClientResponsePayload(PacketByteBuf buf) {
        this.code = buf.readString();
    }

    public void write(PacketByteBuf buf) {
        buf.writeString(code);
    }

    @Override
    public CustomPayload.Id<ClientResponsePayload> getId() {
        return ID;
    }

    public static class Codec implements PacketCodec<RegistryByteBuf, ClientResponsePayload> {
        @Override
        public void encode(RegistryByteBuf buf, ClientResponsePayload payload) {
            payload.write(buf);
        }

        @Override
        public ClientResponsePayload decode(RegistryByteBuf buf) {
            return new ClientResponsePayload(buf);
        }
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(ID, new Codec());
    }
}
