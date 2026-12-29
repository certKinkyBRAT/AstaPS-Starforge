package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.scripts.data.*;
import java.util.*;
import org.junit.jupiter.api.Test;

@org.junit.jupiter.api.extension.ExtendWith(emu.grasscutter.ServerResourceFixture.class)
class SnezhnayaLocksTest {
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

    private static SceneGroup vault(SnezhnayaVault vault) {
        var group = group(vault.group);
        var suite = group.suites.getFirst();
        for (int n = 1; n <= 13; n++) {
            if (vault == SnezhnayaVault.EAST ? n == 7 : n == 1) continue;
            var g = new SceneGadget();
            g.config_id = (vault == SnezhnayaVault.EAST ? 5000 : 145000) + n;
            g.gadget_id = g.config_id == vault.gate ? 73190018
                    : g.config_id == 5002 || g.config_id == 145012 ? 73190024 : 70217045;
            g.state = g.gadget_id == 73190018 ? 0 : 101;
            g.group = group;
            group.gadgets.put(g.config_id, g);
            suite.gadgets.add(g.config_id);
        }
        suite.init(group);
        return group;
    }

    @Test void twoCompleteSetsAndOneDustPerVaultRegardlessOfIterationOrder() {
        for (var vault : SnezhnayaVault.values()) {
            var g = vault(vault);
            SnezhnayaExploration.prepare(3, g);
            var vars = new HashMap<String, Integer>();
            assertFalse(SnezhnayaExploration.complete(g, vars));
            vars.put("szVisit" + vault.gate, 1);
            assertTrue(SnezhnayaExploration.complete(g, vars));
            var rewards = new HashSet<Integer>();
            for (var pickup : g.gadgets.values()) {
                if (pickup.config_id == vault.gate) continue;
                assertTrue(pickup.isOneoff);
                assertEquals("snez-vault", pickup.chestType);
                assertFalse(SnezhnayaExploration.unlocked(g, vars, pickup));
                assertTrue(SnezhnayaExploration.unlocked(g, Map.of("szDone", 1), pickup));
                assertTrue(rewards.add(vault.reward(pickup.config_id, pickup.gadget_id)));
            }
            assertEquals(Set.of(105006, 47513, 47523, 47533, 47543, 47553,
                    48513, 48523, 48533, 48543, 48553), rewards);
        }
    }

    @Test void noKeyCostForDoorOnlyPartialOrOverriddenSuites() {
        assertNull(SnezhnayaVault.forGroup(133711025));
        for (var vault : SnezhnayaVault.values()) {
            var g = vault(vault);
            var relic = g.gadgets.values().stream().filter(p -> p.gadget_id == 70217045).findFirst().orElseThrow();
            relic.drop_id = 999;
            SnezhnayaExploration.prepare(3, g);
            assertFalse(g.snezhnaya);
            assertTrue(g.gadgets.values().stream().noneMatch(p -> "snez-vault".equals(p.chestType)));
            relic.drop_id = 0;
            g.suites.getFirst().gadgets.remove(Integer.valueOf(relic.config_id));
            assertFalse(vault.prepare(g));
            assertEquals(0, vault.reward(relic.config_id, 73190024));
            assertEquals(0, vault.reward(vault.gate, 70217045));
        }
    }

    @Test void fourGalleryChestsRequireAllFiveUniquePaintings() {
        var g = group(133709095);
        for (int id : List.of(95001, 95002, 95004, 95005)) {
            var chest = new SceneGadget();
            chest.gadget_id = 70211102;
            chest.group = g;
            chest.config_id = id;
            chest.pos = new Position();
            chest.state = 101;
            g.gadgets.put(id, chest);
            g.suites.getFirst().gadgets.add(id);
        }
        SnezhnayaExploration.prepare(3, g);
        SnezhnayaExploration.prepare(3, g);
        assertEquals(8, g.suites.getFirst().sceneGadgets.size());
        var vars = new HashMap<String, Integer>();
        for (int config = 985010; config < 985014; config++) {
            assertFalse(SnezhnayaExploration.complete(g, vars));
            vars.put("szVisit" + config, 1);
        }
        assertTrue(SnezhnayaExploration.complete(g, vars));
        assertTrue(SnezhnayaExploration.objective(133709446, 73094150));
        assertFalse(SnezhnayaExploration.objective(133709095, 73094150));
        vars.put("szDone", 1);
        assertFalse(SnezhnayaExploration.unlocked(g, vars, g.gadgets.get(95001)));
        vars.put("szBoth", 1);
        assertEquals(4, g.gadgets.values().stream()
                .filter(chest -> SnezhnayaExploration.unlocked(g, vars, chest)).count());
    }

    @Test void onlyTheLocalQuestFlagOrCompletedQuestUnlocksTheChest() {
        var p = new TestWorld.TestPlayer();
        assertFalse(SnezhnayaQuestSites.earned(p));
        p.getQuestGlobalVariables().put(7716101, 1);
        p.getQuestGlobalVariables().put(7716103, 1);
        assertFalse(SnezhnayaQuestSites.earned(p));
        p.getQuestGlobalVariables().put(7716102, 1);
        assertTrue(SnezhnayaQuestSites.earned(p));
        p.getQuestGlobalVariables().clear();
        p.getQuestManager().getMainQuests().put(77161, new emu.grasscutter.game.quest.GameMainQuest(p, 77161) {
            @Override public boolean isFinished() { return true; }
        });
        assertTrue(SnezhnayaQuestSites.earned(p));
    }
}
