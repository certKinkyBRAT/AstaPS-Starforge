package emu.grasscutter.game.combine;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class UpgradeQuoteTest {
    @Test
    void quoteIsLimitedByBothTheFiveMaterialsAndTheActualMoraCost() {
        assertEquals(0, CombineManger.affordableUpgrades(4, 1000, 100));
        assertEquals(2, CombineManger.affordableUpgrades(14, 1000, 100));
        assertEquals(3, CombineManger.affordableUpgrades(100, 399, 100));
        assertEquals(20, CombineManger.affordableUpgrades(100, 0, 0));
    }
}
