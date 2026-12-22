package com.ivanrojo.ivodiscord;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;

import java.io.IOException;

public class IvoDiscordClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(ClientExecPayload.ID,
                (payload, context) -> MinecraftClient.getInstance().execute(this::waitForAuthorizationCode));
    }

    /** Starts the local callback server and forwards the authorization code to the Minecraft server. */
    private void waitForAuthorizationCode() {
        try {
            OAuthServer server = new OAuthServer();
            server.getCodeFuture().thenAccept(code -> MinecraftClient.getInstance().execute(
                    () -> ClientPlayNetworking.send(new ClientResponsePayload(code))));
        } catch (IOException e) {
            IvoDiscord.LOGGER.error("Could not start the OAuth callback server on port {}", OAuthServer.PORT, e);
        }
    }
}
