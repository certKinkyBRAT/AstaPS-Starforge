package emu.grasscutter.game.dungeons;

import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.world.Scene;

/** Combat rules specific to Joururi Workshop. */
public final class JoururiWorkshop {
    private static final int SCENE_ID = 20154;
    private static final int PHASE_TWO_BOSS = 29070104;
    private static final String PHASE_TWO_SHIELD = "UNIQUE_Monster_Nada_Stage02_Shield";

    private JoururiWorkshop() {}

    public static boolean isArena(Scene scene) {
        return scene != null && scene.getId() == SCENE_ID;
    }

    public static boolean isPhaseTwoShield(GameEntity target, String modifierName) {
        return PHASE_TWO_SHIELD.equals(modifierName)
                && target instanceof EntityMonster monster
                && monster.getEntityTypeId() == PHASE_TWO_BOSS
                && target.getScene() != null
                && target.getScene().getId() == SCENE_ID;
    }

}
