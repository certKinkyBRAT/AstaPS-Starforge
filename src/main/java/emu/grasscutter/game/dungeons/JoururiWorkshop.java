package emu.grasscutter.game.dungeons;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.server.packet.send.PacketSceneDataNotify;
import java.util.HashSet;
import java.util.Set;

/** The two platform tags describe the current arena instance, not saved player progress. */
public final class JoururiWorkshop {
    private static final int SCENE_ID = 20154;
    private static final int PHASE_ONE_TAG = 1179;
    private static final int PHASE_TWO_TAG = 1180;

    private JoururiWorkshop() {}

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
}
