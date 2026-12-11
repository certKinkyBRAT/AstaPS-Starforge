package emu.grasscutter.game.dungeons;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.server.packet.send.PacketSceneDataNotify;
import java.util.HashSet;
import java.util.Set;

/** Each challenge starts in its first arena even when the account cleared it previously. */
public record TrouncePhaseTags(int first, int second) {
    private static final TrouncePhaseTags JOURURI = new TrouncePhaseTags(1179, 1180);
    private static final TrouncePhaseTags KNAVE = new TrouncePhaseTags(1434, 1435);
    private static final TrouncePhaseTags DR_DATA = new TrouncePhaseTags(1958, 1959);

    private static TrouncePhaseTags forScene(int sceneId) {
        return switch (sceneId) {
            case 20154 -> JOURURI;
            case 20214 -> KNAVE;
            case 20342 -> DR_DATA;
            default -> null;
        };
    }

    public static Set<Integer> withPhaseTag(Player owner, int sceneId, Set<Integer> tags) {
        var pair = forScene(sceneId);
        if (pair == null) return tags;

        var scene = owner.getScene();
        boolean phaseTwo = scene != null && scene.getId() == sceneId && scene.isTrouncePhaseTwo();
        var active = new HashSet<>(tags);
        // Ignore phase tags saved by earlier versions of the server.
        active.remove(pair.first);
        active.remove(pair.second);
        active.add(phaseTwo ? pair.second : pair.first);
        return active;
    }

    public static boolean isPhaseTag(Scene scene, int sceneId, int tag) {
        var pair = forScene(sceneId);
        return pair != null
                && scene.getId() == sceneId
                && (tag == pair.first || tag == pair.second);
    }

    public static boolean isPhaseTagActive(Scene scene, int tag) {
        var pair = forScene(scene.getId());
        return pair != null && tag == (scene.isTrouncePhaseTwo() ? pair.second : pair.first);
    }

    public static void updatePhaseTag(Scene scene, int tag, boolean enabled) {
        var pair = forScene(scene.getId());
        if (pair == null) return;
        boolean phaseTwo = enabled == (tag == pair.second);
        if (scene.isTrouncePhaseTwo() == phaseTwo) return;
        scene.setTrouncePhaseTwo(phaseTwo);
        for (var player : scene.getPlayers()) {
            player.sendPacket(new PacketSceneDataNotify(player));
        }
    }
}
