package emu.grasscutter.game.gacha;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.protobuf.UnknownFieldSet;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.Account;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.DoGachaRspOuterClass.DoGachaRsp;
import emu.grasscutter.net.proto.GachaItemOuterClass.GachaItem;
import emu.grasscutter.server.event.player.PlayerWishEvent.WishCompute;
import emu.grasscutter.server.packet.send.PacketDoGachaRsp;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

@ExtendWith(ServerResourceFixture.class)
class ChronicledWishTest {
    private static Player player() {
        var player = new Player();
        var account = new Account();
        account.setSessionKey("test");
        player.setAccount(account);
        return player;
    }

    @Test
    void detailsAndHistoryUseThe73ClientButtonFields() throws Exception {
        var system = new GachaSystem(null);
        var player = player();
        var path = player.getGachaInfo().getChronicleBanner();
        var template = system.getGachaBanners().get(6666);
        for (int id : new int[] {0, 4149, 12517, 0}) {
            path.changeWishItem(template, id);
            var tab = system.toProto(player).getGachaInfoList(0);
            var details = "/gacha/details?s=test&scheduleId=6666" + (id == 0 ? "" : "&item=" + id);
            var history = "/gacha?s=test&gachaType=500";
            assertTrue(tab.getGachaProbUrl().endsWith(details));
            assertTrue(tab.getGachaRecordUrl().endsWith(history));

            // Check the serialized button slots independently of the inferred protobuf names.
            var fields = UnknownFieldSet.parseFrom(tab.toByteArray());
            for (int field : new int[] {2, 540}) {
                assertEquals(
                        List.of(tab.getGachaProbUrlBytes()),
                        fields.getField(field).getLengthDelimitedList());
            }
            for (int field : new int[] {4, 1171}) {
                assertEquals(
                        List.of(tab.getGachaRecordUrlBytes()),
                        fields.getField(field).getLengthDelimitedList());
            }
        }
    }

    @Test
    void everyCharacterRestrictsTheOnlyTabToItsThreeDisplayedFourStars() {
        var system = new GachaSystem(null);
        var player = player();
        var path = player.getGachaInfo().getChronicleBanner();
        var template = system.getGachaBanners().get(6666);
        assertEquals(1, system.getGachaBanners().size());
        assertNull(system.getActiveBanner(player, 5099));
        assertNull(system.getActiveBanner(player, 5098));
        int[] cards = Arrays.stream(template.getRateUpItems5()).filter(id -> id < 10000).toArray();
        assertEquals(72, cards.length);
        assertEquals(72, Arrays.stream(cards).distinct().count());
        for (int card : cards) {
            path.setWishItemId(card);
            path.setFailedChosenItemPulls(1);
            path.setPity5(37);
            var tabs = system.toProto(player);
            assertEquals(1, tabs.getGachaInfoListCount());
            var tab = tabs.getGachaInfoList(0);
            assertEquals(6666, tab.getScheduleId());
            assertEquals(500, tab.getGachaType());
            assertEquals(template.getPrefabPath(), tab.getGachaPrefabPath());
            assertEquals(150, tab.getDisplayUp5ItemListCount());
            assertEquals(tab.getDisplayUp5ItemListList(), tab.getWishItemIdListList());
            assertEquals(card, tab.getWishItemId());
            assertEquals(1, tab.getWishProgress());
            assertEquals(1, tab.getWishMaxProgress());
            assertTrue(tab.getGachaProbUrl().endsWith("&item=" + card));
            var banner = system.getActiveBanner(player, 6666);
            assertSame(path, player.getGachaInfo().getBannerInfo(banner));
            assertEquals(37, path.getPity5());
            assertEquals(card, banner.getSelectedItemId());
            var pools = system.new BannerPools(banner, player);
            assertArrayEquals(new int[] {card}, pools.rateUpItems5);
            assertEquals(3, Arrays.stream(pools.rateUpItems4).distinct().count());
            assertArrayEquals(GachaEpitomizedPrefabHelper.resolve(card), pools.rateUpItems4);
            var ids = Arrays.stream(pools.rateUpItems4).boxed().toList();
            assertEquals(ids, tab.getDisplayUp4ItemListList());
            assertEquals(1, tab.getGachaUpInfoList(1).getItemParentType());
            assertEquals(ids, tab.getGachaUpInfoList(1).getItemIdListList());
            assertEquals(0, pools.fallbackItems4Pool1.length + pools.fallbackItems4Pool2.length);
            assertEquals(100, banner.getEventChance(4));
            assertEquals(10000, banner.getWeight(4, 10));
            for (int pull = 1; pull < 50; pull++) {
                assertEquals(10, banner.getWeight(5, pull));
            }
            assertEquals(10000, banner.getWeight(5, 50));
            assertEquals(223, banner.getCost(10).getId());
            assertEquals(10, banner.getCost(10).getCount());
        }
    }

