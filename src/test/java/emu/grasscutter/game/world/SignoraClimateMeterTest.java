package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

final class SignoraClimateMeterTest {
    @Test
    void sendsThreeMeterUnitsPerSecondInClientHundredths() {
        assertEquals(300, SignoraCombatStartHelper.advanceMeter(0, 1000, false));
        assertEquals(60, SignoraCombatStartHelper.advanceMeter(0, 200, false));
    }

    @Test
    void cornerDeviceRemovesFourUnitsPerTickWhileAmbientGainContinues() {
        assertEquals(4660, SignoraCombatStartHelper.advanceMeter(5000, 200, true));
        assertEquals(0, SignoraCombatStartHelper.advanceMeter(100, 200, true));
    }

    @Test
    void readingStaysWithinTheClimateMeterRange() {
        assertEquals(10_000, SignoraCombatStartHelper.advanceMeter(9980, 200, false));
        assertEquals(0, SignoraCombatStartHelper.advanceMeter(0, 200, true));
    }
}
