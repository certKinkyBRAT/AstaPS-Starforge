package emu.grasscutter.game.battlepass;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.RewardData;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.BuyBattlePassLevelReqOuterClass.BuyBattlePassLevelReq;
import emu.grasscutter.net.proto.BuyBattlePassLevelRspOuterClass.BuyBattlePassLevelRsp;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerBuyBattlePassLevelReq;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class BattlePassCheckoutTest {
    private final Customer player = new Customer();

    @Test
    void nativeLevelRequestChargesTwoThousandPerLevelAndRejectsShortBalance() throws Exception {
        var replies = new ArrayList<BasePacket>();
        var session = new GameSession(null) {
            @Override public Player getPlayer() { return BattlePassCheckoutTest.this.player; }
            @Override public void send(BasePacket packet) { replies.add(packet); }
        };
        var handler = new HandlerBuyBattlePassLevelReq();
        var request = BuyBattlePassLevelReq.newBuilder().setBuyLevel(2).build().toByteArray();
        player.balance = 4_150;
        player.pass.addPointsDirectly(10_500, true);
        handler.handle(session, new byte[0], request);
        assertEquals(2, BuyBattlePassLevelRsp.parseFrom(replies.getFirst().getData()).getBuyLevel());
        assertEquals(150, player.balance);
        assertEquals(12, player.pass.getLevel());
        assertEquals(500, player.pass.getPoint());

        handler.handle(session, new byte[0],
                BuyBattlePassLevelReq.newBuilder().setBuyLevel(1).build().toByteArray());
        assertEquals(2, replies.size());
        assertEquals(0, BuyBattlePassLevelRsp.parseFrom(replies.getLast().getData()).getBuyLevel());
        assertEquals(150, player.balance);
        assertEquals(12, player.pass.getLevel());
    }

    @Test
    void automaticHymnNeverDebitsOrGrantsChorusOnLoginOrWeeklyReset() {
        var pass = player.pass;
        player.balance = 0;
        pass.addPointsDirectly(13_500, true);
        pass.getTakenRewards().put(1, new BattlePassReward(1, 1, false));
        pass.getTakenRewards().put(2, new BattlePassReward(1, 2, true));
        for (int period : List.of(100, 100, 200)) {
            player.period = period;
            pass.setPlayer(player);
            pass.resetWeeklyProgress();
            assertTrue(pass.isPaid());
            assertFalse(pass.isChorus());
            assertEquals(0, player.balance);
            assertEquals(13, pass.getLevel());
            assertEquals(500, pass.getPoint());
            assertEquals(Set.of(1, 2), pass.getTakenRewards().keySet());
            assertTrue(player.bag.items.isEmpty());
        }
    }

    @Test
    void optionalChorusCannotResetHymnClaimsOrChargeTwice() {
        var pass = player.pass;
        pass.addPointsDirectly(47_250, true);
        pass.getTakenRewards().put(2, new BattlePassReward(1, 2, true));
        player.getNameCardList().add(210286);
        player.bag.items.put(394843, 1);
        withReward(() -> {
            player.cancel = true;
            assertFalse(pass.purchaseChorus(5000, 100));
            player.cancel = false;
            player.bag.full = true;
            assertFalse(pass.purchaseChorus(5000, 100));
            assertEquals(8000, player.balance);
            player.bag.full = false;
            assertTrue(pass.purchaseChorus(5000, 100));
            assertFalse(pass.purchaseChorus(5000, 100));
            assertTrue(pass.isChorus());
            assertEquals(3000, player.balance);
            assertEquals(50, pass.getLevel());
            assertEquals(Map.of(394843, 1, 105006, 3, 107009, 15), player.bag.items);
            player.period = 200;
            assertFalse(pass.isChorus());
            assertTrue(pass.isPaid());
            assertEquals(5000, pass.chorusPrice());
            assertTrue(pass.getTakenRewards().containsKey(2));
        });
    }

    private void login() {
        player.setSession(new GameSession(null) {
            @Override public boolean isActive() { return true; }
            @Override public boolean isConnected() { return true; }
        });
    }

    @Test
    void gnosticCommandGivesOnlyTheSenderAPrivateCode() {
        login();
        var other = new Customer();
        var command = new emu.grasscutter.command.commands.GnosticCommand();
        assertEquals(0, command.createCommandLine(player, other).execute());
        assertNull(other.message);
        String key = player.message.substring(18, 29).replace(" ", "");
        assertTrue(BattlePassMobile.INSTANCE.recognized(key), player.message);
        assertEquals("LINKED", BattlePassMobile.INSTANCE.handle(key, "LINK", uid -> player).status());
        assertFalse(BattlePassMobile.INSTANCE.recognized(key));
        assertEquals(8000, player.balance);
    }

    @Test
    void mobileCodeIsSingleUseAndBoundToLoginAndTimeout() {
        login();
        var time = new java.util.concurrent.atomic.AtomicLong();
        var page = new BattlePassMobile(time::get);
        java.util.function.IntFunction<Player> online = uid -> player;
        String code = page.issue(player);
        assertEquals("INVALID", page.handle(code, "BUY HYMN 4500 100 0 4500 5000", online).status());
        time.set(180_000);
        assertEquals("EXPIRED", page.handle(code, "LINK", online).status());
        String second = page.issue(player);
        String token = page.handle(second, "LINK", online).token();
        assertNotNull(token);
        assertEquals("EXPIRED", page.handle(second, "LINK", online).status());
        login();
        assertEquals("OFFLINE", page.handle(token, "STATE", online).status());
        token = page.handle(page.issue(player), "LINK", online).token();
        time.addAndGet(600_000);
        assertEquals("EXPIRED", page.handle(token, "STATE", online).status());
        String previous = page.issue(player);
        String fresh = page.issue(player);
        assertFalse(page.recognized(previous));
        assertEquals("OFFLINE", page.handle(fresh, "LINK", uid -> new Customer()).status());
        assertEquals(8000, player.balance);
    }

    @Test
    void browserRejectsOldHymnOrdersAndOnlyChargesForExplicitChorusOrders() {
        login();
        var page = new BattlePassMobile(() -> 1L);
        java.util.function.IntFunction<Player> online = uid -> player;
        var linked = page.handle(page.issue(player), "LINK", online);
        assertEquals(0, linked.state().hymn());
        assertEquals(5000, linked.state().chorus());
        java.util.function.Function<String, String> buy =
                order -> page.handle(linked.token(), order, online).status();
        assertEquals("INVALID", buy.apply("BUY HYMN 4500 100 0 4500 5000"));
        assertEquals("INVALID", buy.apply("BUY HYMN 0 100 0 0 5000"));
        assertEquals("INVALID", buy.apply("BUY LEVEL 2000 100 0 0 5000"));
        assertEquals("STALE", buy.apply("BUY CHORUS 5000 100 0 4500 5000"));
        assertEquals(8000, player.balance);
        assertFalse(player.pass.isChorus());
        String chorus = "BUY CHORUS 5000 100 0 0 5000";
        player.balance = 3500;
        assertEquals("FUNDS", buy.apply(chorus));
        assertEquals(3500, player.balance);
        player.balance = 5500;
        withReward(() -> assertEquals("SUCCESS", buy.apply(chorus)));
        assertEquals("STALE", buy.apply(chorus));
        assertEquals(500, player.balance);
        assertTrue(player.pass.isChorus());
        assertEquals("DISCONNECTED", buy.apply("DISCONNECT"));
        assertEquals("EXPIRED", buy.apply("STATE"));
    }

    private static void withReward(Runnable test) {
        var gson = new Gson();
        var definitions = GameData.getItemDataMap();
        var rewards = GameData.getRewardDataMap();
        var previous = new HashMap<Integer, ItemData>();
        var reward = gson.fromJson("""
                {"rewardId":1000073,"rewardItemList":[{"id":210286,"count":1},
                {"id":394843,"count":1},{"id":105006,"count":1},{"id":107009,"count":5}]}
                """, RewardData.class);
        var old = rewards.put(reward.getId(), reward);
        try {
            for (var entry : reward.getAllRewardItems()) {
                int id = entry.getId();
                String type = switch (id) {
                    case 210286 -> "MATERIAL_NAMECARD";
                    case 394843 -> "MATERIAL_FURNITURE_FORMULA";
                    default -> "MATERIAL_CONSUME";
                };
                previous.put(id, definitions.put(id, gson.fromJson("""
                        {"id":%d,"itemType":"ITEM_MATERIAL","materialType":"%s","stackLimit":2000}
                        """.formatted(id, type), ItemData.class)));
            }
            test.run();
        } finally {
            if (old == null) rewards.remove(reward.getId());
            else rewards.put(reward.getId(), old);
            previous.forEach((id, data) -> {
                if (data == null) definitions.remove(id.intValue());
                else definitions.put(id.intValue(), data);
            });
        }
    }

    private static final class Customer extends Player {
        String message;
        @Override public void dropMessage(Object text) { message = text.toString(); }
        int balance = 8000;
        int period = 100;
        boolean cancel;
        final Bag bag = new Bag(this);
        final BattlePassManager pass = new BattlePassManager(this) {
            @Override int currentPeriod() { return period; }
            @Override public void save() {}
        };
        @Override public BattlePassManager getBattlePassManager() { return pass; }
        @Override public Inventory getInventory() { return bag; }
        @Override public int getPrimogems() { return balance; }
        @Override public boolean setPrimogems(int amount) {
            if (cancel) return false;
            balance = amount;
            return true;
        }
        @Override public void sendPacket(BasePacket packet) {}
        @Override public void save() {}
    }

    private static final class Bag extends Inventory {
        final Map<Integer, Integer> items = new HashMap<>();
        boolean full;

        Bag(Player player) { super(player); }

        @Override public int getItemCountById(int id) { return items.getOrDefault(id, 0); }

        @Override
        public InventoryAddResult addItems(Collection<GameItem> grant, ActionReason reason,
                InventoryAddPolicy policy, BooleanSupplier authorize, Runnable confirmed) {
            assertEquals(InventoryAddPolicy.ALL_OR_NOTHING, policy);
            if (full) return InventoryAddResult.rejected(grant, InventoryAddResult.Status.CAPACITY_FULL);
            if (!authorize.getAsBoolean()) {
                return InventoryAddResult.rejected(grant, InventoryAddResult.Status.AUTHORIZATION_FAILED);
            }
            confirmed.run();
            var result = new ArrayList<InventoryAddResult.Entry>();
            for (var item : grant) {
                items.merge(item.getItemId(), item.getCount(), Integer::sum);
                result.add(new InventoryAddResult.Entry(item.getItemId(), item.getCount(),
                        item.getCount(), InventoryAddResult.Status.ADDED));
            }
            return new InventoryAddResult(result);
        }
    }
}
