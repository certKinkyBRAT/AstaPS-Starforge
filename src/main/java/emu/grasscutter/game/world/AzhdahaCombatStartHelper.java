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

    public static boolean hasWeeklyIntro(EntityMonster monster) {
        if (monster.getEntityTypeId() / 100 != 290401 || monster.getConfigId() != 1001) return false;
        int scene = monster.getScene().getId();
        return scene == 20106 || scene == 20108 || scene == 20109 || scene == 20110;
    }

    public static boolean blocksElementalAttack(GameEntity entity, String ability) {
        if (!(entity instanceof EntityMonster boss) || ability == null || !hasWeeklyIntro(boss)) return false;
        boolean cryoVariant = boss.getScene().getId() == 20109 || boss.getScene().getId() == 20110;
        return switch (ability) {
            case "Monster_Dahaka_ElementSpring_Ice", "Monster_Dahaka_ElementBurst_Ice" ->
                    !boss.hasFinalInfusion() || !cryoVariant;
            case "Monster_Dahaka_ElementSpring_Electric", "Monster_Dahaka_ElementBurst_Electric" ->
                    !boss.hasFinalInfusion() || cryoVariant;
            default -> false;
        };
    }

    public static boolean isOpeningSeal(GameEntity entity, String ability, String modifier) {
        return entity instanceof EntityMonster monster && hasWeeklyIntro(monster)
                && "Monster_Dahaka_SealedEffect".equals(ability)
                && ("Dahaka_Debut".equals(modifier) || "Dahaka_Debut_Effect".equals(modifier));
    }
}
