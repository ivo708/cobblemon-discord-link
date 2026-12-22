package com.ivanrojo.ivodiscord;

import fi.iki.elonen.NanoHTTPD;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Tiny HTTP server started on the player's machine to receive Discord's OAuth2 redirect.
 * It only captures the authorization code; the token exchange happens on the Minecraft server.
 */
public class OAuthServer extends NanoHTTPD {
    public static final int PORT = 7080;

    private final CompletableFuture<String> codeFuture = new CompletableFuture<>();

    public OAuthServer() throws IOException {
        super(PORT);
        start(SOCKET_READ_TIMEOUT, false);
        IvoDiscord.LOGGER.info("OAuth callback listening on http://localhost:{}/callback", PORT);
    }

    public CompletableFuture<String> getCodeFuture() {
        return codeFuture;
    }

    @Override
    public Response serve(IHTTPSession session) {
        Map<String, List<String>> params = session.getParameters();
        if (!session.getUri().equals("/callback") || !params.containsKey("code")) {
            return newFixedLengthResponse("<html><body><h1>Servidor OAuth activo</h1></body></html>");
        }

        codeFuture.complete(params.get("code").get(0));
        // Stop after the response has been sent.
        CompletableFuture.runAsync(this::stop);
        return newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", SUCCESS_PAGE);
    }

    private static final String SUCCESS_PAGE = """
            <!DOCTYPE html>
            <html lang="es">
              <head>
                <meta charset="UTF-8">
                <title>Autenticación completada</title>
                <style>
                  body { background:#5865f2; margin:0; height:100vh; display:flex; align-items:center;
                         justify-content:center; font-family:Arial, sans-serif; color:#fff; }
                  .card { text-align:center; background:rgba(0,0,0,.45); padding:32px 40px; border-radius:12px; }
                  h1 { margin:0 0 8px; }
                </style>
              </head>
              <body>
                <div class="card">
                  <h1>Autenticación completada</h1>
                  <p>Vuelve al juego, el proceso se completará automáticamente.</p>
                </div>
              </body>
            </html>
            """;
}
