package emu.grasscutter.game.dungeons;

import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.FightProperty;

/** Finish native defeat conditions when limbo holds the last hit point. */
public final class TrounceDefeat {
    private TrounceDefeat() {}

    public static void check(EntityMonster monster) {
        var scene = monster.getScene();
        int config = monster.getConfigId();
        boolean erosion = scene.getId() == 20342 && config == 1002
                && monster.getEntityTypeId() == 29150102;
        boolean chess = scene.getId() == 20258 && monster.getGroupId() == 220258004
                && (config == 4035 || config == 4036);
        if (!erosion && !chess) return;

        // Allow the normal hit, client revive and death callbacks to finish first.
        scene.getScheduler().scheduleDelayedTask(() -> {
            if (scene.getEntityById(monster.getId()) != monster || !atFloor(monster)) return;
            if (chess) {
                var partner = scene.getEntityByConfigId(config == 4035 ? 4036 : 4035, monster.getGroupId());
                if (partner != null && (!(partner instanceof EntityMonster piece) || !atFloor(piece))) return;
                var objective = scene.getEntityByConfigId(4063, monster.getGroupId());
                if (objective instanceof EntityMonster dummy && dummy.getEntityTypeId() == 29122000) {
                    scene.killEntity(dummy);
                }
            } else {
                scene.killEntity(monster);
            }
        }, 1);
    }

    private static boolean atFloor(EntityMonster monster) {
        return monster.isLimbo() && monster.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP) == 1f;
    }
}
