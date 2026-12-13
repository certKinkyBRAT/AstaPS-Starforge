package emu.grasscutter.game.gacha;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;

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
    void everyCharacterGetsExactlyOnePersonalizedTabAndMatchingPools() {
        var system = new GachaSystem(null);
        var player = player();
        var path = player.getGachaInfo().getChronicleBanner();
        var selector = system.getGachaBanners().get(6666);
        int[] cards = Arrays.stream(selector.getRateUpItems5()).filter(id -> id < 10000).toArray();
        assertEquals(70, cards.length);
        assertEquals(1, system.toProto(player).getGachaInfoListCount());
        for (int card : cards) {
            path.setWishItemId(card);
            path.setFailedChosenItemPulls(1);
            var tabs = system.toProto(player);
            assertEquals(2, tabs.getGachaInfoListCount());
            var tab = tabs.getGachaInfoList(1);
            assertEquals(5099, tab.getScheduleId());
            assertEquals(301, tab.getGachaType());
            assertEquals(0, tab.getWishItemId());
            assertEquals(0, tab.getWishMaxProgress());
            assertEquals(0, tab.getWishProgress());
            assertEquals(List.of(card), tab.getDisplayUp5ItemListList());
            assertEquals(3, tab.getDisplayUp4ItemListList().stream().distinct().count());
            assertEquals(
                    GachaEpitomizedPrefabHelper.resolve(card).getPrefabPath(),
                    tab.getGachaPrefabPath());
            assertEquals(card, path.getWishItemId());
            assertEquals(1, path.getFailedChosenItemPulls());

            var banner = system.getActiveBanner(player, 5099);
            var pools = system.new BannerPools(banner, player);
            assertArrayEquals(new int[] {card}, pools.rateUpItems5);
            assertArrayEquals(
                    Arrays.stream(cards).filter(id -> id != card).toArray(),
                    pools.fallbackItems5Pool1);
            assertEquals(0, pools.fallbackItems5Pool2.length);
            assertEquals(3, pools.rateUpItems4.length);
            assertArrayEquals(
                    GachaEpitomizedPrefabHelper.resolve(card).getDisplayItemIds(), pools.rateUpItems4);
            assertEquals(
                    tab.getDisplayUp4ItemListList(),
                    Arrays.stream(pools.rateUpItems4).boxed().toList());
            for (int id : pools.rateUpItems4) {
                assertTrue(Arrays.stream(selector.getFallbackItems4Pool1()).anyMatch(i -> i == id));
            }
            assertEquals(0, pools.fallbackItems4Pool1.length + pools.fallbackItems4Pool2.length);
            assertEquals(100, banner.getEventChance(4));
            assertEquals(30, banner.getEventChance(5));
            assertEquals(10000, banner.getWeight(5, 50));
            assertEquals(223, banner.getCost(10).getId());
            assertEquals(10, banner.getCost(10).getCount());
        }
        assertEquals(0, system.getGachaBanners().get(5099).getRateUpItems5().length);
        assertNull(system.getActiveBanner(player(), 5099));
    }

    @Test
    void furinaUsesHerVersion61LineupInsteadOfHerDebutLineup() {
        var system = new GachaSystem(null);
        var player = player();
        player.getGachaInfo().getChronicleBanner().setWishItemId(1089);
        var tab = system.toProto(player).getGachaInfoList(1);
        assertEquals("GachaShowPanel_A260", tab.getGachaPrefabPath());
        assertEquals(List.of(1025, 1067, 1077), tab.getDisplayUp4ItemListList());
    }

    @Test
    void cancellingOrChoosingAWeaponHidesTheTabWithoutStealingWeaponFate() {
        var system = new GachaSystem(null);
        var player = player();
        var path = player.getGachaInfo().getChronicleBanner();
        path.setWishItemId(1046);
        assertArrayEquals(
                new int[] {1097, 1025, 1065},
                system.getActiveBanner(player, 5099).getRateUpItems4());
        for (int id : new int[] {0, 1025, 11501}) {
            path.setWishItemId(id);
            path.setFailedChosenItemPulls(1);
            assertNull(system.getActiveBanner(player, 5099));
            var tabs = system.toProto(player);
            assertEquals(1, tabs.getGachaInfoListCount());
        }
        assertEquals(11501, path.getWishItemId());
        assertEquals(1, path.getFailedChosenItemPulls());
    }

    @Test
    void bothBannersRollThirtyPercentForTheSelectionThenGuaranteeAfterOneLoss() {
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
        var chronicle = system.getActiveBanner(player, 6666);
        var path = player.getGachaInfo().getChronicleBanner();
        for (int chosen : new int[] {1002, 4150, 11501, 15516}) {
            path.setWishItemId(chosen);
            for (int schedule : new int[] {6666, 5099}) {
                if (schedule == 5099 && chosen >= 10000) continue;
                var banner = system.getActiveBanner(player, schedule);
                var pools = system.new BannerPools(banner, player);
                var state = player.getGachaInfo().getBannerInfo(banner);
                assertEquals(10000, banner.getWeight(5, 50));
                for (int roll = 1; roll <= 100; roll++) {
                    system.roll = roll;
                    state.setConsecutiveFeaturedLosses(4);
                    state.setPity5(49);
                    var result = system.doPull(banner, state, pools);
                    assertEquals(roll <= 30, result.itemId() == chosen);
                    assertFalse(result.capturedRadiance());
                    assertEquals(0, state.getPity5());
                    assertEquals(
                            roll > 30 && banner == chronicle ? 1 : 0,
                            state.getFailedChosenItemPulls());
                    assertEquals(
                            roll > 30 && banner != chronicle ? 1 : 0,
                            state.getFailedFeaturedItemPulls(5));
                    if (roll > 30) {
                        assertTrue(
                                Arrays.stream(chronicle.getRateUpItems5())
                                        .anyMatch(id -> id == result.itemId()));
                        state.setPity5(49);
                        assertEquals(chosen, system.doPull(banner, state, pools).itemId());
                        assertEquals(0, state.getFailedFeaturedItemPulls(5));
                        assertEquals(0, state.getFailedChosenItemPulls());
                    }
                }
            }
        }
    }

    @Test
    void oneLossGuaranteesTheNextCharacterEvenAfterSwitching() throws Exception {
        var system =
                new GachaSystem(null) {
                    @Override
                    public int randomRange(int min, int max) {
                        return max;
                    }
                };
        var player = player();
        var path = player.getGachaInfo().getChronicleBanner();
        path.setWishItemId(1002);
        var banner = system.getActiveBanner(player, 5099);
        var state = player.getGachaInfo().getBannerInfo(banner);
        assertNotSame(path, state);
        assertInternalGuarantee(system, player, 1002, 0);
        state.setPity5(49);
        var offBanner = system.doPull(banner, state, system.new BannerPools(banner, player));
        assertNotEquals(1002, offBanner.itemId());
        assertTrue(offBanner.itemId() < 10000);
        assertEquals(1, state.getFailedFeaturedItemPulls(5));
        assertTrue(banner.isFeaturedGuaranteed(state, 5));
        assertInternalGuarantee(system, player, 1002, 1);
        path.setWishItemId(1046);
        assertInternalGuarantee(system, player, 1046, 1);
        banner = system.getActiveBanner(player, 5099);
        assertSame(state, player.getGachaInfo().getBannerInfo(banner));
        assertTrue(banner.isFeaturedGuaranteed(state, 5));
        state.setPity5(49);
        assertEquals(
                1046,
                system.doPull(banner, state, system.new BannerPools(banner, player)).itemId());
        assertFalse(banner.isFeaturedGuaranteed(state, 5));
        assertInternalGuarantee(system, player, 1046, 0);

        // A saved counter from the previous two-loss rule must still pay out exactly once.
        state.setFailedFeaturedItemPulls(5, 2);
        state.setPity5(49);
        assertEquals(
                1046,
                system.doPull(banner, state, system.new BannerPools(banner, player)).itemId());
        assertInternalGuarantee(system, player, 1046, 0);
    }

    private static void assertInternalGuarantee(GachaSystem system, Player player, int selected, int points)
            throws Exception {
        var tab = system.toProto(player).getGachaInfoList(1);
        assertEquals(0, tab.getWishItemId());
        assertEquals(0, tab.getWishProgress());
        assertEquals(0, tab.getWishMaxProgress());
        var banner = system.getActiveBanner(player, 5099);
        var state = player.getGachaInfo().getBannerInfo(banner);
        var packet = new PacketDoGachaRsp(banner, List.of(), state, true);
        var rsp = DoGachaRsp.parseFrom(packet.getData());
        assertEquals(selected, tab.getDisplayUp5ItemList(0));
        assertEquals(points, state.getFailedFeaturedItemPulls(5));
        assertFalse(rsp.getIsEpitomized());
        assertEquals(0, rsp.getWishItemId());
        assertEquals(0, rsp.getWishProgress());
        assertEquals(0, rsp.getWishMaxProgress());
    }

    @Test
    void aChronicleLossAndACharacterLossEachPayOutOnTheirOwnBanner() {
        var system =
                new GachaSystem(null) {
                    @Override
                    public int randomRange(int min, int max) {
                        return max;
                    }
                };
        var player = player();
        var path = player.getGachaInfo().getChronicleBanner();
        path.setWishItemId(1002);
        var chronicle = system.getActiveBanner(player, 6666);
        var character = system.getActiveBanner(player, 5099);
        var state = player.getGachaInfo().getBannerInfo(character);
        var mixed = system.new BannerPools(chronicle, player);
        var chars = system.new BannerPools(character, player);
        state.setPity5(49);
        path.setPity5(49);
        assertNotEquals(1002, system.doPull(chronicle, path, mixed).itemId());
        assertEquals(49, state.getPity5());
        assertNotEquals(1002, system.doPull(character, state, chars).itemId());
        assertEquals(1, system.toProto(player).getGachaInfoList(0).getWishProgress());
        path.setPity5(49);
        assertEquals(1002, system.doPull(chronicle, path, mixed).itemId());
        assertEquals(0, system.toProto(player).getGachaInfoList(0).getWishProgress());
        state.setPity5(49);
        assertEquals(1002, system.doPull(character, state, chars).itemId());
    }

    @Test
    void otherBannersAndFourStarGuaranteesStillUseOneLoss() {
        var state = new PlayerGachaBannerInfo();
        state.setFailedFeaturedItemPulls(5, 1);
        state.setFailedFeaturedItemPulls(4, 1);
        var system = new GachaSystem(null);
        assertTrue(system.getGachaBanners().get(6666).isFeaturedGuaranteed(state, 5));
        assertTrue(system.getGachaBanners().get(5099).isFeaturedGuaranteed(state, 4));
    }

    @Test
    void excessFiveStarCopiesGrantOneStellaEachStartingAfterTheSixthConstellation() {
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
        bag.reject = true;
        assertEquals(0, grant(bag, 5, 6).getTransferItemsCount());
    }

    private static GachaItem grant(RecordingInventory bag, int rank, int level) {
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
        GachaSystem.grantWishItem(bag, compute, item);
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
