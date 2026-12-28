package emu.grasscutter.game.world;

import static emu.grasscutter.game.world.FontaineExploration.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.scripts.data.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class FontaineExplorationTest {
    private static SceneGadget gear(int config, int id, int state) {
        var g = new SceneGadget();
        g.config_id = config;
        g.gadget_id = id;
        g.state = state;
        return g;
    }

    @Test
    void missingAndInactiveObjectivesNeverCount() {
        for (var kind : List.of(Puzzle.GRASS, Puzzle.HYDRO, Puzzle.LASER)) {
            int id = kind == Puzzle.GRASS ? 70330572 : kind == Puzzle.HYDRO ? 70330563 : 70900580;
            var members = List.of(gear(1, id, 0), gear(2, id, 0), gear(3, 70211196, 101));
            assertFalse(ready(kind, members, Map.of(1, 201, 3, 201)));
            assertFalse(ready(kind, members, Map.of(1, 201, 2, 0)));
            assertTrue(ready(kind, members, Map.of(1, 201, 2, 201)));
            assertFalse(ready(kind, List.of(members.getLast()), Map.of()));
        }
    }

    @Test
    void energyMustMoveFromSourceToDestination() {
        var cells = List.of(gear(409003, 70320091, 201), gear(409002, 70320091, 0));
        assertFalse(ready(Puzzle.TRANSFER, cells, Map.of(409003, 201, 409002, 201)));
        assertFalse(ready(Puzzle.TRANSFER, cells, Map.of(409003, 0, 409002, 0)));
        assertTrue(ready(Puzzle.TRANSFER, cells, Map.of(409003, 0, 409002, 201)));
        assertNull(puzzle(133408258));
    }

    @Test
    void onlyNeutralizedLockAndCompletedGroupOpenTheReward() {
        var lock = gear(1, 70330516, 501);
        var chest = gear(2, 70217027, 101);
        var group = SceneGroup.of(133404224);
        var instance = new SceneGroupInstance();
        instance.setLuaGroup(group);
        assertFalse(ready(Puzzle.ARKHE, List.of(lock), Map.of(1, 501)));
        assertTrue(ready(Puzzle.ARKHE, List.of(lock), Map.of(1, 0)));
        assertEquals(101, spawnState(instance, chest, 101));
        instance.getCachedVariables().put("fontaineSolved", 1);
        assertEquals(0, spawnState(instance, chest, 101));
        assertEquals(0, spawnState(instance, lock, 501));
        assertEquals(101, spawnState(instance, gear(3, 70360001, 101), 101));
    }

    @Test
    void unloadDiscardsTransientProgressButKeepsClaimedChests() {
        var instance = new SceneGroupInstance();
        instance.setLuaGroup(SceneGroup.of(133404011));
        var receiver = gear(1, 70900580, 0);
        assertEquals(0, spawnState(instance, receiver, 201));
        instance.getCachedVariables().put("fontaineSolved", 1);
        assertEquals(202, spawnState(instance, receiver, 0));
        assertEquals(102, spawnState(instance, gear(2, 70211196, 101), 102));
    }

    @Test
    void transferReopensInIdleAndRestoresBothBatteries() {
        var instance = new SceneGroupInstance();
        instance.setLuaGroup(SceneGroup.of(133409021));
        assertEquals(201, spawnState(instance, gear(1, 70320089, 201), 902));
        instance.getCachedVariables().put("fontaineSolved", 1);
        assertEquals(0, spawnState(instance, gear(2, 70320091, 501), 501));
        assertEquals(201, spawnState(instance, gear(3, 70320091, 0), 0));
    }

    @Test
    void nativeTablesAreFilledOnlyWhereMissing() {
        var group = SceneGroup.of(133401485);
        group.suites = List.of(new SceneSuite());
        group.triggers = Map.of();
        var box = gear(1, 70217026, 101);
        var search = gear(2, 70211203, 0);
        var own = gear(3, 70210101, 0);
        own.chest_drop_id = 127;
        group.gadgets = Map.of(1, box, 2, search, 3, own);
        prepare(4, group);
        assertNull(box.chestType);
        prepare(3, group);
        assertEquals("mora", box.chestType);
        assertEquals(8100400, box.chest_drop_id);
        assertTrue(box.isOneoff);
        assertEquals(101, box.state);
        assertEquals("水上搜刮点枫丹", search.drop_tag);
        assertTrue(search.isOneoff);
        assertNull(own.drop_tag);
        assertEquals(127, own.chest_drop_id);
    }

    @Test
    void hydroCoreRequiresThreeRecentPickups() {
        var seeds = new Seeds();
        seeds.collect(0);
        seeds.collect(1000);
        assertFalse(seeds.core(1200));
        seeds.collect(2000);
        assertTrue(seeds.core(16999));
        assertFalse(seeds.core(17000));
        seeds.collect(18000);
        assertFalse(seeds.core(18001));
    }
}
