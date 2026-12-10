package emu.grasscutter.game.world;

import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;

public final class AzhdahaCombatStartHelper {
    public static final class Seal {
        private final java.util.Map<Integer, Runnable> removals = new java.util.HashMap<>();
        private boolean broken;
        private int debutId = -1;

        public synchronized boolean isDebut(int id) {
            return !broken && debutId == id;
        }

        public synchronized void attach(int id, boolean debut, Runnable remove) {
            if (debut) debutId = id;
            if (broken) remove.run();
            else removals.put(id, remove);
        }

        public synchronized void release() {
            broken = true;
            removals.values().forEach(Runnable::run);
            removals.clear();
        }
    }
    private AzhdahaCombatStartHelper() {}

    public static boolean isOpeningSeal(GameEntity entity, String ability, String modifier) {
        if (!(entity instanceof EntityMonster monster) || monster.getEntityTypeId() / 100 != 290401
                || !"Monster_Dahaka_SealedEffect".equals(ability)) return false;
        int scene = entity.getScene().getId();
        return (scene == 20106 || scene == 20108 || scene == 20109 || scene == 20110)
                && ("Dahaka_Debut".equals(modifier) || "Dahaka_Debut_Effect".equals(modifier));
    }
}
