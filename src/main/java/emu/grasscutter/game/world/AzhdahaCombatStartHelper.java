package emu.grasscutter.game.world;

import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;

public final class AzhdahaCombatStartHelper {
    private AzhdahaCombatStartHelper() {}

    public static boolean isOpeningSeal(GameEntity entity, String ability, String modifier) {
        if (!(entity instanceof EntityMonster monster) || monster.getEntityTypeId() / 100 != 290401
                || !"Monster_Dahaka_SealedEffect".equals(ability)) return false;
        int scene = entity.getScene().getId();
        return (scene == 20106 || scene == 20108 || scene == 20109 || scene == 20110)
                && ("Dahaka_Debut".equals(modifier) || "Dahaka_Debut_Effect".equals(modifier));
    }
}
