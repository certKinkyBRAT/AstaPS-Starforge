package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_COMPLETE_TALK;
import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_FINISH_PLOT;
import static emu.grasscutter.game.quest.enums.QuestState.QUEST_STATE_UNFINISHED;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityNPC;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.utils.FileUtils;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;

/** Restores the travel cues and dialogue actors between Razor's missing combat groups. */
final class RazorHomework {
    static final int SCENE_ID = 20301;
    private static final int RAZOR = 1011;
    private static final float ARRIVAL_RADIUS = 12f;
    private static final long PLOT_GRACE_NANOS = TimeUnit.SECONDS.toNanos(3);
    private static final Position WOLF_PACK_ROUTE = new Position(2109.359f, 253.681f, -401.219f);
    private static final Position DARK_BROOD_ROUTE = new Position(2011.392f, 255.837f, -312.075f);
    private static final Position INTRO_TALK = new Position(1991.183f, 250.190f, -258.461f);
    private static final Position WOLF_PACK_TALK = new Position(2106.889f, 254.216f, -403.485f);
    private static final Position FINAL_TALK = new Position(1990.616f, 250.190f, -267.299f);

    private final Player player;
    private Scene scene;
    private EntityNPC actor;
    private int actorStep;
    private GameQuest arrival;
    private int arrivalStartTime;
    private long nextPlotAt;

    RazorHomework(Player player) {
        this.player = player;
    }

    static boolean hasNativeBlock() {
        return Files.isRegularFile(FileUtils.getResourcePath("Scripts/Scene/20301/scene20301_block20301.lua"));
    }

    void tick(Scene current, long nowNanos) {
        if (current.getId() != SCENE_ID || hasNativeBlock()) {
            reset();
            return;
        }
        var main = player.getQuestManager().getMainQuestById(10008);
        if (main == null || main.isFinished()) {
            reset();
            return;
        }
        var active = main.getActiveQuests().stream().findFirst().orElse(null);
        if (active == null) {
            reset();
            return;
        }
        if (scene != current) {
            reset();
            scene = current;
        }
        int id = active.getSubQuestId();
        switch (id) {
            case 1000807 -> resumePlot(active, WOLF_PACK_ROUTE, nowNanos);
            case 1000804 -> resumePlot(active, DARK_BROOD_ROUTE, nowNanos);
            case 1000809 -> spawnActor(active, 1000801, INTRO_TALK, 135.108f);
            case 1000803 -> spawnActor(active, 1000803, WOLF_PACK_TALK, 112.073f);
            case 1000806 -> spawnActor(active, 1000806, FINAL_TALK, 82.650f);
            default -> reset();
        }
    }

    private static boolean matches(GameQuest quest, QuestContent type, int id) {
        var conditions = quest.getQuestData().getFinishCond();
        if (conditions.size() != 1) return false;
        var condition = conditions.getFirst();
        return condition.getType() == type && condition.getParam() != null
                && condition.getParam().length > 0 && condition.getParam()[0] == id;
    }

    private void resumePlot(GameQuest quest, Position point, long nowNanos) {
        removeActor();
        int id = quest.getSubQuestId();
        if (!matches(quest, QUEST_CONTENT_FINISH_PLOT, id)
                || player.getPosition().computeDistance(point) > ARRIVAL_RADIUS) {
            arrival = null;
            return;
        }
        int start = quest.getStartTime();
        if (arrival != quest || arrivalStartTime != start) {
            arrival = quest;
            arrivalStartTime = start;
            nextPlotAt = nowNanos + PLOT_GRACE_NANOS;
            return;
        }
        if (nowNanos - nextPlotAt < 0) return;
        nextPlotAt = nowNanos + PLOT_GRACE_NANOS;
        var expectedScene = scene;
        QuestManager.eventExecutor.execute(() -> {
            if (player.getScene() == expectedScene
                    && player.getSceneLoadState() == Player.SceneLoadState.LOADED
                    && player.getPosition().computeDistance(point) <= ARRIVAL_RADIUS
                    && quest.getState() == QUEST_STATE_UNFINISHED && quest.getStartTime() == start) {
                player.getQuestManager().triggerEvent(QUEST_CONTENT_FINISH_PLOT, "", id, 0);
            }
        });
    }

    private void spawnActor(GameQuest quest, int talkId, Position point, float yaw) {
        arrival = null;
        if (actorStep == quest.getSubQuestId()) return;
        removeActor();
        if (!matches(quest, QUEST_CONTENT_COMPLETE_TALK, talkId)
                || !GameData.getNpcDataMap().containsKey(RAZOR)
                || scene.getEntities().values().stream().anyMatch(entity -> entity instanceof EntityNPC
                        && entity.getEntityTypeId() == RAZOR && entity.getPosition().computeDistance(point) <= 3)) return;
        actor = new EntityNPC(scene, RAZOR, point, new Position(0, yaw, 0));
        actorStep = quest.getSubQuestId();
        actor.setConfigId(actorStep);
        actor.setBlockId(SCENE_ID);
        scene.addEntity(actor);
    }

    void reset() {
        removeActor();
        arrival = null;
        scene = null;
    }

    private void removeActor() {
        if (actor != null) scene.removeEntity(actor, VisionType.VisionType_VISION_REMOVE);
        actor = null;
        actorStep = 0;
    }
}
