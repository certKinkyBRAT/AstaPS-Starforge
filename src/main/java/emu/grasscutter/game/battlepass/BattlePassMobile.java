package emu.grasscutter.game.battlepass;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.server.game.GameSession;
import java.lang.ref.WeakReference;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntFunction;
import java.util.function.LongSupplier;

/** A one-use chat code delegates access only to this login's two Battle Pass purchases. */
public final class BattlePassMobile {
    public static final BattlePassMobile INSTANCE = new BattlePassMobile(System::currentTimeMillis);
    private static final String ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();
    private final LongSupplier clock;
    private final Map<String, Link> links = new ConcurrentHashMap<>();
    private record Link(int uid, WeakReference<GameSession> login, long expires, boolean pairing) {}

    public record State(int uid, int level, int period, int balance, int hymn, int chorus) {}
    public record Reply(String status, String token, State state) {
        public Reply(String status) { this(status, null, null); }
    }

    BattlePassMobile(LongSupplier clock) {
        this.clock = clock;
    }

    public synchronized String issue(Player sender) {
        long now = clock.getAsLong();
        links.values().removeIf(link -> link.expires <= now || link.uid == sender.getUid()
                || link.login.get() == null);
        String code;
        do {
            var b = new StringBuilder();
            for (int i = 0; i < 10; i++) b.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            code = b.toString();
        } while (links.containsKey(code));
        links.put(code, new Link(sender.getUid(), new WeakReference<>(sender.getSession()),
                now + 180_000, true));
        return code;
    }

    // Reject unknown credentials on the HTTP thread before scheduling any game work.
    public boolean recognized(String key) {
        if (key == null || key.length() > 44) return false;
        Link link = links.get(key);
        return link != null && link.expires > clock.getAsLong();
    }

    private static State state(Player player) {
        var pass = player.getBattlePassManager();
        return new State(player.getUid(), pass.getLevel(), pass.currentPeriod(), player.getPrimogems(),
                0, pass.chorusPrice());
    }

    /** Called on the game logic thread. Never accept an account ID or arbitrary command. */
    public synchronized Reply handle(String key, String action, IntFunction<Player> online) {
        if (!recognized(key)) return new Reply("EXPIRED");
        var link = links.get(key);
        if (action == null || link.pairing != action.equals("LINK")) return new Reply("INVALID");
        var player = online.apply(link.uid);
        var session = link.login.get();
        if (player == null || session == null || session != player.getSession()
                || player.getUid() != link.uid || !session.isActive() || !session.isConnected()
                || player.getBattlePassManager() == null) {
            links.remove(key);
            return new Reply("OFFLINE");
        }
        if (link.pairing) {
            links.remove(key);
            byte[] bytes = new byte[32];
            RANDOM.nextBytes(bytes);
            String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            links.put(token, new Link(link.uid, link.login, clock.getAsLong() + 600_000, false));
            return new Reply("LINKED", token, state(player));
        }
        if (action.equals("DISCONNECT")) {
            links.remove(key);
            return new Reply("DISCONNECTED");
        }
        var before = state(player);
        if (action.equals("STATE")) return new Reply("OK", null, before);

        // Require the exact quote presented on the confirmation screen.
        var parts = action.split(" ", -1);
        if (parts.length != 7 || !parts[0].equals("BUY")
                || !parts[1].equals("CHORUS"))
            return new Reply("INVALID");
        int price = before.chorus;
        String quote = "BUY " + parts[1] + " " + price + " " + before.period + " "
                + before.level + " " + before.hymn + " " + before.chorus;
        if (price <= 0 || !quote.equals(action)) return new Reply("STALE", null, before);
        if (before.balance < price) return new Reply("FUNDS", null, before);
        boolean bought = player.getBattlePassManager().purchaseChorus(price, before.period);
        return new Reply(bought ? "SUCCESS" : "DECLINED", null, state(player));
    }
}
