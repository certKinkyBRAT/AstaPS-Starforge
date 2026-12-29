package emu.grasscutter.game.quest;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class LoomingShadowsTest {
    @Test void eachPortalLeadsToExactlyOneMatchingFight() {
        assertEquals(6, LoomingShadows.STAGES.size());
        assertEquals(6, LoomingShadows.STAGES.stream().map(s -> s.dungeon()).distinct().count());
        for (var stage : LoomingShadows.STAGES) {
            assertEquals(stage.parent() * 100 + 2, stage.entry());
            assertEquals(stage.arrival() - 1, stage.fight());
            assertFalse(LoomingShadows.battle(stage.fight(), 3));
            assertTrue(LoomingShadows.battle(stage.fight(), stage.scene()));
            var matches = SnezhnayaEncounters.OBJECTIVES.stream()
                    .filter(o -> o.sceneId() == stage.scene() && o.questId() == stage.fight()).toList();
            assertEquals(1, matches.size());
            assertEquals(Integer.toString(stage.fight()), matches.getFirst().rounds().getFirst().signal());
        }
    }
}
