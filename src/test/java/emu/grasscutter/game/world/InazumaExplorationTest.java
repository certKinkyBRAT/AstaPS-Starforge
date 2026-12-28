package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.scripts.InazumaScripts;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.luaj.vm2.*;

class InazumaExplorationTest {
    @Test
    void hazardRangeElevationAndEscalation() {
        var center = new Position(0, 200, 0);
        assertTrue(InazumaHazards.waterAt(new Position(19, 200, 0), center, InazumaHazards.radius(70380280)));
        assertFalse(InazumaHazards.waterAt(new Position(0, 209, 0), center, 20));
        assertFalse(InazumaHazards.waterAt(new Position(16, 200, 16), center, 20));
        assertEquals(250, InazumaHazards.loss(false, 30, 10000), .01);
        assertEquals(750, InazumaHazards.loss(false, 31, 10000), .01);
        assertEquals(InazumaHazards.loss(true, 6, 10000), InazumaHazards.loss(true, 40, 10000));
        assertEquals(1355.47, InazumaHazards.loss(true, 1, 10000), .01);
    }

    @Test
    void phaseGateAndProbeAnglesWrapAtNorth() {
        var origin = new Position(0, 0, 0);
        assertEquals(90, InazumaPuzzles.bearing(origin, new Position(3, 1, 0)));
        assertTrue(InazumaPuzzles.aligned(358, -2, 1));
        assertFalse(InazumaPuzzles.aligned(90, 270, 15));
        assertTrue(InazumaPuzzles.aligned(0, 345, 15));
        assertFalse(InazumaPuzzles.aligned(0, 344, 15));
    }

    @Test
    void allInputsMustReachTheCollector() {
        var sources = List.of(new Position(-38, 0, 0), new Position(38, 0, 0));
        var left = new Position(-19, 0, 0);
        var right = new Position(19, 0, 0);
        var collector = new Position();
        assertFalse(InazumaPuzzles.connected(sources, List.of(left), collector));
        assertFalse(InazumaPuzzles.connected(List.of(), List.of(left), collector));
        assertTrue(InazumaPuzzles.connected(sources, List.of(left, right), collector));
        assertFalse(InazumaPuzzles.connected(sources, List.of(left, new Position(19, 20, 0)), collector));
    }

    @Test
    void petalsWrapAndOnlyCircularLayoutsConnectTheEnds() {
        int[] pieces = {122001, 122002, 122003};
        int[] values = {0, 1, 2};
        assertFalse(InazumaPuzzles.turn(values, 0, false, pieces, LuaValue.NIL));
        assertArrayEquals(new int[]{1, 2, 2}, values);
        assertFalse(InazumaPuzzles.turn(values, 2, false, pieces, LuaValue.NIL));
        assertTrue(InazumaPuzzles.turn(values, 2, false, pieces, LuaValue.NIL));
        assertArrayEquals(new int[]{1, 1, 1}, values);
        assertTrue(InazumaPuzzles.turn(values, 2, true, pieces, LuaValue.NIL));
        assertArrayEquals(new int[]{2, 2, 2}, values);
    }

    @Test
    void rotationUsesLinkedConfigIdsEvenWhenTheyAreNotConsecutive() {
        int[] values = {3, 0, 3, 0};
        var links = new LuaTable();
        links.set(1, LuaValue.valueOf(174012));
        assertTrue(InazumaPuzzles.turn(values, 0, false, new int[]{174001,174002,174012,174015}, links));
        assertArrayEquals(new int[4], values);
    }

    @Test
    void kujiraiProgressIsScopedByRoundAndLocation() {
        assertEquals("1332104870101", InazumaTemari.key(133210487, 1));
        assertEquals("1332123540301", InazumaTemari.key(133212354, 3));
        assertTrue(InazumaScripts.region(133225138));
        assertFalse(InazumaScripts.region(133103571));
        assertFalse(InazumaScripts.region(133314136));
    }
}
