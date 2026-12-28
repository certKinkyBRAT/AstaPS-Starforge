package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.scripts.data.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class NatlanExplorationTest {
    private static SceneGroup group(int id, int... gadgets) {
        var group = SceneGroup.of(id);
        group.triggers = new HashMap<>();
        group.gadgets = new HashMap<>();
        var suite = new SceneSuite();
        group.suites = List.of(suite);
        suite.gadgets = new ArrayList<>();
        for (int gadget : gadgets) {
            var g = new SceneGadget();
            g.group = group;
            g.gadget_id = gadget;
            g.config_id = group.gadgets.size() + 1;
            g.pos = new Position(1, 2, 3);
            g.rot = new Position();
            group.gadgets.put(g.config_id, g);
            suite.gadgets.add(g.config_id);
        }
        suite.init(group);
        return group;
    }

    @Test void allCoursesHaveReachableThresholdsAndOneSetOfChests() {
        assertEquals(22, NatlanCourses.WARRIORS.size());
        NatlanCourses.WARRIORS.forEach((id, course) -> {
            assertEquals(0, course.rank(course.duration()));
            assertEquals(1, course.rank(course.duration() - 1));
            int best = Math.min(3, course.scores().length);
            assertEquals(best, course.rank(1));
            var group = group(id, 70290196);
            NatlanExploration.prepare(3, group);
            NatlanExploration.prepare(3, group);
            var instance = new SceneGroupInstance(group, new TestWorld.TestPlayer());
            assertEquals(best + 2, group.gadgets.size());
            assertEquals(group.gadgets.size(), group.suites.getFirst().sceneGadgets.size());
            for (int i = 0; i < best; i++) {
                var chest = group.gadgets.get(980001 + i);
                assertTrue(chest.isOneoff);
                assertFalse(NatlanExploration.visible(instance, chest, null));
                instance.getCachedVariables().put("ntBest", i + 1);
                assertTrue(NatlanExploration.visible(instance, chest, null));
            }
        });
    }

    @Test void separateMonetooMustAllArriveAndExistingChestWins() {
        var group = group(133509368, 70801090, 70801090, 73005282, 70801091, 70211122);
        NatlanExploration.prepare(3, group);
        assertTrue(group.natlan);
        assertEquals(5, group.gadgets.size());
        var vars = new HashMap<String, Integer>();
        assertFalse(NatlanExploration.ready(group, vars));
        vars.put("ntSpirit1", 1);
        vars.put("ntSpirit2", 1);
        assertFalse(NatlanExploration.ready(group, vars));
        vars.put("ntSpirit3", 1);
        assertTrue(NatlanExploration.ready(group, vars));
    }

    @Test void vaultMembershipRecipesAndContentsAreDistinct() {
        var fragments = new HashSet<Integer>();
        for (var tribe : NatlanTreasury.values()) {
            assertSame(tribe, NatlanTreasury.forGroup(tribe.group));
            assertSame(tribe, NatlanTreasury.forArea(tribe.area));
            fragments.add(tribe.fragment);
            assertEquals(tribe.fragment + 1, tribe.ring());
        }
        assertEquals(6, fragments.size());
        assertNull(NatlanTreasury.forArea(52));
        var all = NatlanTreasury.contents(NatlanTreasury.CANOPY, 70211021, 0);
        assertEquals(11, all.size());
        assertEquals(1, all.get(105005));
        var single = new HashMap<Integer, Integer>();
        for (int i = 0; i < 10; ++i) {
            var item = NatlanTreasury.contents(NatlanTreasury.PLENTY, 70217045, i);
            assertEquals(item, NatlanTreasury.contents(NatlanTreasury.ECHOES, 70217030 + i, 0));
            single.putAll(item);
        }
        single.putAll(NatlanTreasury.contents(NatlanTreasury.PLENTY, 70801125, 0));
        assertEquals(all, single);
        assertThrows(IllegalArgumentException.class, () ->
                NatlanTreasury.contents(NatlanTreasury.PLENTY, 70217045, 10));
    }

    @Test void scriptsAndUnrelatedGroupsRetainControl() {
        var group = group(133503008, 70801005, 70801007);
        NatlanExploration.prepare(4, group);
        assertFalse(group.natlan);
        group.triggers.put("native", null);
        NatlanExploration.prepare(3, group);
        assertFalse(group.natlan);
        group.triggers.clear();
        NatlanExploration.prepare(3, group);
        assertTrue(group.natlan);
        assertEquals(3, group.gadgets.size());
    }

    @Test void restoreMissingNativeDropsOnly() {
        var group = group(133524032, 73003003, 70210101, 70210105, 70210101, 73003003);
        group.gadgets.get(4).drop_tag = "native";
        group.gadgets.get(5).chest_drop_id = 123;
        NatlanExploration.prepare(3, group);
        assertEquals(8100500, group.gadgets.get(1).chest_drop_id);
        assertEquals("mora", group.gadgets.get(1).chestType);
        assertTrue(group.gadgets.get(1).isOneoff);
        assertEquals("natlan", group.gadgets.get(2).rewardRegion);
        assertNotEquals(group.gadgets.get(2).drop_tag, group.gadgets.get(3).drop_tag);
        assertTrue(group.gadgets.get(3).isOneoff);
        assertEquals("native", group.gadgets.get(4).drop_tag);
        assertEquals(123, group.gadgets.get(5).chest_drop_id);
        assertFalse(group.natlan);
    }

    @Test void matchTheFollowMuralAndRequireTheCorrectSaurian() {
        var group = group(133522019, 73019111, 70900733, 70801090);
        NatlanExploration.prepare(3, group);
        assertTrue(group.natlan);
        assertTrue(group.gadgets.get(980001).isOneoff);
        int[] objectives = {70331417, 70801003, 70331097, 73005201, 73019002};
        int[] mounts = {45003011, 45003021, 45003031, 45003051, 45003060};
        for (int i = 0; i < objectives.length; i++) {
            assertFalse(NatlanObjectives.allowed(objectives[i], 0, null));
            for (int j = 0; j < mounts.length; j++)
                assertEquals(i == j, NatlanObjectives.allowed(objectives[i], mounts[j], null));
        }
    }

    @Test void energyCostsAndLavaExceptions() {
        assertEquals(-6.5f, NatlanPhlogiston.delta(null, 6.5f, 50));
        assertEquals(16, NatlanPhlogiston.delta("Add", 16, 10));
        assertEquals(-5, NatlanPhlogiston.delta("Set", 5, 10));
        assertEquals(0, NatlanPhlogiston.delta("Add", Float.NaN, 10));
        assertTrue(NatlanPhlogiston.protectedFromLava(45003031, 0, false));
        assertTrue(NatlanPhlogiston.protectedFromLava(45003060, 0, false));
        assertFalse(NatlanPhlogiston.protectedFromLava(45003011, 0, false));
        assertFalse(NatlanPhlogiston.protectedFromLava(0, 10000102, false));
        assertTrue(NatlanPhlogiston.protectedFromLava(0, 10000102, true));
    }
}
