package emu.grasscutter.game.dungeons;

import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.FightProperty;

/** Finish native defeat conditions when limbo holds a monster above zero HP. */
public final class TrounceDefeat {
    private TrounceDefeat() {}

    public static void check(EntityMonster monster) {
        var scene = monster.getScene();
        if (scene.getId() != 20342 || monster.getConfigId() != 1002
                || monster.getEntityTypeId() != 29150102) return;

        scene.getScheduler().scheduleDelayedTask(() -> {
            if (scene.getEntityById(monster.getId()) == monster && monster.isLimbo()
                    && monster.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP) == 1f) {
                scene.killEntity(monster);
            }
        }, 1);
    }

    public static void checkChessPair(EntityMonster objective) {
        var scene = objective.getScene();
        if (objective.getConfigId() != 4063 || objective.getGroupId() != 220258004
                || scene.getId() != 20258 || objective.getEntityTypeId() != 29122000) return;
        var king = scene.getEntityByConfigId(4035, objective.getGroupId());
        var queen = scene.getEntityByConfigId(4036, objective.getGroupId());
        if (king == null && queen == null) return;
        if (king != null && (!(king instanceof EntityMonster piece) || !isDown(piece, 29121101))) return;
        if (queen != null && (!(queen instanceof EntityMonster piece) || !isDown(piece, 29121201))) return;

        // Phase two's ANY_MONSTER_DIE trigger settles the objective after the last
        // piece leaves the group. Let it unlock the reward through the usual script.
        if (king != null) scene.killEntity(king);
        if (queen != null && scene.getEntityById(queen.getId()) == queen) scene.killEntity(queen);
    }

    private static boolean isDown(EntityMonster piece, int expectedId) {
        float hp = piece.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
        float max = piece.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
        // StageB_DyingManager enters Dying at 0.6%, with a permanent 0.5% floor.
        return piece.getEntityTypeId() == expectedId && Float.isFinite(max) && max > 0f
                && hp >= 0f && hp <= Math.max(1f, max * 0.006f);
    }
}
