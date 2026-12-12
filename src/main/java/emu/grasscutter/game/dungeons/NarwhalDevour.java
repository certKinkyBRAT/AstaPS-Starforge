package emu.grasscutter.game.dungeons;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.AbilityInvokeArgumentOuterClass.AbilityInvokeArgument;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AnimatorParameterValueInfoOuterClass.AnimatorParameterValueInfo;
import emu.grasscutter.net.proto.AnimatorParameterValueInfoPairOuterClass.AnimatorParameterValueInfoPair;
import emu.grasscutter.net.proto.CombatInvokeEntryOuterClass.CombatInvokeEntry;
import emu.grasscutter.net.proto.CombatTypeArgumentOuterClass.CombatTypeArgument;
import emu.grasscutter.net.proto.EvtAnimatorParameterInfoOuterClass.EvtAnimatorParameterInfo;
import emu.grasscutter.net.proto.ForwardTypeOuterClass.ForwardType;
import emu.grasscutter.server.packet.send.PacketAbilityInvocationsNotify;
import emu.grasscutter.server.packet.send.PacketCombatInvocationsNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;
import java.util.HashSet;
import java.util.Set;
import emu.grasscutter.server.packet.send.PacketServerGlobalValueChangeNotify;

/** The Shadow room (x=4604) and the surface (x=0) share a single dungeon scene. */
public final class NarwhalDevour {
    private static final int GROUP = 220199001;

    private final Set<Integer> returning = new HashSet<>();
    private boolean inside;
    private int victories;
    private int nextDevour;

    public static EntityMonster boss(Scene scene) {
        if (scene.getId() == 20199
                && scene.getEntityByConfigId(1001, GROUP) instanceof EntityMonster monster
                && monster.getNarwhalDevour() != null && monster.isAlive()) return monster;
        return null;
    }

    // The first Devour is fired by the native Enraged transition (119.9/120 Fury).
    // Subsequent casts use skill 301's cooldown, which client scene reloads reset.
    public synchronized boolean begin(EntityMonster whale) {
        float max = whale.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
        float hp = whale.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
        if (inside || max <= 0 || hp < max * 0.2f || whale.getScene().getSceneTime() < nextDevour)
            return false;
        returning.clear();
        inside = true;
        Grasscutter.getLogger().info("Narwhal {} Devour #{} hp={}/{}", whale.getId(), victories + 1, hp, max);
        return true;
    }

    public synchronized void cancel() {
        inside = false;
    }

