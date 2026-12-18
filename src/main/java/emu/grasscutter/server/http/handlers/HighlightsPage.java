package emu.grasscutter.server.http.handlers;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.server.http.Router;
import io.javalin.config.RoutesConfig;
import io.javalin.http.Context;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.security.SecureRandom;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/** Public journal with an optional, read-only view of the requesting player's Abyss clock. */
public final class HighlightsPage implements Router {
    private static final String ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Map<String, Link> links = new ConcurrentHashMap<>();
    private record Link(WeakReference<Player> owner, long expires) {}

    public static String url(String localDomain) {
        String host = System.getProperty("astaps.publicDispatchHost", "");
        return (host.isBlank() ? localDomain : "https://" + host) + "/highlights";
    }

    public static synchronized String link(Player player) {
        long now = System.currentTimeMillis();
        links.values().removeIf(entry -> entry.expires <= now || entry.owner.get() == null
                || entry.owner.get() == player);
        String code;
        do {
            var key = new StringBuilder();
            for (int i = 0; i < 10; i++) key.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            code = key.toString();
        } while (links.containsKey(code));
        links.put(code, new Link(new WeakReference<>(player), now + TimeUnit.DAYS.toMillis(1)));
        return code;
    }

    @Override
    public void applyRoutes(RoutesConfig routes) {
        routes.get("/highlights", ctx -> serve(ctx, "index.html", "text/html"));
        routes.get("/highlights/style.css", ctx -> serve(ctx, "style.css", "text/css"));
        routes.get("/highlights/journal.js", ctx -> serve(ctx, "journal.js", "text/javascript"));
        routes.get("/highlights/rotations.json", ctx -> serve(ctx, "rotations.json", "application/json"));
        routes.get("/highlights/rotation", HighlightsPage::rotation);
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
        try (var stream = HighlightsPage.class.getResourceAsStream("/html/highlights/" + file)) {
            if (stream == null) { ctx.status(503); return; }
            ctx.contentType(type + "; charset=utf-8").result(stream.readAllBytes());
        }
    }

    private static void rotation(Context ctx) {
        headers(ctx);
        var code = ctx.header("X-Asta-Rotation");
        var entry = code != null && code.length() == 10 ? links.get(code) : null;
        var owner = entry == null ? null : entry.owner.get();
        long now = System.currentTimeMillis();
        if (owner == null || now >= entry.expires || !owner.isOnline()) {
            if (entry != null) links.remove(code, entry);
            ctx.status(401);
            return;
        }
        var snapshot = owner.getTowerManager().getRotation();
        if (snapshot == null) { ctx.status(503); return; }
        ctx.json(Map.of("scheduleId", snapshot.scheduleId(), "endsAt", snapshot.endsAt(), "now", now));
    }
}
