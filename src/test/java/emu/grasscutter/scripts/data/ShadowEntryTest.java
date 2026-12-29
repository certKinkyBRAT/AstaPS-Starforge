package emu.grasscutter.scripts.data;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.world.Position;
import org.junit.jupiter.api.Test;

class ShadowEntryTest {
    @Test void useListedDungeonEntryOnlyForTheBrokenExports() {
        var scene = new SceneConfig();
        scene.born_pos = new Position(414.348f, 414.348f, 312.066f);
        scene.repairShadowEntry(51343);
        assertEquals(499.603f, scene.born_pos.getY());
        var zero = new Position();
        scene.born_pos = zero;
        scene.repairShadowEntry(51344);
        assertSame(zero, scene.born_pos);
        scene.repairShadowEntry(51345);
        assertEquals(506.227f, scene.born_pos.getY());
        var custom = new Position(400, 507, 320);
        scene.born_pos = custom;
        scene.repairShadowEntry(51345);
        assertSame(custom, scene.born_pos);
    }
}
