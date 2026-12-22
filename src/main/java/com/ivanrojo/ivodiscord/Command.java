package com.ivanrojo.ivodiscord;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** {@code /discordlink} starts the linking flow; {@code /discordlink reload} reloads the config (ops only). */
public final class Command {
    private Command() {}

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(CommandManager.literal("discordlink")
                        .executes(context -> {
                            startLink(context.getSource().getPlayerOrThrow());
                            return 1;
                        })
                        .then(CommandManager.literal("reload")
                                .requires(source -> source.hasPermissionLevel(2))
                                .executes(context -> {
                                    IvoDiscord.loadIgnoredList();
                                    IvoDiscord.loadConfig();
                                    context.getSource().sendFeedback(() -> Text.literal("ivoDiscord recargado."), false);
                                    return 1;
                                }))));
    }

    /** Sends the Discord authorization link and tells the client to start listening for the redirect. */
    private static void startLink(ServerPlayerEntity player) {
        Text link = Text.literal("aquí").setStyle(Style.EMPTY.withColor(Formatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, IvoDiscord.config.get("OAUTH_URL").getAsString())));
        player.sendMessage(Text.literal("\nPara enlazar Discord haz click ").formatted(Formatting.BLUE)
                .append(link).append("\n"), false);
        ServerPlayNetworking.send(player, new ClientExecPayload());
    }
}
