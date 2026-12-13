package emu.grasscutter.server.http.handlers;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.battlepass.BattlePassMobile;
import emu.grasscutter.server.game.GameSessionManager;
import emu.grasscutter.server.http.Router;
import io.javalin.config.RoutesConfig;
import io.javalin.http.Context;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

public final class BattlePassPage implements Router {
    @Override public void applyRoutes(RoutesConfig routes) {
        routes.get("/bp", ctx -> serve(ctx, "index.html", "text/html"));
        routes.get("/bp/pass.css", ctx -> serve(ctx, "pass.css", "text/css"));
        routes.get("/bp/pass.js", ctx -> serve(ctx, "pass.js", "text/javascript"));
        routes.post("/bp/session", BattlePassPage::checkout);
    }

    private static void headers(Context ctx) {
        ctx.header("Cache-Control", "no-store");
        ctx.header("X-Content-Type-Options", "nosniff");
        ctx.header("Referrer-Policy", "no-referrer");
        ctx.header("Content-Security-Policy", "default-src 'none'; connect-src 'self'; "
                + "style-src 'self'; script-src 'self'; img-src 'self' data:; "
                + "base-uri 'none'; frame-ancestors 'none'; form-action 'none'");
    }

    private static void serve(Context ctx, String file, String type) throws IOException {
        headers(ctx);
        try (var stream = BattlePassPage.class.getResourceAsStream("/html/bp/" + file)) {
            if (stream == null) { ctx.status(503); return; }
            ctx.contentType(type + "; charset=utf-8").result(stream.readAllBytes());
        }
    }

    private static void checkout(Context ctx) {
        headers(ctx);
        // Only the loopback TLS proxy sets the trusted origin. No credentials in URLs or cookies.
        String host = ctx.header("X-Asta-BP-Origin");
        if (!"127.0.0.1".equals(ctx.req().getRemoteAddr()) || host == null
                || !host.startsWith("https://") || !host.equals(ctx.header("Origin"))) {
            ctx.status(403);
            return;
        }
        var mobile = BattlePassMobile.INSTANCE;
        String key = ctx.header("X-Pass-Key");
        String action = ctx.header("X-Pass-Action");
        if (action == null || action.length() > 80 || !mobile.recognized(key)) {
            ctx.status(401).json(new BattlePassMobile.Reply("EXPIRED"));
            return;
        }
        var server = Grasscutter.getGameServer();
        if (server == null) { ctx.status(503); return; }
        try {
            var job = GameSessionManager.getLogicThread()
                    .submit(() -> mobile.handle(key, action, server::getPlayerByUid));
            ctx.json(job.get(8, TimeUnit.SECONDS));
        } catch (Exception e) {
            ctx.status(503).json(new BattlePassMobile.Reply("CHECK_STATE"));
        }
    }
}
