package emu.grasscutter.game.dungeons;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AbilityMetaModifierChangeOuterClass.AbilityMetaModifierChange;
import emu.grasscutter.net.proto.ForwardTypeOuterClass.ForwardType;
import emu.grasscutter.net.proto.ModifierActionOuterClass.ModifierAction;
import emu.grasscutter.server.packet.send.PacketAbilityInvocationsNotify;
import emu.grasscutter.server.packet.send.PacketSceneDataNotify;
import java.util.HashSet;
import java.util.Set;

/** The two platform tags describe the current arena instance, not saved player progress. */
public final class JoururiWorkshop {
    private static final int SCENE_ID = 20154;
    private static final int PHASE_ONE_TAG = 1179;
    private static final int PHASE_TWO_TAG = 1180;
    private static final int PHASE_TWO_BOSS = 29070104;
    private static final String PHASE_TWO_SHIELD = "UNIQUE_Monster_Nada_Stage02_Shield";

    private JoururiWorkshop() {}

    public static boolean isArena(Scene scene) {
        return scene != null && scene.getId() == SCENE_ID;
    }

    public static Set<Integer> withPhaseTag(Player owner, int sceneId, Set<Integer> tags) {
        if (sceneId != SCENE_ID) return tags;

        var scene = owner.getScene();
        boolean phaseTwo = scene != null && scene.getId() == SCENE_ID && scene.isJoururiPhaseTwo();
        var active = new HashSet<>(tags);
        // Ignore phase tags saved by earlier versions of the server.
        active.remove(PHASE_ONE_TAG);
        active.remove(PHASE_TWO_TAG);
        active.add(phaseTwo ? PHASE_TWO_TAG : PHASE_ONE_TAG);
        return active;
    }

    public static boolean isPhaseTag(Scene scene, int sceneId, int tag) {
        return sceneId == SCENE_ID
                && scene.getId() == SCENE_ID
                && (tag == PHASE_ONE_TAG || tag == PHASE_TWO_TAG);
    }

    public static boolean isPhaseTagActive(Scene scene, int tag) {
        return tag == (scene.isJoururiPhaseTwo() ? PHASE_TWO_TAG : PHASE_ONE_TAG);
    }

    public static void updatePhaseTag(Scene scene, int tag, boolean enabled) {
        boolean phaseTwo = enabled == (tag == PHASE_TWO_TAG);
        if (scene.isJoururiPhaseTwo() == phaseTwo) return;
        scene.setJoururiPhaseTwo(phaseTwo);
        for (var player : scene.getPlayers()) {
            player.sendPacket(new PacketSceneDataNotify(player));
        }
    }

    public static boolean isPhaseTwoShield(GameEntity target, String modifierName) {
        return PHASE_TWO_SHIELD.equals(modifierName)
                && target instanceof EntityMonster monster
                && monster.getEntityTypeId() == PHASE_TWO_BOSS
                && target.getScene() != null
                && target.getScene().getId() == SCENE_ID;
    }

    public static void removeClientShield(
            GameEntity boss, AbilityInvokeEntry added, AbilityMetaModifierChange change) {
        var scene = boss.getScene();
        var removal = change.toBuilder().setAction(ModifierAction.ModifierAction_REMOVED).build();
        var invoke =
                added.toBuilder()
                        .setForwardType(ForwardType.ForwardType_FORWARD_TO_ALL)
                        .setAbilityData(removal.toByteString())
                        .build();
        // The client has already attached this modifier. Let it finish the add before removing it.
        scene.getScheduler().scheduleDelayedTask(() -> {
            if (scene.getEntityById(boss.getId()) == boss && boss.isAlive()) {
                scene.broadcastPacket(new PacketAbilityInvocationsNotify(invoke));
            }
        }, 1);
    }
}
