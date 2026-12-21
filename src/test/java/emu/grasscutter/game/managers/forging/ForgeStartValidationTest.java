package emu.grasscutter.game.managers.forging;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.ForgeData;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.ForgeStartReqOuterClass.ForgeStartReq;
import emu.grasscutter.net.proto.ForgeStartRspOuterClass.ForgeStartRsp;
import emu.grasscutter.net.proto.PlayerDataNotifyOuterClass.PlayerDataNotify;
import emu.grasscutter.net.proto.PlayerPropNotifyOuterClass.PlayerPropNotify;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.packet.send.PacketPlayerDataNotify;
import emu.grasscutter.server.packet.send.PacketPlayerPropNotify;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class ForgeStartValidationTest {
    private static final int RECIPE = 981001;
    private TestPlayer player;
    private ForgingManager manager;
    private ForgeData original;

    @BeforeEach
    void setUp() {
        original = GameData.getForgeDataMap().get(RECIPE);
        player = new TestPlayer();
        manager = new ForgingManager(player);
    }

    @AfterEach
    void restore() {
        if (original == null) GameData.getForgeDataMap().remove(RECIPE);
        else GameData.getForgeDataMap().put(RECIPE, original);
    }

    @Test
    void fourFullMysticOreOrdersAtZeroPointsStillChargeMaterialsAndTakeFiveSecondsEach()
            throws Exception {
        var recipe =
                new Gson()
                        .fromJson(
                                """
                                {"id":981001,"resultItemId":104013,"resultItemCount":1,
                                "queueNum":10,"forgePoint":10000,"forgeTime":180,"scoinCost":50,
                                "materialItems":[{"id":101003,"count":4}],"isDefaultShow":true}
                                """,
                                ForgeData.class);
        GameData.getForgeDataMap().put(RECIPE, recipe);
        player.points = 0;
        assertEquals(50, recipe.getScoinCost());
        assertEquals(Retcode.RET_FORGE_QUEUE_CAPACITY_VALUE, start(101));
        for (int i = 0; i < 4; i++) {
            assertEquals(Retcode.RET_SUCC_VALUE, start(100));
            var order = player.getActiveForges().getLast();
            assertEquals(0, order.getFinishedCount(order.getStartTime() + 4));
            assertEquals(1, order.getFinishedCount(order.getStartTime() + 5));
            assertEquals(500, order.getTotalFinishTimestamp() - order.getStartTime());
        }
        assertEquals(0, player.points);
        assertEquals(400, player.inventory.paidCount);
        assertEquals(Retcode.RET_FORGE_QUEUE_FULL_VALUE, start(1));
    }

    @Test
    void savedOreRollsSurvivePartialClaimsAndLegacyOrdersRetainTheirPrices() {
        var gson = new Gson();
        var recipe = gson.fromJson(
                """
                {"resultItemId":104013,"resultItemCount":1,"scoinCost":50}
                """, ForgeData.class);
        var order = new ActiveForgeData();
        order.setCount(100);
        order.quote(recipe, new java.util.Random(17));
        var restored = gson.fromJson(gson.toJson(order), ActiveForgeData.class);
        var remainder = new ActiveForgeData();
        remainder.setCount(63);
        remainder.carryOver(restored, 37);
        assertEquals(order.output(100, 1), restored.output(37, 1) + remainder.output(63, 1));
        for (int i = 1; i <= 100; i++) {
            int units = restored.output(i, 1) - restored.output(i - 1, 1);
            assertTrue(units >= 2 && units <= 5);
        }
        assertEquals(50, remainder.refundPerCraft(50));
        var legacy = new ActiveForgeData();
        assertEquals(50, legacy.refundPerCraft(50));
        var prepaid = gson.fromJson("{\"paidMoraPerCraft\":250}", ActiveForgeData.class);
        assertEquals(250, prepaid.refundPerCraft(50));
        assertEquals(6, legacy.output(1, 6));
    }

    @Test
    void exhaustedPointsAllowAllRecipes()
            throws Exception {
        var prop = PlayerProperty.PROP_PLAYER_FORGE_POINT;
        player.points = 0;
        player.getProperties().put(prop.getId(), 0);
        var login = PlayerDataNotify.parseFrom(new PacketPlayerDataNotify(player).getData());
        var update = PlayerPropNotify.parseFrom(new PacketPlayerPropNotify(player, prop).getData());
        assertEquals(1_000_000, login.getPropMapOrThrow(prop.getId()).getVal());
        assertEquals(1_000_000, update.getPropMapOrThrow(prop.getId()).getIval());
        assertEquals(0, player.getProperty(prop));
        register(true);
        assertEquals(Retcode.RET_SUCC_VALUE, start(1));
    }

    @Test
    void enforcesAuthoredBatchSizeBeforeCharging() throws Exception {
        register(true);
        for (int count : new int[] {0, 6, -1}) {
            assertEquals(Retcode.RET_FORGE_QUEUE_CAPACITY_VALUE, start(count));
        }
        assertEquals(0, player.inventory.paidCount);
        assertEquals(100, player.points);
        assertTrue(player.getActiveForges().isEmpty());

        assertEquals(Retcode.RET_SUCC_VALUE, start(5));
        assertEquals(5, player.inventory.paidCount);
        assertEquals(100, player.points);
        assertEquals(5, player.getActiveForges().getFirst().getCount());
    }

    @Test
    void aLearnedBlueprintStillNeedsTheAuthoredAdventureRank() throws Exception {
        register(false);
        assertEquals(Retcode.RET_FORGE_IS_LOCKED_VALUE, start(1));
        assertTrue(manager.unlockForgingBlueprint(RECIPE));
        player.rank = 9;
        assertEquals(Retcode.RET_FORGE_IS_LOCKED_VALUE, start(1));
        assertEquals(0, player.inventory.paidCount);

        player.rank = 15;
        assertEquals(Retcode.RET_SUCC_VALUE, start(1));
        assertEquals(1, player.inventory.paidCount);
    }

    private void register(boolean defaultShow) {
        var recipe =
                new Gson()
                        .fromJson(
                                """
                                {"id":981001,"queueNum":5,"forgePoint":3,"playerLevel":10,
                                "forgeTime":120,"materialItems":[{"id":101001,"count":2}],"isDefaultShow":%s}
                                """
                                        .formatted(defaultShow),
                                ForgeData.class);
        GameData.getForgeDataMap().put(RECIPE, recipe);
    }

    private int start(int count) throws Exception {
        player.sent.clear();
        manager.handleForgeStartReq(
                ForgeStartReq.newBuilder().setForgeId(RECIPE).setForgeCount(count).build());
        var response = player.sent.getLast();
        assertEquals(PacketOpcodes.ForgeStartRsp, response.getOpcode());
        return ForgeStartRsp.parseFrom(response.getData()).getRetcode();
    }

    private static class TestPlayer extends Player {
        final List<BasePacket> sent = new ArrayList<>();
        final TestInventory inventory = new TestInventory(this);
        int rank = 15;
        int points = 100;

        @Override
        public String getNickname() {
            return "Traveler";
        }

        @Override
        public int getLevel() {
            return rank;
        }

        @Override
        public int getForgePoints() {
            return points;
        }

        @Override
        public boolean setForgePoints(int value) {
            points = value;
            return true;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public void sendPacket(BasePacket packet) {
            sent.add(packet);
        }
    }

    private static class TestInventory extends Inventory {
        int paidCount;

        TestInventory(Player player) {
            super(player);
        }

        @Override
        public boolean payItems(Iterable<ItemParamData> costs, int count, ActionReason reason) {
            paidCount += count;
            return true;
        }
    }
}
