package emu.grasscutter.game.world;

import emu.grasscutter.game.entity.EntityMonster;

/** Identifies the Cryo opening form in the two Narukami Island: Tenshukaku arenas. */
public final class SignoraCombatStartHelper {
    private SignoraCombatStartHelper() {}

    public static boolean hasWeeklyIntro(EntityMonster monster) {
        return isWeeklyForm(monster, 1003, 29050103);
    }

    public static boolean usesClientPlacement(EntityMonster monster, int gadgetId) {
        if (hasWeeklyIntro(monster)) {
            return gadgetId == 42905101 || (gadgetId >= 42905018 && gadgetId <= 42905021);
        }
        return isWeeklyForm(monster, 1004, 29050104)
                && gadgetId >= 42905217 && gadgetId <= 42905220;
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