    public synchronized boolean prepareShadow(Scene scene) {
        if (!inside || !(scene.getEntityByConfigId(1012, GROUP) instanceof EntityMonster shadow)
                || shadow.getEntityTypeId() != 29090201) return false;
        if (victories > 0) {
            float half = shadow.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP) * 0.5f;
            shadow.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, half);
            scene.broadcastPacket(new PacketEntityFightPropUpdateNotify(shadow, FightProperty.FIGHT_PROP_CUR_HP));
        }
        return true;
    }

    public synchronized boolean defeated(EntityMonster whale) {
        if (!inside) return false;
        inside = false;
        victories++;
        var scene = whale.getScene();
        nextDevour = scene.getSceneTime() + 40_000;
        for (var player : scene.getPlayers()) returning.add(player.getUid());
        // Devour parks the actor hundreds of metres offstage. Reusing those
        // coordinates in ENTER_GOTO puts the player outside the Faint check (100m).
        whale.move(whale.getBornPos(), new emu.grasscutter.game.world.Position());
        whale.setMotionState(emu.grasscutter.net.proto.MotionStateOuterClass.MotionState.MotionState_MOTION_NONE);
        clearTransition(whale);
        float loss = whale.getFightProperty(FightProperty.FIGHT_PROP_MAX_HP) * 0.2f;
        whale.loseHpByAbility(loss, false);
        Grasscutter.getLogger().info("Narwhal {} Shadow defeated #{} hp={} pending returns={}",
                whale.getId(), victories, whale.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP), returning.size());
        return true;
    }

    public synchronized boolean awaitingReturn() {
        return !returning.isEmpty();
    }

    private synchronized boolean consumeReturn(int uid) {
        return returning.remove(uid);
    }

    public static boolean visible(int group, int config, float x) {
        if (group != GROUP) return true;
        return switch (config) {
            case 1001 -> x < 2300;
            case 1011, 1012 -> x >= 2300;
            default -> true;
        };
    }

    private static void clearTransition(EntityMonster whale) {
        // The old client actor unloaded mid-Devour, so its removal may never arrive.
        whale.getInstancedModifiers().values().removeIf(ctrl -> {
            var data = ctrl.getAbilityData();
            if (data == null || data.modifiers == null || ctrl.getModifierData() == null) return false;
            var modifier = ctrl.getModifierData();
            return modifier == data.modifiers.get("InDevour")
                    || modifier == data.modifiers.get("Ptahur_Devourer_BlinkState")
                    || modifier == data.modifiers.get("Ptahur_Devourer_NoPushState");
        });
        whale.refreshModifierInvincible();
    }

    // The 7.2 client reports the CRC32 of "PoseID" with an integer in the ability
    // payload (field 4), and the same key with a float in the combat animator.
    private static final int POSE_ID = -1045283148;
    private static final int FAINT_TEST = 776724795; // CRC32("FaintTest")

    static AbilityInvokeEntry faintPose(int id) {
        var pair = AnimatorParameterValueInfoPair.newBuilder().setNameId(POSE_ID)
                .setAnimatorPara(AnimatorParameterValueInfo.newBuilder().setIntVal(301)).build();
        var data = UnknownFieldSet.newBuilder().addField(4, UnknownFieldSet.Field.newBuilder()
                .addLengthDelimited(pair.toByteString()).build()).build();
        return AbilityInvokeEntry.newBuilder().setEntityId(id)
                .setArgumentType(AbilityInvokeArgument.AbilityInvokeArgument_ABILITY_META_SET_POSE_PARAMETER)
                .setAbilityData(data.toByteString()).setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL).build();
    }

    private static CombatInvokeEntry animator(int id, int name, AnimatorParameterValueInfo.Builder value) {
        var info = EvtAnimatorParameterInfo.newBuilder().setEntityId(id).setNameId(name).setValue(value).build();
        return CombatInvokeEntry.newBuilder().setCombatData(info.toByteString())
                .setArgumentType(CombatTypeArgument.CombatTypeArgument_COMBAT_ANIMATOR_PARAMETER_CHANGED)
                .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL).build();
    }

    static java.util.List<CombatInvokeEntry> faintAnimation(int id) {
        return java.util.List.of(
                animator(id, POSE_ID, AnimatorParameterValueInfo.newBuilder().setParaType(1).setFloatVal(301)),
                animator(id, FAINT_TEST, AnimatorParameterValueInfo.newBuilder().setParaType(9).setBoolVal(true)));
    }

    public static void onLoaded(Player player) {
        var scene = player.getScene();
        if (!visible(GROUP, 1001, player.getPosition().getX())) return;
        var whale = boss(scene);
        if (whale == null || !whale.getNarwhalDevour().awaitingReturn()) return;
        // ENTER_GOTO can send two scene snapshots. Leave pose 301 in both, then
        // override the low-life pose (202) once the replacement actor is active.
        scene.getScheduler().scheduleDelayedTask(() -> {
            if (player.getScene() == scene && boss(scene) == whale
                    && visible(GROUP, 1001, player.getPosition().getX())) {
                finishReturn(player, whale);
            }
        }, 3);
    }

    private static void finishReturn(Player player, EntityMonster whale) {
        if (!whale.getNarwhalDevour().consumeReturn(player.getUid())) return;
        // The client listens for a change after initialization, not an initial SGV.
        player.sendPacket(new PacketServerGlobalValueChangeNotify(whale, "SGV_DevourBreak", 1f));
        player.sendPacket(new PacketAbilityInvocationsNotify(faintPose(whale.getId())));
        player.sendPacket(new PacketCombatInvocationsNotify(faintAnimation(whale.getId())));
        for (var avatar : player.getTeamManager().getActiveTeam()) {
            if (!avatar.isAlive()) continue;
            var energy = avatar.GetEnergyProp(avatar.getAvatar());
            if (energy == FightProperty.FIGHT_PROP_CUR_SPECIAL_ENERGY) {
                avatar.addSpecialEnergy(avatar.getFightProperty(FightProperty.FIGHT_PROP_MAX_SPECIAL_ENERGY));
            } else if (energy != null) {
                avatar.addAbilityEnergy(100f);
            }
        }
        Grasscutter.getLogger().info("Narwhal {} returned from Shadow, sent DevourBreak and Energy", whale.getId());
    }
}
