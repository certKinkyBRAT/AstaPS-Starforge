package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_FINISH_PLOT;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.EnterReason;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.game.world.data.TeleportProperties;
import emu.grasscutter.net.proto.EnterTypeOuterClass.EnterType;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.server.event.player.PlayerTeleportEvent.TeleportType;
import emu.grasscutter.utils.FileUtils;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** Replaces missing travel and scene triggers in Venti's homework. */
final class VentiHomework {
    static final int AMBUSH = 1000706;
    private static final int SCENE = 3;
    private static final int PARENT = 10007;
    private static final int FOLLOW_WIND = 1000702;
    private static final int WIND_GROUP = 133003172;
    static final int AMBUSH_GROUP = 133006011;
    private static final int UPDRAFT = 40200001;
    private static final int WIND_RING = 70690001;
    private static final float WIND_SHORTCUT_RADIUS = 1.7f;
    private static final float SUNDIAL_RETURN_RADIUS = 8f;
    private static final long PLOT_GRACE_NANOS = TimeUnit.SECONDS.toNanos(3);
    private static final Set<Integer> ISLAND_STEPS =
            Set.of(1000703, 1000710, 1000708, 1000705, 1000709, 1000712, AMBUSH, 1000711, 1000707);
    private static final Set<Integer> ISLAND_PLOTS = Set.of(1000709, 1000712, 1000711);
    private static final Position LAUNCH = new Position(2181.662f, 259.460f, -1735.252f);
    private static final Position SUNDIAL = new Position(2180.980f, 258.766f, -1738.471f);
    private static final Position ISLAND = new Position(2630.297f, 200.207f, -2356.108f);

    private final Player player;
    private final List<GameEntity> wind = new ArrayList<>();
    private Scene windScene;
    private GameQuest arrival;
    private int arrivalStartTime;
    private long nextPlotAt;

    VentiHomework(Player player) {
        this.player = player;
    }

    void tick(Scene scene, long nowNanos) {
        var main = player.getQuestManager().getMainQuestById(PARENT);
        if (scene.getId() != SCENE || main == null || main.isFinished()) {
            reset();
            return;
        }
        var active = main.getActiveQuests().stream()
                .filter(quest -> quest.getSubQuestId() == FOLLOW_WIND || ISLAND_STEPS.contains(quest.getSubQuestId()))
                .findFirst().orElse(null);
        if (active == null) {
            reset();
            return;
        }
        int step = active.getSubQuestId();
        boolean followWind = step == FOLLOW_WIND;
        boolean missingWind = !hasNativeGroup(WIND_GROUP);
        boolean missingAmbush = !hasNativeGroup(AMBUSH_GROUP);
        if (followWind && missingWind) {
            if (windScene != scene) {
                clearWind();
                spawnWind(scene);
            }
        } else {
            clearWind();
        }

        float sundialRadius = followWind ? WIND_SHORTCUT_RADIUS : SUNDIAL_RETURN_RADIUS;
        if ((followWind ? missingWind : missingAmbush)
                && player.getPosition().computeDistance(SUNDIAL) <= sundialRadius) {
            scene.getWorld().transferPlayerToScene(player, TeleportProperties.builder()
                    .sceneId(SCENE)
                    .enterReason(EnterReason.Lua)
                    .enterType(EnterType.EnterType_ENTER_GOTO)
                    .teleportType(TeleportType.SCRIPT)
                    .teleportTo(new Position(ISLAND))
                    .build());
            arrival = null;
            return;
        }
        if ((followWind && missingWind || ISLAND_PLOTS.contains(step) && missingAmbush)
                && player.getPosition().computeDistance(ISLAND) <= 22
                && expectsOwnPlotReport(active.getQuestData(), step)) {
            resumePlot(active, nowNanos);
        } else {
            arrival = null;
        }
    }

    private static boolean hasNativeGroup(int group) {
        return Files.isRegularFile(FileUtils.getResourcePath("Scripts/Scene/3/scene3_group" + group + ".lua"));
    }

    private static boolean expectsOwnPlotReport(QuestData data, int step) {
        if (data == null || data.getMainId() != PARENT || data.getFinishCond().size() != 1) return false;
        var condition = data.getFinishCond().getFirst();
        return condition.getType() == QUEST_CONTENT_FINISH_PLOT
                && condition.getParam() != null && condition.getParam().length > 0
                && condition.getParam()[0] == step;
    }

    private void resumePlot(GameQuest quest, long nowNanos) {
        int startTime = quest.getStartTime();
        if (arrival != quest || arrivalStartTime != startTime) {
            arrival = quest;
            arrivalStartTime = startTime;
            nextPlotAt = nowNanos + PLOT_GRACE_NANOS;
        } else if (nowNanos - nextPlotAt >= 0) {
            nextPlotAt = nowNanos + PLOT_GRACE_NANOS;
            QuestManager.eventExecutor.execute(() -> {
                var scene = player.getScene();
                if (scene != null && scene.getId() == SCENE
                        && player.getSceneLoadState() == Player.SceneLoadState.LOADED
                        && player.getPosition().computeDistance(ISLAND) <= 22
                        && quest.getState() == QuestState.QUEST_STATE_UNFINISHED
                        && quest.getStartTime() == startTime) {
                    player.getQuestManager().triggerEvent(QUEST_CONTENT_FINISH_PLOT, "", quest.getSubQuestId(), 0);
                }
            });
        }
    }

    private void spawnWind(Scene scene) {
        if (!GameData.getGadgetDataMap().containsKey(UPDRAFT)
                || !GameData.getGadgetDataMap().containsKey(WIND_RING)) return;

        windScene = scene;
        wind.add(new EntityGadget(scene, UPDRAFT, new Position(LAUNCH)));
        float dx = ISLAND.getX() - LAUNCH.getX();
        float dz = ISLAND.getZ() - LAUNCH.getZ();
        float heading = (float) Math.toDegrees(Math.atan2(dx, dz));
        for (float height = LAUNCH.getY() + 22; height < 373; height += 16) {
            wind.add(new EntityGadget(scene, WIND_RING,
                    new Position(LAUNCH.getX(), height, LAUNCH.getZ()), new Position(270, heading, 0)));
        }
        int rings = (int) Math.ceil(Math.hypot(dx, dz) / 19);
        for (int i = 1; i < rings; i++) {
            float fraction = (float) i / rings;
            wind.add(new EntityGadget(scene, WIND_RING,
                    new Position(LAUNCH.getX() + dx * fraction, 373 - 35 * fraction, LAUNCH.getZ() + dz * fraction),
                    new Position(0, heading, 0)));
        }
        wind.forEach(scene::addEntity);
    }

    void reset() {
        arrival = null;
        clearWind();
    }

    private void clearWind() {
        if (windScene != null) windScene.removeEntities(wind, VisionType.VisionType_VISION_REMOVE);
        wind.clear();
        windScene = null;
    }
}
