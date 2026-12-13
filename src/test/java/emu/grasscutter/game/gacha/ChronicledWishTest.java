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
    void everyCharacterRestrictsTheOnlyTabToItsThreeDisplayedFourStars() {
        var system = new GachaSystem(null);
        var player = player();
        var path = player.getGachaInfo().getChronicleBanner();
        var template = system.getGachaBanners().get(6666);
        assertEquals(1, system.getGachaBanners().size());
        assertNull(system.getActiveBanner(player, 5099));
        assertNull(system.getActiveBanner(player, 5098));
        int[] cards = Arrays.stream(template.getRateUpItems5()).filter(id -> id < 10000).toArray();
        assertEquals(70, cards.length);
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
            assertEquals(146, tab.getDisplayChronicle5ItemListCount());
            assertEquals(card, tab.getWishItemId());
            assertEquals(1, tab.getWishProgress());
            assertEquals(1, tab.getWishMaxProgress());
            assertTrue(tab.getGachaProbUrl().endsWith("&character=" + card));
            var banner = system.getActiveBanner(player, 6666);
            assertSame(path, player.getGachaInfo().getBannerInfo(banner));
            assertEquals(37, path.getPity5());
            assertEquals(card, banner.getSelectedCharacterId());
            var pools = system.new BannerPools(banner, player);
            assertArrayEquals(template.getRateUpItems5(), pools.rateUpItems5);
            assertEquals(3, Arrays.stream(pools.rateUpItems4).distinct().count());
            assertArrayEquals(GachaEpitomizedPrefabHelper.resolve(card), pools.rateUpItems4);
            var ids = Arrays.stream(pools.rateUpItems4).boxed().toList();
            assertEquals(ids, tab.getDisplayUp4ItemListList());
            assertEquals(1, tab.getGachaUpInfoList(1).getItemParentType());
            assertEquals(ids, tab.getGachaUpInfoList(1).getItemIdListList());
            assertEquals(0, pools.fallbackItems4Pool1.length + pools.fallbackItems4Pool2.length);
            assertEquals(100, banner.getEventChance(4));
            assertEquals(10000, banner.getWeight(4, 10));
            assertEquals(10000, banner.getWeight(5, 50));
            assertEquals(223, banner.getCost(10).getId());
            assertEquals(10, banner.getCost(10).getCount());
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
        for (int id : new int[] {0, 11501, 1025}) {
            path.setWishItemId(id);
            var banner = system.getActiveBanner(first, 6666);
            assertSame(template, banner);
            assertEquals(0, banner.getSelectedCharacterId());
            var pools = system.new BannerPools(banner, first);
            assertEquals(0, pools.rateUpItems4.length);
            assertTrue(pools.fallbackItems4Pool1.length > 3);
            assertTrue(pools.fallbackItems4Pool2.length > 0);
            var tab = system.toProto(first).getGachaInfoList(0);
            assertEquals(0, tab.getDisplayUp4ItemListCount());
            assertFalse(tab.getGachaProbUrl().contains("&character="));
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
        for (int chosen : new int[] {1002, 4150, 11501, 15516}) {
            path.setWishItemId(chosen);
            var banner = system.getActiveBanner(player, 6666);
            var pools = system.new BannerPools(banner, player);
            for (int roll = 1; roll <= 100; roll++) {
                system.roll = roll;
                path.setPity5(49);
                var result = system.doPull(banner, path, pools);
                assertEquals(roll <= 30, result.itemId() == chosen);
                assertFalse(result.capturedRadiance());
                assertEquals(0, path.getPity5());
                assertEquals(roll > 30 ? 1 : 0, path.getFailedChosenItemPulls());
                if (roll > 30) {
                    var packet = new PacketDoGachaRsp(banner, List.of(), path, true);
                    var rsp = DoGachaRsp.parseFrom(packet.getData());
                    assertTrue(rsp.getIsEpitomized());
                    assertEquals(chosen, rsp.getWishItemId());
                    assertEquals(1, rsp.getWishProgress());
                    path.setPity5(49);
                    assertEquals(chosen, system.doPull(banner, path, pools).itemId());
                    assertEquals(0, path.getFailedChosenItemPulls());
                }
            }
        }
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
