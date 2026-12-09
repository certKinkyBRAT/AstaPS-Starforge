package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class NeoAkashaTerminalTest {
    @Test
    void triplesNewChargeAndRespectsEachPhaseCapacity() {
        assertEquals(15f, NeoAkashaTerminal.adjustedCharge(0f, 5f, false));
        assertEquals(100f, NeoAkashaTerminal.adjustedCharge(0f, 50f, false));
        assertEquals(150f, NeoAkashaTerminal.adjustedCharge(0f, 50f, true));
        assertEquals(200f, NeoAkashaTerminal.adjustedCharge(150f, 200f, true));
    }

    @Test
    void acknowledgementsDoNotChargeAgainAndSpendingClearsTheBar() {
        assertEquals(150f, NeoAkashaTerminal.adjustedCharge(150f, 150f, true));
        assertEquals(150f, NeoAkashaTerminal.adjustedCharge(150f, 50f, true));
        assertEquals(0f, NeoAkashaTerminal.adjustedCharge(150f, 0f, true));
    }
}
