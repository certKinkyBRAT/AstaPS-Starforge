package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.GadgetData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.props.SceneType;
import org.junit.jupiter.api.Test;

final class ErodedAttackCleanupTest {
    @Test
    void defeatRemovesExistingAttackAndRejectsLateSpawnWhilePreservingReward() {
        var world = TestWorld.create(new TestWorld.TestPlayer());
        var scene = new TestWorld.TestScene(world, 20236, SceneType.SCENE_DUNGEON);
        var attack = gadget(scene, 42911037);
        var reward = gadget(scene, 70210106);
        scene.getEntities().put(attack.getId(), attack);
        scene.getEntities().put(reward.getId(), reward);
        assertFalse(scene.blocksErodedAttack(attack.getGadgetId()));
        scene.clearErodedAttacks();
        assertFalse(scene.getEntities().containsKey(attack.getId()));
        scene.addEntity(attack);
        assertFalse(scene.getEntities().containsKey(attack.getId()));
        assertSame(reward, scene.getEntities().get(reward.getId()));
        assertFalse(scene.blocksErodedAttack(73017005));
        assertFalse(scene.blocksErodedAttack(70210106));
    }

    private EntityGadget gadget(Scene scene, int id) {
        var data = GameData.getGadgetDataMap();
        var previous = data.put(id, new GadgetData());
        try {
            return new EntityGadget(scene, id, new Position(), new Position(), null, 0, 0, false);
        } finally {
            if (previous == null) data.remove(id);
            else data.put(id, previous);
        }
    }
}
