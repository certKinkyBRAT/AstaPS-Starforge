package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.scripts.data.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class SnezhnayaExplorationTest {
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

    @Test void nativeScriptsTrialsAndOverridesTakePriority() {
        var g = group(133708011, 73094048, 70210137);
        g.suites.getFirst().triggers = List.of("trigger");
        SnezhnayaExploration.prepare(3, g);
        assertFalse(g.snezhnaya);
        g.suites.getFirst().triggers = List.of();
        g.timeTrial = true;
        SnezhnayaExploration.prepare(3, g);
        assertFalse(g.snezhnaya);
        g.timeTrial = false;
        SnezhnayaExploration.prepare(4, g);
        assertFalse(g.snezhnaya);
        g.gadgets.get(2).drop_tag = "custom";
        SnezhnayaExploration.prepare(3, g);
        SnezhnayaExploration.prepare(3, g);
        assertEquals(3, g.suites.getFirst().sceneGadgets.size());
        assertEquals("custom", g.gadgets.get(2).drop_tag);
        assertEquals(101, g.gadgets.get(11001).state);
    }

    @Test void regionPickupsHaveCorrectIdentityAndLifetime() {
        var g = group(133709111, 73094157, 73168009, 73168017, 73176013);
        SnezhnayaExploration.prepare(3, g);
        for (int i = 1; i <= 3; i++) {
            assertTrue(g.gadgets.get(i).isOneoff);
            assertEquals(4022 + i, g.gadgets.get(i).point_type);
        }
        assertEquals(8100600, g.gadgets.get(4).chest_drop_id);
        assertTrue(OpenWorldSpawnHelper.isPermanentGather(107035));
        assertTrue(OpenWorldSpawnHelper.isPermanentGather(107036));
        assertEquals(33, SnezhnayaExploreSpawnHelper.SUPPLEMENT.size());
        assertEquals(5, SnezhnayaExploreSpawnHelper.MEETINGS.size());
    }

    @Test void mixedObjectivesAndGuardsCannotBeSkipped() {
        var g = group(133708090, 73094048, 73094008);
        SnezhnayaExploration.prepare(3, g);
        var vars = new HashMap<String, Integer>();
        var chest = g.gadgets.get(90018);
        assertFalse(SnezhnayaExploration.unlocked(g, vars, chest));
        vars.put("szVisit1", 1);
        assertFalse(SnezhnayaExploration.complete(g, vars));
        vars.put("szVisit2", 1);
        assertTrue(SnezhnayaExploration.complete(g, vars));
        vars.put("szDone", 1);
        assertTrue(SnezhnayaExploration.unlocked(g, vars, chest));
        assertTrue(SnezhnayaExploration.combatCamp(133707128));
        assertFalse(SnezhnayaExploration.combatCamp(133708090));
    }

    @Test void bothCourtsMustReturnBeforeSharedReward() {
        var g = group(133707130, 73176080, 73176079);
        SnezhnayaExploration.prepare(3, g);
        var chest = g.gadgets.get(130004);
        assertFalse(SnezhnayaExploration.unlocked(g, Map.of("szDone", 1), chest));
        assertTrue(SnezhnayaExploration.unlocked(g, Map.of("szDone", 1, "szBoth", 1), chest));
        assertFalse(SnezhnayaExploration.unlocked(g, Map.of("szBoth", 1), chest));
    }

    @Test void drawingsUseDetectorConfigOnlyAndStayBehindBarriers() {
        var g = group(133705006, 73174074, 73176035);
        var marker = g.gadgets.remove(1);
        marker.config_id = 6008;
        g.gadgets.put(6008, marker);
        g.suites.getFirst().gadgets.set(0, 6008);
        SnezhnayaExploration.prepare(3, g);
        var drawing = g.gadgets.get(6009);
        assertEquals(73174075, drawing.gadget_id);
        assertEquals("snez-attachment", drawing.chestType);
        assertTrue(drawing.isOneoff);
        assertNull(marker.chestType);
        assertFalse(SnezhnayaExploration.unlocked(g, Map.of(), drawing));
        assertTrue(SnezhnayaExploration.unlocked(g, Map.of("szDone", 1), drawing));
        assertTrue(SnezhnayaExploration.plunge("FallingAttack_Low"));
        assertFalse(SnezhnayaExploration.plunge("NormalAttack"));
    }
}
