package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.constants.ScriptGadgetState.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.scripts.data.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class NatlanLocksTest {
    private static SceneGroup group(int id) {
        var group = SceneGroup.of(id);
        group.gadgets = new HashMap<>();
        group.monsters = new HashMap<>();
        group.triggers = new HashMap<>();
        group.suites = List.of(new SceneSuite());
        return group;
    }

    private static SceneGadget place(SceneGroup group, int config, int gadget) {
        return NatlanExploration.add(group, config, gadget, new Position(1, 2, 3));
    }

    private static SceneGroup fixture(int id, NatlanLocks.Plan plan) {
        var group = group(id);
        for (int config : plan.chests()) place(group, config, 70211112).state = ChestLocked;
        if (plan.anchor() != 0) place(group, plan.anchor(),
                plan.kind() == NatlanLocks.Kind.SHRINE ? NatlanLocks.GATE : 73037124);
        if (plan.targets() != null)
            for (int config : plan.targets()) place(group, config, 73021142);
        if (plan.guards() != null) {
            for (int config : plan.guards()) {
                var monster = new SceneMonster();
                monster.config_id = config;
                monster.monster_id = 25500101;
                group.monsters.put(config, monster);
            }
            group.suites.getFirst().monsters = plan.guards();
            group.suites.getFirst().init(group);
        }
        return group;
    }

    @Test void allPlansKeepOriginalLockedChestsAndRequireTheirOwnObjectives() {
        assertEquals(85, NatlanLocks.PLANS.size());
        int total = 0;
        for (var entry : NatlanLocks.PLANS.entrySet()) {
            var plan = entry.getValue();
            var group = fixture(entry.getKey(), plan);
            var before = new HashMap<>(group.gadgets);
            NatlanExploration.prepare(3, group);
            NatlanExploration.prepare(3, group);
            assertTrue(group.natlan, () -> "Group " + group.id);
            assertEquals(group.gadgets.size(), group.suites.getFirst().sceneGadgets.size());
            for (int config : plan.chests()) {
                var meta = group.gadgets.get(config);
                assertSame(before.get(config), meta);
                assertEquals(ChestLocked, meta.state);
                assertTrue(meta.isOneoff);
                assertEquals("natlan", meta.rewardRegion);
                total++;
            }
            var starters = group.gadgets.values().stream()
                    .filter(g -> NatlanCourses.starter(g.gadget_id)).toList();
            switch (plan.kind()) {
                case CAMP -> {
                    assertTrue(starters.isEmpty());
                    var instance = new SceneGroupInstance(group, new TestWorld.TestPlayer());
                    for (int guard : plan.guards()) {
                        assertFalse(instance.isCampChestsUnlocked());
                        assertTrue(instance.defeatChestGuard(guard));
                        assertFalse(instance.defeatChestGuard(guard));
                    }
                    assertTrue(instance.isCampChestsUnlocked());
                    assertEquals(Set.copyOf(plan.chests()), group.campChests);
                }
                case SHRINE -> {
                    assertTrue(starters.isEmpty());
                    assertEquals(NatlanLocks.GATE, group.gadgets.get(plan.anchor()).gadget_id);
                }
                case TRAIL, TRIAL, BATTLE -> {
                    assertEquals(1, starters.size());
                    assertEquals(plan.kind() == NatlanLocks.Kind.BATTLE ? 70350082 : 70350083,
                            starters.getFirst().gadget_id);
                    if (plan.kind() == NatlanLocks.Kind.TRAIL) {
                        assertFalse(plan.targets().isEmpty());
                        assertEquals(plan.targets().size(), Set.copyOf(plan.targets()).size());
                        assertFalse(plan.hint().isBlank());
                    }
                }
            }
        }
        assertEquals(99, total);
    }

    @Test void missingTargetsAndChangedExportsDoNotUnlockOrAddRewards() {
        var plan = NatlanLocks.PLANS.get(133524022);
        var group = fixture(133524022, plan);
        group.suites.getFirst().gadgets.remove(plan.targets().getFirst());
        NatlanExploration.prepare(3, group);
        assertFalse(group.natlan);
        var changed = fixture(133524022, plan);
        place(changed, 22099, 70211022).state = ChestLocked;
        NatlanExploration.prepare(3, changed);
        assertFalse(changed.natlan);
        var scripted = fixture(133524022, plan);
        scripted.triggers.put("native", null);
        NatlanExploration.prepare(3, scripted);
        assertFalse(scripted.natlan);
    }

    @Test void allFiveMissingRewardsUseTheirExportedIdsAndOnlyAppearOnce() {
        assertEquals(5, NatlanLocks.LANDINGS.size());
        NatlanLocks.LANDINGS.forEach((id, landing) -> {
            var group = group(id);
            var first = place(group, 1, 70801090);
            first.route_id = 350100109;
            place(group, 2, 70801090);
            NatlanExploration.prepare(3, group);
            NatlanExploration.prepare(3, group);
            assertTrue(group.natlan);
            assertEquals(4, group.gadgets.size());
            assertEquals(0, first.route_id);
            assertFalse(first.start_route);
            var instance = new SceneGroupInstance(group, new TestWorld.TestPlayer());
            var chest = group.gadgets.get(landing.reward());
            assertTrue(chest.isOneoff);
            assertEquals(70211011, chest.gadget_id);
            var vars = instance.getCachedVariables();
            vars.put("ntSpirit1", 1);
            assertFalse(NatlanExploration.ready(group, vars));
            vars.put("ntSpirit2", 1);
            assertTrue(NatlanExploration.ready(group, vars));
            assertFalse(NatlanExploration.visible(instance, chest, null));
            vars.put("ntBest", 1);
            assertTrue(NatlanExploration.visible(instance, chest, null));
            instance.markScriptGadgetDestroyed(landing.reward());
            assertFalse(NatlanExploration.visible(instance, chest, null));
        });
    }

    @Test void arenaUnlocksOnlyTheRoundsCleared() {
        for (int rank = 0; rank <= 3; rank++)
            for (int round = 1; round <= 3; round++)
                assertEquals(round <= rank, NatlanLocks.earned(133521037, 37000 + round, rank));
        assertFalse(NatlanLocks.earned(133521037, 37999, 3));
    }
}