    @Test
    void phaseOne73SelectionsUseTheirFeaturedFourStars() {
        var system = new GachaSystem(null);
        var player = player();
        var path = player.getGachaInfo().getChronicleBanner();
        var template = system.getGachaBanners().get(6666);
        for (int id : new int[] {4149, 4147, 15517, 12517}) {
            assertTrue(path.changeWishItem(template, id));
            var tab = system.toProto(player).getGachaInfoList(0);
            assertTrue(tab.getWishItemIdListList().contains(id));
            assertEquals(id, tab.getWishItemId());
            var featured = id < 10000
                    ? List.of(4148, 1074, 1043)
                    : List.of(11405, 12405, 13407, 14403, 15437);
            assertEquals(featured, tab.getDisplayUp4ItemListList());
            var pools = system.new BannerPools(system.getActiveBanner(player, 6666), player);
            assertEquals(featured, Arrays.stream(pools.rateUpItems4).boxed().toList());
        }
    }

    @Test
    void switchingCharactersOrCancellingNeverChangesAnotherPlayersPool() {
        var system = new GachaSystem(null);
        var first = player();
        var second = player();
        var path = first.getGachaInfo().getChronicleBanner();
        path.setWishItemId(1089);
        second.getGachaInfo().getChronicleBanner().setWishItemId(1046);
        var furina = system.getActiveBanner(first, 6666);
        assertArrayEquals(new int[] {1025, 1067, 1077}, furina.getRateUpItems4());
        path.setWishItemId(1002);
        assertArrayEquals(
                new int[] {1043, 1045, 1072}, system.getActiveBanner(first, 6666).getRateUpItems4());
        var template = system.getGachaBanners().get(6666);
        path.setWishItemId(11501);
        var weapon = system.getActiveBanner(first, 6666);
        assertArrayEquals(
                new int[] {11402, 12402, 13407, 14402, 15402}, weapon.getRateUpItems4());
        assertEquals(
                List.of(1097, 1025, 1065),
                system.toProto(second).getGachaInfoList(0).getDisplayUp4ItemListList());
        for (int id : new int[] {0, 1025}) {
            path.setWishItemId(id);
            var banner = system.getActiveBanner(first, 6666);
            assertSame(template, banner);
            assertEquals(0, banner.getSelectedItemId());
            var pools = system.new BannerPools(banner, first);
            assertEquals(0, pools.rateUpItems4.length);
            assertTrue(pools.fallbackItems4Pool1.length > 3);
            assertTrue(pools.fallbackItems4Pool2.length > 0);
            var tab = system.toProto(first).getGachaInfoList(0);
            assertEquals(0, tab.getDisplayUp4ItemListCount());
            assertFalse(tab.getGachaProbUrl().contains("&item="));
            assertEquals(
                    List.of(1097, 1025, 1065),
                    system.toProto(second).getGachaInfoList(0).getDisplayUp4ItemListList());
        }
        assertArrayEquals(new int[] {1025, 1067, 1077}, furina.getRateUpItems4());
    }

