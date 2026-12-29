package com.ivanrojo.ivodiscord;

/** A row of the {@code usuarios} table: one Minecraft account linked to one Discord account. */
public record DiscordLink(String minecraftName, String minecraftUuid, String discordName, String discordId) {}
