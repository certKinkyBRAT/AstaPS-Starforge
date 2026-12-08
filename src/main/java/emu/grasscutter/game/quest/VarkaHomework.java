package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_FINISH_PLOT;
import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_LUA_NOTIFY;
import static emu.grasscutter.game.quest.enums.QuestState.QUEST_STATE_UNFINISHED;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.dungeons.challenge.WorldChallenge;
import emu.grasscutter.game.dungeons.challenge.trigger.InTimeTrigger;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityNPC;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.server.packet.send.PacketChallengeDataNotify;
import emu.grasscutter.utils.FileUtils;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Restores Varka's training-ground sequence when its native scene group is missing. */
final class VarkaHomework {
    private static final int SCENE_ID = 3;
    private static final int GROUP_ID = 133004186;
    private static final int NORMAL_ROUND = 7007403;
    private static final int SPECIAL_ROUND = 7007410;
    private static final int TRAINING_TOTEM = 70300111;
    private static final int SPECIAL_TOTEM = 70300113;
    private static final int VARKA_NPC = 1310;
    private static final int TRAINING_SECONDS = 40;
    private static final int TIMED_OPPONENT_CHALLENGE = 100;
    private static final long PLOT_GRACE = TimeUnit.SECONDS.toNanos(3);
    private static final Position ARENA = new Position(2264.657f, 236.351f, -733.673f);
    private static final Position TRAINING_INTRO = new Position(2268.480f, 236.350f, -730.730f);
    private static final Position AFTER_TRAINING = new Position(2268.870f, 236.351f, -734.281f);
    private static final List<Position> NORMAL_POSITIONS = List.of(
            new Position(2265.649f, 236.351f, -734.995f),
            new Position(2263.417f, 236.351f, -735.827f),
            new Position(2260.873f, 236.351f, -736.824f),
            new Position(2260.489f, 236.351f, -733.389f),
            new Position(2263.148f, 236.351f, -732.593f));

    private final Player player;
    private final List<GameEntity> dummies = new ArrayList<>();
    private Scene scene;
    private GameQuest step;
    private int startedAt;
    private long plotReadyAt;
    private boolean eventQueued;
    private WorldChallenge timer;
    private EntityNPC varka;

    VarkaHomework(Player player) {
        this.player = player;
    }

    synchronized void tick(Scene current, long now) {
        var main = player.getQuestManager().getMainQuestById(70074);
        if (current.getId() != SCENE_ID || main == null || main.isFinished()
                || player.getPosition().computeDistance(ARENA) > 25
                || Files.isRegularFile(FileUtils.getResourcePath("Scripts/Scene/3/scene3_group133004186.lua"))) {
            reset();
            return;
        }
        var active = main.getActiveQuests().stream().findFirst().orElse(null);
        if (active == null) {
            reset();
            return;
        }
        if (scene != current || step != active || startedAt != active.getStartTime()) {
            reset();
            scene = current;
            step = active;
            startedAt = active.getStartTime();
            plotReadyAt = now + PLOT_GRACE;
        }

        switch (active.getSubQuestId()) {
            case 7007412, 7007411 -> {
                if (!eventQueued && player.getPosition().computeDistance(TRAINING_INTRO) <= 12
                        && now - plotReadyAt >= 0) {
                    queueEvent(() -> player.getQuestManager().triggerEvent(
                            QUEST_CONTENT_FINISH_PLOT, "", active.getSubQuestId(), 0));
                }
            }
            case NORMAL_ROUND, SPECIAL_ROUND -> tickRound(active.getSubQuestId());
            case 7007404 -> spawnVarka();
            default -> reset();
        }
    }

