package emu.grasscutter.game.dungeons;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.net.proto.AbilitySyncStateInfoOuterClass.AbilitySyncStateInfo;
import emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify;
import emu.grasscutter.utils.Utils;

/** Supplies the weekly Shogun's transformation permission to the client's native AI. */
public final class ShogunTransformation {
    private static final String TRANSFORM = "SGV_MONSTER_SHOUGUN_MITAKENARUKAMI_TRANSFORM";
    private static final String WEEKLY_ABILITY = "Monster_Shougun_Mitakenarukami_ToStage3_WeaklyDungeon";
    private static final String CHARGE_FULL = "UNIQUE_Monster_Shougun_Mitakenarukami_ChargeBarFull";

    private ShogunTransformation() {}

    private static boolean isWeeklyBoss(GameEntity entity) {
        return entity instanceof EntityMonster monster
                && monster.getEntityTypeId() == 29060203
                && monster.getGroupId() == 220125001
                && monster.getConfigId() == 1001
                && monster.getScene().getId() == 20125;
    }

    public static void addSpawnState(EntityMonster monster, AbilitySyncStateInfo.Builder state) {
        if (!isWeeklyBoss(monster)) return;
        state.addSgvDynamicValueMap(
                AbilityScalarValueEntry.newBuilder()
                        .setKey(AbilityString.newBuilder().setHash(Utils.abilityHash(TRANSFORM)))
                        .setFloatValue(1f));
    }

    public static void onModifierAdded(
            Player source, GameEntity entity, String ability, String modifier) {
        if (!WEEKLY_ABILITY.equals(ability) || !CHARGE_FULL.equals(modifier)
                || !isWeeklyBoss(entity) || source != entity.getScene().getHost()) return;

        // The client applies the full meter modifier, then selects its Transform skill.
        // Refresh the SGV in case the client's battle initialization reset its default to zero.
        entity.getScene().broadcastPacket(
                new PacketServerGlobalValueChangeNotify(entity, TRANSFORM, 1f));
        Grasscutter.getLogger().info(
                "Shogun gauge full, refreshed transformation permission for entity {}", entity.getId());
    }
}