    @Test
    void chartedCharactersAndWeaponsKeepThirtyPercentAndOneLossGuarantee() throws Exception {
        class ControlledRoll extends GachaSystem {
            int roll;

            ControlledRoll() {
                super(null);
            }

            @Override
            public int randomRange(int min, int max) {
                return min == 1 && max == 100 ? roll : min;
            }
        }
        var system = new ControlledRoll();
        var player = player();
        var path = player.getGachaInfo().getChronicleBanner();
        int[] standardCharacters = {1003, 1016, 1035, 1041, 1042, 1069, 1079, 4109};
        int[] standardWeapons = {11501, 11502, 12501, 12502, 13502, 13505, 14501, 14502, 15501, 15502};
        for (int chosen : system.getGachaBanners().get(6666).getRateUpItems5()) {
            path.setWishItemId(chosen);
            var banner = system.getActiveBanner(player, 6666);
            var pools = system.new BannerPools(banner, player);
            boolean weapon = chosen >= 10000;
            var standard = weapon ? standardWeapons : standardCharacters;
            int[] losses = Arrays.stream(standard).filter(id -> id != chosen).toArray();
            assertArrayEquals(new int[] {chosen}, pools.rateUpItems5);
            assertArrayEquals(losses, weapon ? pools.fallbackItems5Pool2 : pools.fallbackItems5Pool1);
            assertEquals(0, (weapon ? pools.fallbackItems5Pool1 : pools.fallbackItems5Pool2).length);
            assertArrayEquals(pools.fallbackItems5Pool1, banner.getFallbackItems5Pool1());
            assertArrayEquals(pools.fallbackItems5Pool2, banner.getFallbackItems5Pool2());
            for (int roll = 1; roll <= 100; roll++) {
                system.roll = roll;
                path.setPity5(49);
                var result = system.doPull(banner, path, pools);
                assertEquals(roll <= 30, result.itemId() == chosen);
                assertFalse(result.capturedRadiance());
                assertEquals(0, path.getPity5());
                assertEquals(roll > 30 ? 1 : 0, path.getFailedChosenItemPulls());
                if (roll > 30) {
                    assertTrue(Arrays.stream(losses).anyMatch(id -> id == result.itemId()));
                    var packet = new PacketDoGachaRsp(banner, List.of(), path, true);
                    var rsp = DoGachaRsp.parseFrom(packet.getData());
                    assertEquals(banner.getWishMaxProgress(), rsp.getWishMaxProgress());
                    assertEquals(chosen, rsp.getWishItemId());
                    assertEquals(1, rsp.getWishProgress());
                    path.setPity5(49);
                    assertEquals(chosen, system.doPull(banner, path, pools).itemId());
                    assertEquals(0, path.getFailedChosenItemPulls());
                }
            }
        }
    }

    private static GachaSystem alwaysLose() {
        return new GachaSystem(null) {
            @Override
            public int randomRange(int min, int max) {
                return max;
            }
        };
    }

    private static int pullFiveStar(GachaSystem system, Player player) {
        var banner = system.getActiveBanner(player, 6666);
        var path = player.getGachaInfo().getChronicleBanner();
        path.setPity5(49);
        return system.doPull(banner, path, system.new BannerPools(banner, player)).itemId();
    }

    @Test
    void sameCategoryCarriesOneGuaranteeDirectlyOrThroughCancelAndRefresh() {
        var system = alwaysLose();
        var template = system.getGachaBanners().get(6666);
        for (int[] pair : new int[][] {{1089, 1046}, {11501, 15516}, {4149, 4147}, {15517, 12517}}) {
            for (boolean cancel : new boolean[] {false, true}) {
                var player = player();
                var path = player.getGachaInfo().getChronicleBanner();
                path.changeWishItem(template, pair[0]);
                assertNotEquals(pair[0], pullFiveStar(system, player));
                assertEquals(1, path.getFailedChosenItemPulls());
                path.setPity5(34);
                path.setPity4(8);
                if (cancel) {
                    assertTrue(path.changeWishItem(template, 0));
                    assertFalse(path.changeWishItem(template, 0));
                    var cleared = system.toProto(player).getGachaInfoList(0);
                    assertEquals(0, cleared.getWishItemId());
                    assertEquals(0, cleared.getWishProgress());
                }
                assertTrue(path.changeWishItem(template, pair[1]));
                assertFalse(path.changeWishItem(template, pair[1]));
                var tab = system.toProto(player).getGachaInfoList(0);
                assertEquals(pair[1], tab.getWishItemId());
                assertEquals(1, tab.getWishProgress());
                assertEquals(34, path.getPity5());
                assertEquals(8, path.getPity4());
                assertEquals(pair[1], pullFiveStar(system, player));
                assertEquals(0, path.getFailedChosenItemPulls());
                path.changeWishItem(template, pair[0]);
                assertNotEquals(pair[0], pullFiveStar(system, player));
            }
        }
    }

