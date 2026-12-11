package emu.grasscutter.game.world;

import emu.grasscutter.game.entity.EntityMonster;

/** Identifies the Cryo opening form in the two Narukami Island: Tenshukaku arenas. */
public final class SignoraCombatStartHelper {
    private SignoraCombatStartHelper() {}

    public static boolean hasWeeklyIntro(EntityMonster monster) {
        int sceneId = monster.getScene().getId();
        int groupId = monster.getGroupId();
        return ((sceneId == 20114 && groupId == 220114001)
                        || (sceneId == 20115 && groupId == 220115001))
                && monster.getConfigId() == 1003
                && monster.getEntityTypeId() == 29050103;
    }
}
