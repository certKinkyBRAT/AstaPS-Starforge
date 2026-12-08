package emu.grasscutter.game.ability;

import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.utils.Utils;

final class WildHuntCorrosion {
    static final String METER = "_HP_CORROSION_VALUE";
    static final int METER_HASH = Utils.abilityHash(METER);

    private WildHuntCorrosion() {}

    static void finishIfDepleted(EntityMonster monster, float remaining) {
        // Both Instable handlers request KillSelf at <= 1% remaining. A partially
        // filled gray bar intentionally allows the red HP bar to recover.
        if (!(remaining >= 0f && remaining <= 0.01f)) return;
        var config = monster.getConfigEntityMonster();
        if (config == null || config.getAbilities() == null) return;
        boolean hasMechanic = config.getAbilities().stream().anyMatch(a -> a != null
                && ("Monster_WildHunt_Instable_Handler".equals(a.abilityName)
                || "Monster_WildHunt_Instable_Handler_LeyLineChallenge".equals(a.abilityName)));
        if (!hasMechanic) return;

        synchronized (monster) {
            var scene = monster.getScene();
            if (!monster.isAlive() || scene == null
                    || scene.getEntityById(monster.getId()) != monster) return;
            monster.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 0f);
            monster.checkIfDead();
            scene.killEntity(monster);
        }
    }
}
