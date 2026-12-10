package emu.grasscutter.game.dungeons;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.ability.actions.ActionSetAnimatorBool;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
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
    public static final String STAGE = "_MONSTER_SHOUGUN_MITAKENARUKAMI_STAGE_";
    public static final int STAGE_HASH = Utils.abilityHash(STAGE);

    public static void onStageChanged(Player source, GameEntity entity, float stage) {
        if (!isWeeklyBoss(entity) || source != entity.getScene().getHost()) return;
        var monster = (EntityMonster) entity;
        if (!monster.enterShogunStun(stage)) return;
        Grasscutter.getLogger().info("Weekly Shogun {} entered stun, restoring party energy", entity.getId());
        for (var player : monster.getScene().getPlayers()) {
            for (var avatar : player.getTeamManager().getActiveTeam()) {
                if (!avatar.isAlive()) continue;
                var energy = avatar.GetEnergyProp(avatar.getAvatar());
                if (energy == FightProperty.FIGHT_PROP_CUR_SPECIAL_ENERGY) {
                    avatar.addSpecialEnergy(avatar.getFightProperty(FightProperty.FIGHT_PROP_MAX_SPECIAL_ENERGY));
                } else if (energy != null) {
                    avatar.addAbilityEnergy(100f);
                }
            }
        }
    }

    private static final float MAX_CHARGE = 900f;

    private ShogunTransformation() {}

    public static boolean isWeeklyBoss(GameEntity entity) {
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
        if (WEEKLY_ABILITY.equals(ability) && CHARGE_FULL.equals(modifier)) {
            enableTransform(source, entity);
        }
    }

    public static void onChargeChanged(Player source, GameEntity entity, float previous, float value) {
        if (previous < MAX_CHARGE && Float.isFinite(value) && value >= MAX_CHARGE) {
            enableTransform(source, entity);
        }
    }

    private static void enableTransform(Player source, GameEntity entity) {
        if (!isWeeklyBoss(entity) || !entity.isAlive() || source != entity.getScene().getHost()) return;

        // Mirror CanTransform when the gauge is full. Re-sending an SGV with the same value
        // can leave its modifier untouched, so synchronize its animator parameter as well.
        entity.getScene().broadcastPacket(
                new PacketServerGlobalValueChangeNotify(entity, TRANSFORM, 1f));
        ActionSetAnimatorBool.sync(entity, "TransformState", true);
        Grasscutter.getLogger().info(
                "Shogun gauge full, enabled TransformState for entity {}", entity.getId());
    }
}
