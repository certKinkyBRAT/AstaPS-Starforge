package emu.grasscutter.game.gacha;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.game.Account;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.DoGachaRspOuterClass.DoGachaRsp;
import emu.grasscutter.server.packet.send.PacketDoGachaRsp;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class ChronicledWeaponWishTest {
    private static Player player() {
        var player = new Player();
        player.setAccount(new Account());
        return player;
    }

    @Test
    void everyWeaponHasOneFeaturedFiveStarAndFiveFixedFourStars() {
        var system = new GachaSystem(null);
        var player = player();
        var selector = system.getGachaBanners().get(6666);
        var path = player.getGachaInfo().getChronicleBanner();
        int[] weapons = Arrays.stream(selector.getRateUpItems5()).filter(i -> i >= 10000).toArray();
        assertEquals(76, weapons.length);
        assertEquals(76, Arrays.stream(weapons).distinct().count());
        for (int id : weapons) {
            path.setWishItemId(id);
            path.setFailedChosenItemPulls(1);
            var tabs = system.toProto(player);
            assertEquals(2, tabs.getGachaInfoListCount());
            var tab = tabs.getGachaInfoList(1);
            assertEquals(5098, tab.getScheduleId());
            assertEquals(302, tab.getGachaType());
            assertEquals(id, tab.getWishItemId());
            assertEquals(1, tab.getWishMaxProgress());
            assertEquals(0, tab.getWishProgress());
            assertEquals(1, path.getFailedChosenItemPulls());
            assertEquals(id, path.getWishItemId());
            assertEquals(List.of(id), tab.getDisplayUp5ItemListList());
            assertEquals(2, tab.getGachaUpInfoListCount());
            assertEquals(2, tab.getGachaUpInfoList(0).getItemParentType());
            assertEquals(2, tab.getGachaUpInfoList(1).getItemParentType());
            assertEquals(List.of(id), tab.getGachaUpInfoList(0).getItemIdListList());
            var skin = GachaEpitomizedPrefabHelper.resolve(id);
            assertNotNull(skin);
            assertEquals(skin.getPrefabPath(), tab.getGachaPrefabPath());
            assertEquals("UI_Tab_" + skin.getPrefabPath(), tab.getGachaPreviewPrefabPath());
            if (skin.getDisplayItemIds().length > 0) {
                assertTrue(Arrays.stream(skin.getDisplayItemIds()).anyMatch(i -> i == id));
            }
            var banner = system.getActiveBanner(player, 5098);
            var pools = system.new BannerPools(banner, player);
            assertArrayEquals(new int[] {id}, pools.rateUpItems5);
            assertEquals(0, pools.fallbackItems5Pool1.length);
            assertArrayEquals(
                    Arrays.stream(weapons).filter(i -> i != id).toArray(),
                    pools.fallbackItems5Pool2);
            assertEquals(0, pools.fallbackItems4Pool1.length + pools.fallbackItems4Pool2.length);
            var shown = tab.getDisplayUp4ItemListList();
            assertEquals(5, shown.size());
            assertEquals(5, shown.stream().map(i -> i / 1000).distinct().count());
            assertEquals(shown, tab.getGachaUpInfoList(1).getItemIdListList());
            assertEquals(shown, Arrays.stream(pools.rateUpItems4).boxed().toList());
            assertEquals(
                    shown, system.toProto(player).getGachaInfoList(1).getDisplayUp4ItemListList());
            assertEquals(100, banner.getEventChance(4));
            assertEquals(30, banner.getEventChance(5));
            assertEquals(1, banner.getWeight(5, 49));
            assertEquals(10000, banner.getWeight(5, 50));
            assertEquals(223, banner.getCost(10).getId());
            assertEquals(10, banner.getCost(10).getCount());
        }
        assertEquals(0, system.getGachaBanners().get(5098).getRateUpItems5().length);
        assertNull(system.getActiveBanner(player(), 5098));
    }

    @Test
    void noStaleWeaponTabAfterCancellationOrSelectingACharacter() {
        var system = new GachaSystem(null);
        var player = player();
        var info = player.getGachaInfo();
        info.getChronicleWeaponBanner().setWishItemId(11501);
        info.getEventWeaponBanner().setWishItemId(14525);
        var path = info.getChronicleBanner();
        path.setWishItemId(11521);
        assertEquals(11521, system.getActiveBanner(player, 5098).getLinkedWishItemId());
        for (int id : new int[] {0, 11401, 19999, 1046}) {
            path.setWishItemId(id);
            assertNull(system.getActiveBanner(player, 5098));
            var tabs = system.toProto(player);
            assertEquals(id == 1046 ? 2 : 1, tabs.getGachaInfoListCount());
            if (id == 1046) assertEquals(5099, tabs.getGachaInfoList(1).getScheduleId());
        }
    }

    @Test
    void oneLossGuaranteesTheCurrentWeaponEvenAfterSwitching() throws Exception {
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
        var info = player.getGachaInfo();
        var path = info.getChronicleBanner();
        path.setWishItemId(11522);
        var banner = system.getActiveBanner(player, 5098);
        var pools = system.new BannerPools(banner, player);
        var state = info.getBannerInfo(banner);
        assertNotSame(info.getEventCharacterBanner(), state);
        assertNotSame(path, state);
        for (int losses = 0; losses <= 2; losses++) {
            for (int roll = 1; roll <= 100; roll++) {
                system.roll = roll;
                state.setFailedFeaturedItemPulls(5, losses);
                state.setPity5(49);
                var result = system.doPull(banner, state, pools);
                boolean won = losses >= 1 || roll <= 30;
                assertEquals(won, result.itemId() == 11522);
                assertFalse(result.capturedRadiance());
                assertEquals(won ? 0 : losses + 1, state.getFailedFeaturedItemPulls(5));
                assertEquals(0, state.getPity5());
            }
        }
        // A previously saved two-loss streak must also display a full one-point guarantee.
        state.setFailedFeaturedItemPulls(5, 2);
        assertEquals(1, system.toProto(player).getGachaInfoList(1).getWishProgress());
        state.setFailedFeaturedItemPulls(5, 1);
        state.setPity5(49);
        path.setWishItemId(1046);
        var character = system.getActiveBanner(player, 5099);
        assertEquals(0, info.getBannerInfo(character).getPity5());
        assertEquals(0, info.getBannerInfo(character).getFailedFeaturedItemPulls(5));
        path.setWishItemId(14525);
        banner = system.getActiveBanner(player, 5098);
        assertSame(state, info.getBannerInfo(banner));
        assertEquals(49, state.getPity5());
        assertEquals(1, system.toProto(player).getGachaInfoList(1).getWishProgress());
        assertEquals(
                14525,
                system.doPull(banner, state, system.new BannerPools(banner, player)).itemId());
        var packet = new PacketDoGachaRsp(banner, List.of(), state, false);
        var rsp = DoGachaRsp.parseFrom(packet.getData());
        assertEquals(14525, rsp.getWishItemId());
        assertEquals(1, rsp.getWishMaxProgress());
        assertEquals(0, rsp.getWishProgress());
        assertEquals(0, state.getFailedFeaturedItemPulls(5));
    }
}
