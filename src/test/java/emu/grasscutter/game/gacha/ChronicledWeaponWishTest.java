package emu.grasscutter.game.gacha;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.game.Account;
import emu.grasscutter.game.player.Player;
import java.util.Arrays;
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
    void allWeaponsUseOnlyTheOriginalChronicledWishAndItsGuarantee() {
        var system = new GachaSystem(null);
        var player = player();
        var selector = system.getGachaBanners().get(6666);
        var path = player.getGachaInfo().getChronicleBanner();
        int[] weapons = Arrays.stream(selector.getRateUpItems5()).filter(i -> i >= 10000).toArray();
        assertEquals(78, weapons.length);
        assertEquals(78, Arrays.stream(weapons).distinct().count());
        for (int id : weapons) {
            path.setWishItemId(id);
            path.setFailedChosenItemPulls(1);
            assertNull(system.getActiveBanner(player, 5098));
            assertNull(system.getActiveBanner(player, 5099));
            var tabs = system.toProto(player);
            assertEquals(1, tabs.getGachaInfoListCount());
            var tab = tabs.getGachaInfoList(0);
            assertEquals(6666, tab.getScheduleId());
            assertEquals(id, tab.getWishItemId());
            assertEquals(1, tab.getWishProgress());
            assertEquals(1, tab.getWishMaxProgress());
            assertEquals(150, tab.getDisplayUp5ItemListCount());
            assertEquals(tab.getDisplayUp5ItemListList(), tab.getWishItemIdListList());
            assertTrue(tab.getGachaProbUrl().endsWith("&item=" + id));
            var banner = system.getActiveBanner(player, 6666);
            var pools = system.new BannerPools(banner, player);
            assertEquals(id, banner.getSelectedItemId());
            assertEquals(100, banner.getEventChance(4));
            assertEquals(5, pools.rateUpItems4.length);
            assertArrayEquals(GachaEpitomizedPrefabHelper.resolve(id), pools.rateUpItems4);
            assertEquals(5, Arrays.stream(pools.rateUpItems4).map(i -> i / 1000).distinct().count());
            assertEquals(0, pools.fallbackItems4Pool1.length + pools.fallbackItems4Pool2.length);
            var ids = Arrays.stream(pools.rateUpItems4).boxed().toList();
            assertEquals(ids, tab.getDisplayUp4ItemListList());
            assertEquals(2, tab.getGachaUpInfoList(1).getItemParentType());
            assertEquals(ids, tab.getGachaUpInfoList(1).getItemIdListList());
            for (int pull = 1; pull < 50; pull++) {
                assertEquals(10, banner.getWeight(5, pull));
            }
            assertEquals(10000, banner.getWeight(5, 50));
            path.setPity5(49);
            var result = system.doPull(banner, path, pools);
            assertEquals(id, result.itemId());
            assertEquals(0, path.getFailedChosenItemPulls());
        }
        assertFalse(system.getGachaBanners().containsKey(5098));
    }
}
