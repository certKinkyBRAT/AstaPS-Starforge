package emu.grasscutter.game.gacha;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

class GachaBannerStateTest {
    private static final Gson GSON = new Gson();

    @Test
    void rotatingOutAChartedItemClearsItsFatePointsAndKeepsSharedPity() {
        var banner =
                GSON.fromJson(
                        """
                        {"bannerType":"WEAPON","rateUpItems5":[11501,11502]}
                        """,
                        GachaBanner.class);
        var progress = new PlayerGachaBannerInfo();
        progress.setPity5(35);
        progress.setWishItemId(11507);
        progress.setFailedChosenItemPulls(1);

        assertEquals(0, banner.reconcileEpitomizedPath(progress));
        assertEquals(0, progress.getWishItemId());
        assertEquals(0, progress.getFailedChosenItemPulls());
        assertEquals(35, progress.getPity5());

        progress.setWishItemId(11502);
        progress.setFailedChosenItemPulls(1);
        assertEquals(11502, banner.reconcileEpitomizedPath(progress));
        assertEquals(1, progress.getFailedChosenItemPulls());
    }

    @Test
    void pendingChroniclePointSurvivesReloadButCannotTransferFromARotatedItem() {
        var banner =
                GSON.fromJson(
                        """
                        {"bannerType":"CHRONICLE","rateUpItems5":[1002,1046,11501]}
                        """,
                        GachaBanner.class);
        var state = new PlayerGachaBannerInfo();
        state.setWishItemId(1002);
        state.setFailedChosenItemPulls(1);
        state.changeWishItem(banner, 0);
        var reloaded = GSON.fromJson(GSON.toJson(state), PlayerGachaBannerInfo.class);
        banner.reconcileEpitomizedPath(reloaded);
        reloaded.changeWishItem(banner, 1046);
        assertEquals(1, reloaded.getFailedChosenItemPulls());

        var rotated =
                GSON.fromJson(
                        """
                        {"bannerType":"CHRONICLE","rateUpItems5":[1046,11501]}
                        """,
                        GachaBanner.class);
        state.changeWishItem(rotated, 1046);
        assertEquals(0, state.getFailedChosenItemPulls());
    }

    @Test
    void ordinaryWeaponPathsStillResetOnAChangedSelection() {
        var banner =
                GSON.fromJson(
                        """
                        {"bannerType":"WEAPON","rateUpItems5":[11501,11502]}
                        """,
                        GachaBanner.class);
        var state = new PlayerGachaBannerInfo();
        state.setWishItemId(11501);
        state.setFailedChosenItemPulls(1);
        assertFalse(state.changeWishItem(banner, 11501));
        assertEquals(1, state.getFailedChosenItemPulls());
        assertTrue(state.changeWishItem(banner, 11502));
        assertEquals(0, state.getFailedChosenItemPulls());
    }

    @Test
    void eventWishActionsFollowTheSameWindowAsBannerVisibility() {
        var event =
                GSON.fromJson(
                        """
                        {"bannerType":"CHARACTER","beginTime":100,"endTime":200}
                        """,
                        GachaBanner.class);
        assertFalse(event.isActiveAt(99));
        assertTrue(event.isActiveAt(100));
        assertTrue(event.isActiveAt(200));
        assertFalse(event.isActiveAt(201));

        var permanent =
                GSON.fromJson(
                        """
                        {"bannerType":"STANDARD","beginTime":100,"endTime":200}
                        """,
                        GachaBanner.class);
        assertTrue(permanent.isActiveAt(99));
        assertTrue(permanent.isActiveAt(201));
    }
}