    private void tickRound(int id) {
        if (eventQueued) return;
        if (timerExpired()) {
            var round = step;
            queueEvent(round::fail);
            return;
        }
        if (!dummies.isEmpty() || player.getPosition().computeDistance(ARENA) > 18) return;

        boolean timed = id == NORMAL_ROUND;
        int gadgetId = timed ? TRAINING_TOTEM : SPECIAL_TOTEM;
        if (!GameData.getGadgetDataMap().containsKey(gadgetId)) return;
        var positions = timed ? NORMAL_POSITIONS : List.of(ARENA);
        for (var position : positions) {
            dummies.add(new TrainingDummy(scene, gadgetId, position, timed ? 80 : 1500));
        }
        dummies.forEach(scene::addEntity);
        if (timed) {
            timer = new WorldChallenge(scene, SceneGroup.of(GROUP_ID), TIMED_OPPONENT_CHALLENGE, id,
                    List.of(positions.size(), TRAINING_SECONDS), TRAINING_SECONDS, positions.size(),
                    List.of(new InTimeTrigger()));
            timer.start();
        }
        Grasscutter.getLogger().info("Spawned {} training dummies for Varka's homework step {} uid={}",
                positions.size(), id, player.getUid());
    }

    private boolean timerExpired() {
        return timer != null && scene.getSceneTimeSeconds() - timer.getStartedAt() >= TRAINING_SECONDS;
    }

    private synchronized void defeated(TrainingDummy dummy) {
        if (eventQueued || step == null || step.getState() != QUEST_STATE_UNFINISHED
                || player.getScene() != scene || !dummies.remove(dummy)) return;
        if (timerExpired()) {
            var round = step;
            queueEvent(round::fail);
            return;
        }
        if (timer != null) {
            scene.broadcastPacket(new PacketChallengeDataNotify(timer, 1, timer.increaseScore()));
        }
        if (!dummies.isEmpty()) return;
        if (timer != null) timer.finishSuccessQuiet();
        String signal = "Q" + step.getSubQuestId();
        queueEvent(() -> {
            if (player.getPlayerProgress().getCurrentProgress(signal) < 1) {
                player.getPlayerProgress().addToCurrentProgress(signal, 1);
                player.save();
            }
            player.getQuestManager().triggerEvent(QUEST_CONTENT_LUA_NOTIFY, signal, 0);
        });
    }

    private void queueEvent(Runnable event) {
        eventQueued = true;
        var expectedStep = step;
        var expectedScene = scene;
        int expectedStart = startedAt;
        QuestManager.eventExecutor.execute(() -> {
            if (player.getScene() == expectedScene && player.getSceneLoadState() == Player.SceneLoadState.LOADED
                    && expectedStep.getState() == QUEST_STATE_UNFINISHED
                    && expectedStep.getStartTime() == expectedStart) {
                event.run();
            }
        });
    }

    private void spawnVarka() {
        if (varka != null || !GameData.getNpcDataMap().containsKey(VARKA_NPC)
                || scene.getEntities().values().stream().anyMatch(entity -> entity instanceof EntityNPC
                        && entity.getEntityTypeId() == VARKA_NPC
                        && entity.getPosition().computeDistance(AFTER_TRAINING) <= 10)) return;
        varka = new EntityNPC(scene, VARKA_NPC, AFTER_TRAINING, new Position(0, 267.132f, 0));
        varka.setConfigId(7007404);
        scene.addEntity(varka);
    }

    synchronized void reset() {
        if (timer != null && timer.inProgress()) timer.abortQuiet();
        timer = null;
        if (scene != null) {
            scene.removeEntities(dummies, VisionType.VisionType_VISION_REMOVE);
            if (varka != null) scene.removeEntity(varka, VisionType.VisionType_VISION_REMOVE);
        }
        dummies.clear();
        varka = null;
        scene = null;
        step = null;
        eventQueued = false;
    }

    private final class TrainingDummy extends EntityGadget {
        TrainingDummy(Scene scene, int gadgetId, Position position, float hp) {
            super(scene, gadgetId, position, new Position(), 4001, 0);
            setFightProperty(FightProperty.FIGHT_PROP_BASE_HP, hp);
            setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, hp);
            setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, hp);
            setLockHP(false);
        }

        @Override
        public void onDeath(int killerId) {
            super.onDeath(killerId);
            defeated(this);
        }
    }
}
