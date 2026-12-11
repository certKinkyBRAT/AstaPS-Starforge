package emu.grasscutter.game.world;

import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;

/** Identifies the Cryo opening form in the two Narukami Island: Tenshukaku arenas. */
public final class SignoraCombatStartHelper {
    private SignoraCombatStartHelper() {}

    public static boolean hasWeeklyIntro(EntityMonster monster) {
        return isWeeklyForm(monster, 1003, 29050103);
    }

    public static boolean isCrimsonLotusMoth(GameEntity entity) {
        return entity instanceof EntityGadget gadget
                && gadget.getGadgetId() == 42905101
                && gadget.getOwner() instanceof EntityMonster signora
                && hasWeeklyIntro(signora);
    }

    public static boolean usesClientPlacement(EntityMonster monster, int gadgetId) {
        if (hasWeeklyIntro(monster)) {
            return gadgetId == 42905101 || (gadgetId >= 42905018 && gadgetId <= 42905021);
        }
        return isWeeklyForm(monster, 1004, 29050104)
                && gadgetId >= 42905217 && gadgetId <= 42905220;
    }

    public static boolean isWeeklyArena(Scene scene) {
        return scene != null && (scene.getId() == 20114 || scene.getId() == 20115);
    }

    public static void syncClimate(Player player, int climate) {
        var buffs = player.getBuffManager();
        buffs.removeBuff(30);
        buffs.removeBuff(31);
        buffs.removeBuff(32);
        if (climate == 3) {
            buffs.addBuff(300005);
            buffs.addBuff(300015);
        } else if (climate == 4) {
            buffs.addBuff(300011);
            buffs.addBuff(300009);
        }
    }

    private static boolean isWeeklyForm(EntityMonster monster, int configId, int monsterId) {
        int sceneId = monster.getScene().getId();
        int groupId = monster.getGroupId();
        return ((sceneId == 20114 && groupId == 220114001)
                        || (sceneId == 20115 && groupId == 220115001))
                && monster.getConfigId() == configId
                && monster.getEntityTypeId() == monsterId;
    }
}
