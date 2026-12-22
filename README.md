# Cobblemon Discord Link

![Java 21](https://img.shields.io/badge/Java-21-orange) ![Fabric](https://img.shields.io/badge/Fabric-1.21.1-blue) ![License: MIT](https://img.shields.io/badge/License-MIT-green)

A Fabric mod that links Minecraft accounts to Discord accounts through **OAuth2** and keeps **LuckPerms** permission groups in sync with the player's **Discord roles**.

It ran in production for a year on a Cobblemon server with **~150 concurrent players**, where it automatically gave in-game perks to players who held a subscriber role on the community's Discord.

## Features

- `/discordlink` opens Discord's authorization page; the account is linked once the player approves, without leaving the game for more than a click.
- Linked accounts are stored in **MySQL** (prepared statements).
- On every join, a **Discord bot (JDA)** looks the player up in the guild and moves them to the right LuckPerms group on the track (subscriber or default). Changes are pushed to other servers through LuckPerms' messaging service.
- Configurable subscriber roles, group names and ignore list; config is hot-reloadable with `/discordlink reload`.

## How it works

```mermaid
sequenceDiagram
    participant P as Player (client mod)
    participant S as Minecraft server
    participant D as Discord

    P->>S: /discordlink
    S-->>P: clickable OAuth URL + "start listening" packet
    P->>P: start local callback server (localhost:7080)
    P->>D: authorize in browser
    D-->>P: redirect to /callback?code=...
    P->>S: authorization code (custom packet)
    S->>D: exchange code for token (client secret stays on the server)
    S->>D: GET /users/@me
    S->>S: store link in MySQL, sync LuckPerms group
    S-->>P: "Usuario vinculado correctamente"
```

The **client** only captures the authorization code. The **server** does the token exchange and reads the Discord identity itself, so the client secret never ships to players and a modified client cannot claim someone else's Discord account.

## Tech

Java 21 · Fabric API · Minecraft networking (custom payloads, client/server split) · JDA 5 · LuckPerms API · NanoHTTPD · `java.net.http` · MySQL / JDBC · Gson · Gradle (Loom + Shadow)

## Configuration

`config/ivodiscord/config.json` is created on first start; missing keys are filled with defaults.

| Key | Description |
| --- | --- |
| `URL`, `USER`, `PASSWORD` | JDBC connection to the MySQL database |
| `BOT_TOKEN`, `GUILD_ID` | Discord bot token and the guild to read roles from |
| `CLIENT_ID`, `CLIENT_SECRET` | Discord OAuth2 application credentials |
| `REDIRECT_URI` | Must match the app's redirect, default `http://localhost:7080/callback` |
| `OAUTH_URL` | Authorization URL shown to players (`identify` scope) |
| `SUB_ROLES` | Discord role names that grant the subscriber group |
| `SUB_GROUP`, `DEFAULT_GROUP` | LuckPerms groups (must belong to the same track) |

`config/ivodiscord/ignored.json` holds a list of player names that are never synced (e.g. staff).

Expected table:

```sql
CREATE TABLE usuarios (
  mcuser   VARCHAR(16) NOT NULL,
  mcuuid   CHAR(36)    NOT NULL PRIMARY KEY,
  discuser VARCHAR(64) NOT NULL,
  discid   VARCHAR(32) NOT NULL
);
```

## Building

```bash
./gradlew build   # jar in build/libs/
```

Install the jar on the server **and** on clients (the client half handles the OAuth redirect). LuckPerms is required on the server.

## License

MIT
