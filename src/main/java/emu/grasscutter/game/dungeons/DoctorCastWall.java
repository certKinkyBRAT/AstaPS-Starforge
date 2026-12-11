package emu.grasscutter.game.dungeons;

import emu.grasscutter.game.entity.EntityBaseGadget;
import emu.grasscutter.game.entity.EntityClientGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.utils.Utils;
import java.util.ArrayList;

/** Lifetime of Erosion's CastSpell wall and its avatar push colliders. */
public final class DoctorCastWall {
    public static final String KILL_WALL = "_ABILITY_DrData_CastSpell_Wall_Kill_";
    public static final String CAST_STAGE = "_ABILITY_DrData_Erosion_ErosionType_";
    public static final int KILL_HASH = Utils.abilityHash(KILL_WALL);
    public static final int STAGE_HASH = Utils.abilityHash(CAST_STAGE);

    private DoctorCastWall() {}

    public static boolean isWallPiece(int id) {
        return (id >= 42915031 && id <= 42915034) || id == 42915037
                || id == 42915039 || id == 42915040 || (id >= 42915043 && id <= 42915045)
                || id == 42915050;
    }

    public static boolean isBoss(EntityMonster monster) {
        return monster.getEntityTypeId() == 29150102 && monster.getScene().getId() == 20342
                && monster.getGroupId() == 220342001 && monster.getConfigId() == 1002;
    }

    public static void onCreate(EntityBaseGadget piece) {
        var scene = piece.getScene();
        if (scene.getId() != 20342 || !isWallPiece(piece.getGadgetId())) return;
        // ForceClear has a one-second modifier. The weekly far-wall timer is 35 seconds.
        // Cap individual copies even if their onRemoved or owner-global packet never arrives.
        int ticks = piece.getGadgetId() == 42915037 ? 1 : 35;
        scene.getScheduler().scheduleDelayedTask(() -> remove(scene, piece), ticks);
        // A queued action can arrive after cleanup. Check after the spawn notification.
        scene.getScheduler().scheduleDelayedTask(() -> {
            var owner = scene.getEntityByConfigId(1002, 220342001);
            if (!(owner instanceof EntityMonster boss) || !isBoss(boss) || released(boss)) {
                remove(scene, piece);
            }
        }, 1);
    }

    private static boolean released(EntityMonster boss) {
        var values = boss.getGlobalAbilityValues();
        return values.getOrDefault(KILL_WALL, 0f) == 1f || values.getOrDefault(CAST_STAGE, 0f) >= 3f;
    }

    public static void onTick(EntityMonster boss) {
        if (isBoss(boss) && released(boss)) clear(boss);
    }

    public static void clear(EntityMonster boss) {
        if (!isBoss(boss)) return;
        var scene = boss.getScene();
        for (var entity : new ArrayList<>(scene.getEntities().values())) {
            if (entity instanceof EntityBaseGadget piece && isWallPiece(piece.getGadgetId())) remove(scene, piece);
        }
    }

    private static void remove(Scene scene, EntityBaseGadget piece) {
        if (scene.getEntityById(piece.getId()) != piece) return;
        if (piece instanceof EntityClientGadget) scene.onPlayerDestroyGadget(piece.getId());
        else scene.removeEntity(piece);
    }
}