    @Test
    void changingCategoryForfeitsThePointEvenIfThePlayerSwitchesBack() {
        var system = alwaysLose();
        var template = system.getGachaBanners().get(6666);
        for (int[] pair : new int[][] {{1089, 11501}, {15516, 1046}, {4149, 15517}, {12517, 4147}}) {
            for (boolean cancel : new boolean[] {false, true}) {
                var player = player();
                var path = player.getGachaInfo().getChronicleBanner();
                path.changeWishItem(template, pair[0]);
                assertNotEquals(pair[0], pullFiveStar(system, player));
                assertEquals(1, path.getFailedChosenItemPulls());
                path.setPity5(37);
                if (cancel) {
                    path.changeWishItem(template, 0);
                    system.toProto(player);
                }
                path.changeWishItem(template, pair[1]);
                assertEquals(0, system.toProto(player).getGachaInfoList(0).getWishProgress());
                path.changeWishItem(template, pair[0]);
                assertEquals(37, path.getPity5());
                assertEquals(0, path.getFailedChosenItemPulls());
                assertNotEquals(pair[0], pullFiveStar(system, player));
            }
        }
    }

    @Test
    void gettingAFiveStarWithoutASelectionEndsThePendingGuarantee() {
        var system = alwaysLose();
        var template = system.getGachaBanners().get(6666);
        var player = player();
        var path = player.getGachaInfo().getChronicleBanner();
        path.changeWishItem(template, 1089);
        assertNotEquals(1089, pullFiveStar(system, player));
        path.changeWishItem(template, 0);
        pullFiveStar(system, player);
        path.changeWishItem(template, 1046);
        assertEquals(0, path.getFailedChosenItemPulls());
    }

    @Test
    void onlySuccessfulExcessFiveStarRollsGrantStellaAfterTheSixthConstellation() {
        var player = player();
        var bag = new RecordingInventory(player);
        var progress = new HashMap<Integer, Integer>();
        progress.put(10000002, 5);
        for (int i = 0; i < 3; i++) {
            int level = GachaSystem.projectedConstellation(player, 1002, 10000002, progress);
            var result = grant(bag, 5, level);
            assertEquals(i, bag.stellas);
            assertEquals(1, bag.cards);
            assertEquals(i == 0 ? 0 : 1, result.getTransferItemsCount());
            if (i > 0) {
                var transfer = result.getTransferItems(0);
                assertEquals(104300, transfer.getItem().getItemId());
                assertEquals(1, transfer.getItem().getCount());
                assertEquals(i == 1, transfer.getIsTransferItemNew());
            }
        }
        assertEquals(0, grant(bag, 4, 6).getTransferItemsCount());
        assertEquals(0, grant(bag, 5, -2).getTransferItemsCount());
        assertEquals(2, bag.stellas);
        assertEquals(2, bag.cards);
        assertEquals(0, grant(bag, 5, 6, 30).getTransferItemsCount());
        assertEquals(2, bag.stellas);
        bag.reject = true;
        assertEquals(0, grant(bag, 5, 6).getTransferItemsCount());
    }

    private static GachaItem grant(RecordingInventory bag, int rank, int level) {
        return grant(bag, rank, level, 29);
    }

    private static GachaItem grant(RecordingInventory bag, int rank, int level, int roll) {
        var data =
                new Gson()
                        .fromJson(
                                "{\"id\":1002,\"itemType\":\"ITEM_MATERIAL\",\"rankLevel\":"
                                        + rank
                                        + "}",
                                ItemData.class);
        var item = new GameItem(data);
        var result = GachaItem.newBuilder();
        var compute = new WishCompute(item, result, 0, 0, level >= 0, level >= 6);
        GachaSystem.grantWishItem(bag, compute, item, new java.util.Random() {
            @Override public int nextInt(int bound) { assertEquals(100, bound); return roll; }
        });
        return result.build();
    }

    private static class RecordingInventory extends Inventory {
        int stellas;
        int cards;
        boolean reject;

        RecordingInventory(Player player) {
            super(player);
        }

        @Override
        public boolean addItem(GameItem item) {
            cards++;
            return true;
        }

        @Override
        public int getItemCountById(int itemId) {
            assertEquals(104300, itemId);
            return stellas;
        }

        @Override
        public boolean addItem(int itemId, int count) {
            assertEquals(104300, itemId);
            if (reject) return false;
            stellas += count;
            return true;
        }
    }
}
