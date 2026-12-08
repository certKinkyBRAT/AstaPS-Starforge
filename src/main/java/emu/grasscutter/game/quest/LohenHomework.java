package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_FINISH_PLOT;
import static emu.grasscutter.game.quest.enums.QuestState.QUEST_STATE_UNFINISHED;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.entity.EntityNPC;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.utils.FileUtils;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Places the dialogue actors needed to finish Proof of Strength on incomplete resource packs. */
final class LohenHomework {
    private static final int CANYON_INTRO = 7009609;
    private static final long PLOT_GRACE = TimeUnit.SECONDS.toNanos(3);
    static final Position CANYON = new Position(2706.623f, 249.598f, -332.511f);
    static final int RUIN_GUARD_STEP = 7009604;
    static final int RUIN_GUARD_GROUP = 133004252;
    private static final int DRAGONSPINE_SCENE = 20369;
    private static final int LOHEN = 1326;

    private record Actor(int npcId, int configId, Position position, float yaw) {}

    private static final List<Actor> CANYON_ACTORS = List.of(
            new Actor(1312, 16832, new Position(2714.337f, 250.883f, -325.170f), 111.332f),
            new Actor(1313, 16833, new Position(2712.102f, 250.587f, -323.899f), 144.704f),
            new Actor(LOHEN, 16835, new Position(2713.300f, 250.810f, -323.240f), 170.929f));
    private static final List<Actor> DRAGONSPINE_ACTORS = List.of(
            new Actor(1320, 16841, new Position(1145.312f, 506.323f, -831.240f), 82.018f),
            new Actor(LOHEN, 16840, new Position(1136.089f, 506.351f, -832.063f), 84.234f));
    private static final List<Actor> LAIR_ACTORS = List.of(
            new Actor(1322, 16844, new Position(2562.691f, 225.947f, 100.861f), 250.237f),
            new Actor(LOHEN, 16845, new Position(2561.390f, 225.939f, 100.520f), 81.132f));

    private final Player player;
    private final List<GameEntity> spawned = new ArrayList<>();
    private Scene scene;
    private GameQuest step;
    private long plotReadyAt;
    private boolean plotQueued;

    LohenHomework(Player player) {
        this.player = player;
    }

    void tick(Scene current, long now) {
        var parent = player.getQuestManager().getMainQuestById(70096);
        var active = parent == null || parent.isFinished()
                ? null : parent.getActiveQuests().stream().findFirst().orElse(null);
        if (active == null) {
            reset();
            return;
        }

        if (active.getSubQuestId() == CANYON_INTRO && current.getId() == 3
                && player.getPosition().computeDistance(CANYON) <= 12 && missingCanyonGroup()) {
            resumeCanyonIntro(current, active, now);
            return;
        }

        var placements = switch (active.getSubQuestId()) {
            case 7009607 -> current.getId() == 3 && missingCanyonGroup()
                    ? CANYON_ACTORS : List.<Actor>of();
            case 7009605 -> current.getId() == DRAGONSPINE_SCENE
                    && missing("Scripts/Scene/20369/scene20369_block20369.lua")
                    ? DRAGONSPINE_ACTORS : List.<Actor>of();
            case 7009606 -> current.getId() == 3 ? LAIR_ACTORS : List.<Actor>of();
            default -> List.<Actor>of();
        };

        if (placements.isEmpty() || player.getPosition().computeDistance(placements.getFirst().position()) > 65) {
            reset();
            return;
        }
        if (step == active && scene == current) return;
        reset();
        step = active;
        scene = current;
        for (var placement : placements) {
            if (!GameData.getNpcDataMap().containsKey(placement.npcId())
                    || scene.getEntities().values().stream().anyMatch(entity -> entity instanceof EntityNPC
                            && entity.getEntityTypeId() == placement.npcId()
                            && entity.getPosition().computeDistance(placement.position()) <= 12)) continue;
            var actor = new EntityNPC(scene, placement.npcId(), placement.position(),
                    new Position(0, placement.yaw(), 0));
            actor.setConfigId(placement.configId());
            spawned.add(actor);
            scene.addEntity(actor);
        }
    }

    private void resumeCanyonIntro(Scene current, GameQuest active, long now) {
        if (step != active || scene != current) {
            reset();
            step = active;
            scene = current;
            plotReadyAt = now + PLOT_GRACE;
        }
        if (plotQueued || now - plotReadyAt < 0) return;
        plotQueued = true;
        int startedAt = active.getStartTime();
        QuestManager.eventExecutor.execute(() -> {
            if (player.getScene() == current && player.getSceneLoadState() == Player.SceneLoadState.LOADED
                    && player.getPosition().computeDistance(CANYON) <= 12
                    && active.getState() == QUEST_STATE_UNFINISHED && active.getStartTime() == startedAt) {
                player.getQuestManager().triggerEvent(QUEST_CONTENT_FINISH_PLOT, "", CANYON_INTRO, 0);
            }
        });
    }

    private static boolean missingCanyonGroup() {
        return missing("Scripts/Scene/3/scene3_group133004252.lua");
    }

    private static boolean missing(String script) {
        return !Files.isRegularFile(FileUtils.getResourcePath(script));
    }

    void reset() {
        if (scene != null) scene.removeEntities(spawned, VisionType.VisionType_VISION_REMOVE);
        spawned.clear();
        scene = null;
        step = null;
        plotQueued = false;
    }
}
