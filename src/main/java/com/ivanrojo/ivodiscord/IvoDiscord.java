package com.ivanrojo.ivodiscord;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.types.InheritanceNode;
import net.luckperms.api.track.Track;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Links Minecraft accounts with Discord accounts (OAuth2) and keeps LuckPerms groups in sync with
 * the player's Discord roles: members holding a subscriber role get the subscriber group, everyone
 * else falls back to the default group of the same track.
 */
public class IvoDiscord implements ModInitializer {
    public static final String MOD_ID = "ivodiscord";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static final Path CONFIG_DIR = Path.of("config", MOD_ID);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    static JsonObject config = new JsonObject();
    private static List<String> ignoredPlayers = new ArrayList<>();
    private static JDA jda;

    @Override
    public void onInitialize() {
        loadIgnoredList();
        loadConfig();
        Command.register();
        ClientExecPayload.register();
        ClientResponsePayload.register();

        ServerPlayNetworking.registerGlobalReceiver(ClientResponsePayload.ID,
                (payload, context) -> onAuthorizationCode(context.player(), payload.code));

        if (FabricLoader.getInstance().getEnvironmentType() == EnvType.SERVER) {
            startDiscordBot();
        }

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity player = handler.getPlayer();
            syncGroups(player.getName().getString(), player.getUuidAsString());
        });
    }

    private static void startDiscordBot() {
        String token = config.get("BOT_TOKEN").getAsString();
        if (token.isEmpty()) {
            LOGGER.error("BOT_TOKEN is empty in config/{}/config.json; Discord sync is disabled.", MOD_ID);
            return;
        }
        try {
            jda = JDABuilder.createDefault(token).build().awaitReady();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOGGER.error("Interrupted while connecting to Discord", e);
        }
    }

    // ---------------------------------------------------------------- account linking

    /** Exchanges the code off the server thread, then links the account on the server thread. */
    private void onAuthorizationCode(ServerPlayerEntity player, String code) {
        MinecraftServer server = player.getServer();
        UUID playerUuid = player.getUuid();
        CompletableFuture
                .supplyAsync(() -> {
                    try {
                        return DiscordOAuth.fetchUser(code,
                                config.get("CLIENT_ID").getAsString(),
                                config.get("CLIENT_SECRET").getAsString(),
                                config.get("REDIRECT_URI").getAsString());
                    } catch (IOException | InterruptedException e) {
                        throw new RuntimeException(e);
                    }
                })
                .whenComplete((user, error) -> server.execute(() -> {
                    ServerPlayerEntity online = server.getPlayerManager().getPlayer(playerUuid);
                    if (online == null) {
                        return;
                    }
                    if (error != null || user == null || !user.has("id")) {
                        LOGGER.warn("Discord OAuth failed for {}", online.getName().getString(), error);
                        online.sendMessage(Text.literal("No se pudo verificar tu cuenta de Discord.").formatted(Formatting.RED));
                        return;
                    }
                    linkAccount(online, user.get("id").getAsString(), user.get("username").getAsString());
                }));
    }

    private void linkAccount(ServerPlayerEntity player, String discordId, String discordName) {
        String name = player.getName().getString();
        String uuid = player.getUuidAsString();

        if (!findLinks(name, uuid).isEmpty()) {
            player.sendMessage(Text.literal("Ya hay un usuario enlazado.").formatted(Formatting.RED));
            return;
        }

        String sql = "INSERT INTO usuarios (mcuser, mcuuid, discuser, discid) VALUES (?, ?, ?, ?)";
        try (Connection conn = openDatabase(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, name);
            stmt.setString(2, uuid);
            stmt.setString(3, discordName);
            stmt.setString(4, discordId);
            if (stmt.executeUpdate() > 0) {
                player.sendMessage(Text.literal("Usuario vinculado correctamente.").formatted(Formatting.GREEN));
                syncGroups(name, uuid);
            } else {
                player.sendMessage(Text.literal("Error añadiendo tu usuario.").formatted(Formatting.RED));
            }
        } catch (SQLException e) {
            LOGGER.error("Could not store the Discord link for {}", name, e);
            player.sendMessage(Text.literal("Error añadiendo tu usuario.").formatted(Formatting.RED));
        }
    }

    // ---------------------------------------------------------------- role -> group sync

    /** Puts the player in the subscriber group if their linked Discord member has a subscriber role. */
    public void syncGroups(String playerName, String playerUuid) {
        if (jda == null || ignoredPlayers.stream().anyMatch(playerName::equalsIgnoreCase)) {
            return;
        }
        LuckPerms luckPerms = LuckPermsProvider.get();
        User lpUser = luckPerms.getUserManager().getUser(playerName);
        Guild guild = jda.getGuildById(config.get("GUILD_ID").getAsString());
        if (lpUser == null || guild == null) {
            return;
        }

        String defaultGroup = config.get("DEFAULT_GROUP").getAsString();
        List<UserData> links = findLinks(playerName, playerUuid);
        if (links.isEmpty()) {
            setTrackGroup(luckPerms, lpUser, defaultGroup);
            return;
        }

        guild.retrieveMemberById(links.get(0).getDiscId()).queue(
                member -> setTrackGroup(luckPerms, lpUser,
                        isSubscriber(member) ? config.get("SUB_GROUP").getAsString() : defaultGroup),
                error -> LOGGER.info("Discord member for {} not found in guild {}", playerName, guild.getName()));
    }

    private static boolean isSubscriber(Member member) {
        Set<String> subRoles = new HashSet<>();
        config.getAsJsonArray("SUB_ROLES").forEach(role -> subRoles.add(role.getAsString().toLowerCase()));
        return member.getRoles().stream().anyMatch(role -> subRoles.contains(role.getName().toLowerCase()));
    }

    /** Replaces whatever group the user had on {@code groupName}'s track with {@code groupName}. */
    private static void setTrackGroup(LuckPerms luckPerms, User user, String groupName) {
        Group group = luckPerms.getGroupManager().getGroup(groupName);
        if (group == null) {
            LOGGER.warn("LuckPerms group '{}' does not exist", groupName);
            return;
        }
        Optional<Track> track = luckPerms.getTrackManager().getLoadedTracks().stream()
                .filter(t -> t.getGroups().stream().anyMatch(groupName::equalsIgnoreCase))
                .findFirst();
        if (track.isEmpty()) {
            LOGGER.warn("No LuckPerms track contains group '{}'", groupName);
            return;
        }

        Set<String> trackGroups = new HashSet<>(track.get().getGroups());
        user.data().clear(node -> node instanceof InheritanceNode inheritance
                && trackGroups.contains(inheritance.getGroupName()));
        user.data().add(InheritanceNode.builder(group).build());
        luckPerms.getUserManager().saveUser(user);
        luckPerms.getMessagingService().ifPresent(messaging -> messaging.pushUserUpdate(user));
        LOGGER.info("{} -> group '{}'", user.getUsername(), groupName);
    }

    // ---------------------------------------------------------------- persistence

    private static Connection openDatabase() throws SQLException {
        return DriverManager.getConnection(config.get("URL").getAsString(),
                config.get("USER").getAsString(), config.get("PASSWORD").getAsString());
    }

    public List<UserData> findLinks(String playerName, String playerUuid) {
        List<UserData> users = new ArrayList<>();
        String sql = "SELECT * FROM usuarios WHERE mcuser = ? OR mcuuid = ?";
        try (Connection conn = openDatabase(); PreparedStatement stmt = conn.prepareStatement(sql)) {
            stmt.setString(1, playerName);
            stmt.setString(2, playerUuid);
            try (ResultSet rs = stmt.executeQuery()) {
                while (rs.next()) {
                    UserData data = new UserData();
                    data.setMcuser(rs.getString("mcuser"));
                    data.setMcuuid(rs.getString("mcuuid"));
                    data.setDiscuser(rs.getString("discuser"));
                    data.setDiscId(rs.getString("discid"));
                    users.add(data);
                }
            }
        } catch (SQLException e) {
            LOGGER.error("Database query failed for {}", playerName, e);
        }
        return users;
    }

    // ---------------------------------------------------------------- config

    public static void loadIgnoredList() {
        Path file = CONFIG_DIR.resolve("ignored.json");
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(CONFIG_DIR);
                Files.writeString(file, "[]");
            }
            List<String> list = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8),
                    new TypeToken<List<String>>() {}.getType());
            ignoredPlayers = list != null ? list : new ArrayList<>();
        } catch (IOException e) {
            LOGGER.error("Could not read {}", file, e);
            ignoredPlayers = new ArrayList<>();
        }
    }

    /** Loads config.json, adding any missing keys with their defaults so old configs keep working. */
    public static void loadConfig() {
        Path file = CONFIG_DIR.resolve("config.json");
        JsonObject loaded = new JsonObject();
        try {
            if (Files.exists(file)) {
                JsonElement json = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonElement.class);
                if (json != null) {
                    loaded = json.getAsJsonObject();
                }
            }
            for (var entry : defaultConfig().entrySet()) {
                if (!loaded.has(entry.getKey())) {
                    loaded.add(entry.getKey(), entry.getValue());
                }
            }
            Files.createDirectories(CONFIG_DIR);
            Files.writeString(file, GSON.toJson(loaded));
        } catch (IOException e) {
            LOGGER.error("Could not read {}", file, e);
        }
        config = loaded;
    }

    private static JsonObject defaultConfig() {
        JsonObject obj = new JsonObject();
        obj.addProperty("URL", "jdbc:mysql://localhost:3306/minecraft");
        obj.addProperty("USER", "");
        obj.addProperty("PASSWORD", "");
        obj.addProperty("BOT_TOKEN", "");
        obj.addProperty("GUILD_ID", "");
        obj.addProperty("CLIENT_ID", "");
        obj.addProperty("CLIENT_SECRET", "");
        obj.addProperty("REDIRECT_URI", "http://localhost:" + OAuthServer.PORT + "/callback");
        obj.addProperty("OAUTH_URL", "");
        JsonArray subRoles = new JsonArray();
        subRoles.add("sub tier 1");
        subRoles.add("sub tier 2");
        subRoles.add("sub tier 3");
        obj.add("SUB_ROLES", subRoles);
        obj.addProperty("SUB_GROUP", "suscriptor");
        obj.addProperty("DEFAULT_GROUP", "default");
        return obj;
    }
}
