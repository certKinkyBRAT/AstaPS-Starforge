package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestState.QUEST_STATE_UNFINISHED;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityNPC;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.server.packet.send.PacketSceneDataNotify;
import emu.grasscutter.server.packet.send.PacketScenePointUnlockNotify;
import emu.grasscutter.utils.FileUtils;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Temporary access to the tea party island and the missing Nicole dialogue actors. */
public final class NicoleHomework {
    private static final int OVERWORLD = 3;
    private static final int LODGE = 20354;
    private static final int FIRST_TALK = 7615901;
    private static final int CLIFF_TALK = 7615902;
    private static final int CHESS_POINT = 1576;
    private static final int ISLAND_TAG = 190;
    private static final int NICOLE = 1322;
    private static final Position ISLAND = new Position(1731.516f, 309.110f, -1602.524f);
    private static final Position CLIFF = new Position(2197.366f, 272.767f, -1675.652f);
    private static final Position COURT = new Position(2094.361f, 225.104f, -528.500f);
    private static final Position LODGE_TALK = new Position(35.376f, 3.471f, -6.679f);

    private final Player player;
    private EntityNPC actor;
    private int actorStep;
    private boolean temporaryPoint;
    private boolean islandVisible;

    NicoleHomework(Player player) {
        this.player = player;
    }

    private static boolean active(Player player, int subQuestId) {
        var manager = player.getQuestManager();
        var step = manager == null ? null : manager.getQuestById(subQuestId);
        return step != null && step.getState() == QUEST_STATE_UNFINISHED
                && !step.getMainQuest().isFinished();
    }

    public static boolean hasTemporaryChessPoint(Player player, int sceneId, int pointId) {
        return sceneId == OVERWORLD && pointId == CHESS_POINT && active(player, FIRST_TALK);
    }

    public static Set<Integer> sceneTags(Player owner, int sceneId) {
        var saved = owner.getSceneTags().getOrDefault(sceneId, Set.of());
        if (!shouldShowIsland(owner, sceneId) || saved.contains(ISLAND_TAG)) return saved;
        var tags = new HashSet<>(saved);
        tags.add(ISLAND_TAG);
        return tags;
    }

    private static boolean shouldShowIsland(Player player, int sceneId) {
        return sceneId == OVERWORLD && (active(player, FIRST_TALK) || active(player, CLIFF_TALK));
    }

    void tick(Scene scene) {
        if (scene.getId() == OVERWORLD) updateIslandAccess();

        if (scene.getId() == OVERWORLD && active(player, FIRST_TALK)) {
            spawn(scene, FIRST_TALK, ISLAND, 212.110f, 300100573);
        } else if (scene.getId() == OVERWORLD && active(player, CLIFF_TALK)
                && missing("Scripts/Scene/3/scene3_group133001298.lua")) {
            spawn(scene, CLIFF_TALK, CLIFF, 180.234f, 300100576);
        } else if (scene.getId() == OVERWORLD && active(player, 7615903)
                && missing("Scripts/Scene/3/scene3_group133002191.lua")) {
            spawn(scene, 7615903, COURT, 143.937f, 300300782);
        } else if (scene.getId() == LODGE && active(player, 7615906)
                && missing("Scripts/Scene/20354/scene20354_group220354001.lua")) {
            spawn(scene, 7615906, LODGE_TALK, 76.182f, 5);
        } else {
            reset();
        }
    }

    private void updateIslandAccess() {
        boolean access = active(player, FIRST_TALK);
        if (access != temporaryPoint) {
            temporaryPoint = access;
            if (!player.getUnlockedScenePoints(OVERWORLD).contains(CHESS_POINT)
                    || player.isScenePointForceLocked(OVERWORLD, CHESS_POINT)
                    || player.isScenePointHidden(OVERWORLD, CHESS_POINT)) {
                player.sendPacket(access ? new PacketScenePointUnlockNotify(OVERWORLD, CHESS_POINT)
                        : PacketScenePointUnlockNotify.lock(OVERWORLD, CHESS_POINT));
                player.sendPacket(PacketScenePointUnlockNotify.visibility(OVERWORLD, List.of(CHESS_POINT), access));
            }
        }
        boolean visible = shouldShowIsland(player, OVERWORLD);
        if (visible != islandVisible) {
            islandVisible = visible;
            player.sendPacket(new PacketSceneDataNotify(player));
        }
    }

    private void spawn(Scene scene, int step, Position position, float yaw, int configId) {
        if (actorStep != step || actor != null && actor.getScene() != scene) reset();
        if (actor != null || player.getPosition().computeDistance(position) > 35
                || !GameData.getNpcDataMap().containsKey(NICOLE)) return;
        if (scene.getEntities().values().stream().anyMatch(entity -> entity instanceof EntityNPC
                && entity.getEntityTypeId() == NICOLE
                && entity.getPosition().computeDistance(position) <= 10)) return;
        actor = new EntityNPC(scene, NICOLE, position, new Position(0, yaw, 0));
        actor.setConfigId(configId);
        actorStep = step;
        scene.addEntity(actor);
    }

    private static boolean missing(String script) {
        return !Files.isRegularFile(FileUtils.getResourcePath(script));
    }

    void reset() {
        if (actor != null) actor.getScene().removeEntity(actor, VisionType.VisionType_VISION_REMOVE);
        actor = null;
        actorStep = 0;
    }
}
