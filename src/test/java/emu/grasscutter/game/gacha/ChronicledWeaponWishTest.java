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
        assertEquals(76, weapons.length);
        assertEquals(76, Arrays.stream(weapons).distinct().count());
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
            path.setPity5(49);
            var result = system.doPull(selector, path, system.new BannerPools(selector, player));
            assertEquals(id, result.itemId());
            assertEquals(0, path.getFailedChosenItemPulls());
        }
        assertFalse(system.getGachaBanners().containsKey(5098));
    }
}
