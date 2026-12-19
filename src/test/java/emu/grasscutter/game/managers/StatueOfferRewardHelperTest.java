package emu.grasscutter.game.managers;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class StatueOfferRewardHelperTest {
    @Test
    void completedLevelsPayForTheWholeOculusRequirement() {
        assertEquals(0, StatueOfferRewardHelper.upgradePrimogems(0));
        assertEquals(720, StatueOfferRewardHelper.upgradePrimogems(1));
        assertEquals(10080, StatueOfferRewardHelper.upgradePrimogems(40));
        int[][] costs = {
            {1, 2, 4, 6, 7, 8, 10, 12, 15},
            {2, 4, 8, 12, 14, 16, 20, 24, 30},
            {10, 12, 15, 18, 20, 22, 25, 28, 30},
            {20, 22, 25, 28, 30, 32, 35, 38, 40}
        };
        int[] expected = {19920, 35520, 47520, 69120};
        for (int i = 0; i < costs.length; i++) {
            assertEquals(expected[i], Arrays.stream(costs[i])
                    .map(StatueOfferRewardHelper::upgradePrimogems).sum());
        }
    }
}
