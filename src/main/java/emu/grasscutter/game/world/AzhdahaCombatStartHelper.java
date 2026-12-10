package emu.grasscutter.game.world;

import com.google.protobuf.ByteString;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.ability.Ability;
import emu.grasscutter.game.player.Player;
import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.game.entity.EntityBaseGadget;
import emu.grasscutter.game.entity.EntityClientGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.net.proto.AnimatorParameterValueInfoOuterClass.AnimatorParameterValueInfo;
import emu.grasscutter.net.proto.AnimatorParameterValueInfoPairOuterClass.AnimatorParameterValueInfoPair;
import emu.grasscutter.net.proto.ForwardTypeOuterClass.ForwardType;
import emu.grasscutter.server.packet.send.PacketAbilityInvocationsNotify;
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

    public static boolean isInfusionLock(EntityMonster monster,
            emu.grasscutter.data.binout.AbilityData ability, emu.grasscutter.data.binout.AbilityModifier modifier) {
        if (ability == null || ability.abilityName == null || ability.modifiers == null || modifier == null
                || modifier.state != emu.grasscutter.data.binout.AbilityModifier.State.LockHP
                || !hasWeeklyIntro(monster)) return false;
        return switch (ability.abilityName) {
            case "Monster_Dahaka_Switch_Fire", "Monster_Dahaka_Switch_Water",
                    "Monster_Dahaka_Switch_Ice", "Monster_Dahaka_Switch_Electric" ->
                    ability.modifiers.get(ability.abilityName.substring("Monster_".length())) == modifier;
            default -> false;
        };
    }

    public static void onPlayerSkill(emu.grasscutter.game.player.Player player, int skillId) {
        var scene = player.getScene();
        if (scene == null) return;
        int id = scene.getId();
        if ((id != 20106 && id != 20108 && id != 20109 && id != 20110)
                || scene.getPlayerCount() != 1 || player != scene.getHost()) return;
        var depot = player.getTeamManager().getCurrentAvatarEntity().getAvatar().getSkillDepot();
        if (depot == null || (skillId != depot.getEnergySkill()
                && (depot.getSkills() == null || !depot.getSkills().contains(skillId)))) return;
        if (scene.getFirstEntityByConfigId(1001) instanceof EntityMonster boss && hasWeeklyIntro(boss)) {
            boss.onActiveAvatarSkill();
        }
    }

    private static void send(EntityMonster boss, AbilityInvokeArgument type, ByteString data) {
        boss.getScene().broadcastPacket(new PacketAbilityInvocationsNotify(AbilityInvokeEntry.newBuilder()
                .setEntityId(boss.getId()).setArgumentType(type).setAbilityData(data)
                .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL).build()));
    }

    private static void global(EntityMonster boss, String key, float value) {
        boss.getGlobalAbilityValues().put(key, value);
        send(boss, AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_GLOBAL_FLOAT_VALUE,
                AbilityScalarValueEntry.newBuilder().setKey(AbilityString.newBuilder().setStr(key))
                        .setFloatValue(value).build().toByteString());
    }

    public static void enterFirstSwitch(EntityMonster boss) {
        global(boss, "_STAGE_", 2f);
        setCombatPose(boss, 151);
    }

    public static void finishFirstSwitch(EntityMonster boss) {
        int scene = boss.getScene().getId();
        boolean hydro = scene == 20108 || scene == 20110;
        global(boss, hydro ? "_DAHAKA_WATER_" : "_DAHAKA_FIRE_", 1f);
        global(boss, hydro ? "_SHADERTYPE_WATER_" : "_SHADERTYPE_FIRE_", 1f);
        global(boss, "_DAHAKA_ELEMENTTYPE_TAG_LOWER_", hydro ? 3f : 2f);
        global(boss, "_ENVIROMENTTYPE_", hydro ? 2f : 1f);
        global(boss, "_STAGE_", 3f);
        setCombatPose(boss, 201);
    }

    public static void enterFinalSwitch(EntityMonster boss) {
        global(boss, "_STAGE_", 4f);
        // The 7.2 host reports pose changes as an integer parameter inside payload field 4.
        // Switch02 and its return-to-center variant both require pose 251.
        setCombatPose(boss, 251);
    }

    private static void setCombatPose(EntityMonster boss, int pose) {
        boss.setPoseId(pose);
        var pair = AnimatorParameterValueInfoPair.newBuilder().setNameId(-1738486318)
                .setAnimatorPara(AnimatorParameterValueInfo.newBuilder().setIntVal(pose)).build();
        var payload = UnknownFieldSet.newBuilder().addField(4, UnknownFieldSet.Field.newBuilder()
                .addLengthDelimited(pair.toByteString()).build()).build();
        send(boss, AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_SET_POSE_PARAMETER,
                payload.toByteString());
    }

    public static void finishFinalSwitch(EntityMonster boss) {
        int scene = boss.getScene().getId();
        boolean electro = scene == 20106 || scene == 20108;
        global(boss, electro ? "_DAHAKA_ELECTRIC_" : "_DAHAKA_ICE_", 1f);
        global(boss, electro ? "_SHADERTYPE_ELECTRIC_" : "_SHADERTYPE_ICE_", 1f);
        global(boss, "_DAHAKA_ELEMENTTYPE_TAG_UPPER_", electro ? 3f : 2f);
        global(boss, "_ENVIROMENTTYPE_", electro ? 4f : 3f);
        global(boss, "_STAGE_", 5f);
        setCombatPose(boss, 301);
        if (boss.getScene().getId() == 20106 || boss.getScene().getId() == 20109) {
            global(boss, "_DAHAKA_FIRE_", 0f);
            for (var entity : new java.util.ArrayList<>(boss.getScene().getEntities().values())) {
                if (entity instanceof EntityBaseGadget gadget && isPyroHazard(gadget.getGadgetId())) {
                    if (entity instanceof EntityClientGadget) boss.getScene().onPlayerDestroyGadget(entity.getId());
                    else boss.getScene().removeEntity(entity);
                }
            }
        }
    }

    public static boolean handleHydroRoar(Player player, AbilityInvokeEntry entry) {
        // The host sends the second Hydro affix ability's first modifier action on Roar_AS.
        // Modifier IDs are reused on removal, so the generic lookup can resolve a stale owner.
        var head = entry.getHead();
        if (entry.getArgumentType() != AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_ACTION_CREATE_GADGET
                || head.getInstancedAbilityId() != 2 || head.getLocalId() != 32771) return false;
        var scene = player.getScene();
        if (scene == null || (scene.getId() != 20108 && scene.getId() != 20110)
                || player != scene.getHost()
                || !(scene.getEntityById(entry.getEntityId()) instanceof EntityMonster boss)
                || !hasWeeklyIntro(boss)) return false;
        var data = GameData.getAbilityData("Monster_Dahaka_Roar_Water");
        if (data == null || data.modifiers == null) return false;
        var modifier = data.modifiers.get("Dahaka_Roar_CreateWaterBall");
        if (modifier == null || modifier.onAdded == null) return false;
        for (var action : modifier.onAdded) {
            if (action.gadgetID == 42904033) {
                player.getAbilityManager().executeAction(new Ability(data, boss, player),
                        action, entry.getAbilityData(), boss);
                return true;
            }
        }
        return false;
    }

    public static Position electroWaveOrigin(GameEntity owner, int gadgetId,
            java.util.Map<String, Object> born, Position fallback) {
        if (gadgetId != 42904025 || !(owner instanceof EntityMonster boss) || !hasWeeklyIntro(boss)
                || born == null || !(born.get("NONIAFMFFBP") instanceof java.util.Map<?, ?> point))
            return fallback;
        if (point.get("x") instanceof Number x && point.get("y") instanceof Number y
                && point.get("z") instanceof Number z)
            return new Position(x.floatValue(), y.floatValue(), z.floatValue());
        return fallback;
    }

    // Fire fields, Hydro ball anchors, and Electro wave sections coexist at individual positions.
    public static boolean isParallelAttackGadget(int id) {
        return id == 42904016 || id == 42904033 || id == 42904025 || (id >= 42904037 && id <= 42904042);
    }

    public static void onFireAreaCreated(EntityBaseGadget gadget) {
        if (gadget.getGadgetId() != 42904016) return;
        var scene = gadget.getScene();
        if (scene.getId() != 20106 && scene.getId() != 20109) return;
        // Dahaka_Lava_Explode places the field at its own ground position and consumes the marker.
        for (var entity : scene.getEntities().values()) {
            if (entity instanceof EntityBaseGadget marker && marker.getGadgetId() == 42904015
                    && marker.getPosition().computeDistance(gadget.getPosition()) < 0.5) {
                removeHazard(scene, marker);
            }
        }
        // Dahaka_FireArea expires after 30 seconds. A server copy may miss its onRemoved KillSelf.
        scene.getScheduler().scheduleDelayedTask(() -> {
            if (scene.getEntityById(gadget.getId()) != gadget) return;
            removeHazard(scene, gadget);
        }, 30);
    }

    private static void removeHazard(Scene scene, EntityBaseGadget gadget) {
        if (gadget instanceof EntityClientGadget) scene.onPlayerDestroyGadget(gadget.getId());
        else scene.removeEntity(gadget);
    }

    public static boolean isPyroHazard(int id) {
        return id == 42904010 || id == 42904012 || id == 42904013 || id == 42904015 || id == 42904016;
    }

    public static boolean blocksPyroHazard(Scene scene, int id) {
        if (!isPyroHazard(id) || (scene.getId() != 20106 && scene.getId() != 20109)) return false;
        return scene.getFirstEntityByConfigId(1001) instanceof EntityMonster boss
                && hasWeeklyIntro(boss) && boss.hasFinalInfusion();
    }

    public static boolean blocksElementalAttack(GameEntity entity, String ability) {
        if (!(entity instanceof EntityMonster boss) || ability == null || !hasWeeklyIntro(boss)) return false;
        boolean cryoVariant = boss.getScene().getId() == 20109 || boss.getScene().getId() == 20110;
        return switch (ability) {
            case "Monster_Dahaka_ElementSpring_Ice", "Monster_Dahaka_ElementBurst_Ice" ->
                    !boss.hasFinalInfusion() || !cryoVariant;
            case "Monster_Dahaka_ElementSpring_Electric", "Monster_Dahaka_ElementBurst_Electric" ->
                    !boss.hasFinalInfusion() || cryoVariant;
            case "Monster_Dahaka_CreateFireArea", "Monster_Dahaka_Roar_Fire",
                    "Dahaka_Meteor_Pos_CreateLava" -> boss.hasFinalInfusion();
            default -> false;
        };
    }

    public static boolean isOpeningSeal(GameEntity entity, String ability, String modifier) {
        return entity instanceof EntityMonster monster && hasWeeklyIntro(monster)
                && "Monster_Dahaka_SealedEffect".equals(ability)
                && ("Dahaka_Debut".equals(modifier) || "Dahaka_Debut_Effect".equals(modifier));
    }
}
