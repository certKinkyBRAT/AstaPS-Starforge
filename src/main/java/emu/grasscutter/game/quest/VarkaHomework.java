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
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.MotionStateOuterClass.MotionState;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.scripts.data.SceneMonster;
import emu.grasscutter.server.packet.send.PacketChallengeDataNotify;
import emu.grasscutter.utils.FileUtils;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Restores Varka's homework objectives where their native scene groups are missing. */
final class VarkaHomework {
    private static final int SCENE_ID = 3;
    private static final int TRAINING_GROUP = 133004186;
    private static final int PIGEON_GROUP = 133001301;
    private static final int GORGE_GROUP = 133001312;
    private static final int PIGEON_INTRO_TALK = 7007413;
    private static final int PIGEON_APPROACH = 7007407;
    private static final int PIGEON_TALK = 7007408;
    private static final int GORGE_TALK = 7007409;
    private static final int ELLA_MUSK_NPC = 1565;
    private static final int WHITE_PIGEON = 28030307;
    private static final long QUIET_APPROACH_TIME = TimeUnit.SECONDS.toNanos(2);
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
    private static final Position PIGEON_WAIT = new Position(1917.603f, 220.350f, -1094.512f);
    private static final Position PIGEON_CLEARING = new Position(1910.726f, 220.867f, -1100.694f);
    private static final Position AFTER_PIGEONS = new Position(1933.467f, 220.590f, -1097.357f);
    private static final Position GORGE = new Position(1597.282f, 245.475f, -1592.992f);
    private static final List<Position> PIGEON_POSITIONS = List.of(
            new Position(1908.726f, 220.867f, -1101.194f),
            new Position(1909.726f, 220.867f, -1102.694f),
            new Position(1911.226f, 220.867f, -1102.694f));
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
    private final List<GameEntity> actors = new ArrayList<>();
    private long quietSince = Long.MIN_VALUE;

    VarkaHomework(Player player) {
        this.player = player;
    }

    synchronized void tick(Scene current, long now) {
        var main = player.getQuestManager().getMainQuestById(70074);
        var active = main == null || main.isFinished() ? null : main.getActiveQuests().stream().findFirst().orElse(null);
        if (current.getId() != SCENE_ID || active == null || !supports(active.getSubQuestId())) {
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
            case 7007404 -> spawnActor(VARKA_NPC, AFTER_TRAINING, 267.132f, 7007404);
            case PIGEON_INTRO_TALK -> spawnActor(VARKA_NPC, PIGEON_WAIT, 236, PIGEON_INTRO_TALK);
            case PIGEON_APPROACH -> tickPigeons(now);
            case PIGEON_TALK -> spawnActor(VARKA_NPC, AFTER_PIGEONS, 278.563f, PIGEON_TALK);
            case GORGE_TALK -> {
                spawnActor(ELLA_MUSK_NPC, GORGE, 156.574f, GORGE_TALK);
                spawnActor(VARKA_NPC, new Position(1597.581f, 245.619f, -1594.622f), 134.872f, GORGE_TALK + 1);
            }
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
            timer = new WorldChallenge(scene, SceneGroup.of(TRAINING_GROUP), TIMED_OPPONENT_CHALLENGE, id,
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
        creditObjective("Q" + step.getSubQuestId());
    }

    private boolean supports(int id) {
        return switch (id) {
            case 7007412, 7007411, NORMAL_ROUND, SPECIAL_ROUND, 7007404 -> nearMissingGroup(ARENA, TRAINING_GROUP);
            case PIGEON_INTRO_TALK -> nearMissingGroup(PIGEON_WAIT, PIGEON_GROUP);
            case PIGEON_APPROACH -> nearMissingGroup(PIGEON_CLEARING, PIGEON_GROUP);
            case PIGEON_TALK -> nearMissingGroup(AFTER_PIGEONS, PIGEON_GROUP);
            case GORGE_TALK -> nearMissingGroup(GORGE, GORGE_GROUP);
            default -> false;
        };
    }

    private boolean nearMissingGroup(Position center, int group) {
        return player.getPosition().computeDistance(center) <= 25
                && !Files.isRegularFile(FileUtils.getResourcePath("Scripts/Scene/3/scene3_group%d.lua".formatted(group)));
    }

    private void tickPigeons(long now) {
        if (eventQueued) return;
        var data = GameData.getMonsterDataMap().get(WHITE_PIGEON);
        if (data != null && actors.isEmpty()) {
            var placement = new SceneMonster();
            placement.disableWander = true;
            for (var position : PIGEON_POSITIONS) {
                var pigeon = new EntityMonster(scene, data, position, new Position(), 1) {
                    @Override
                    public boolean isQuestEncounter() {
                        return true;
                    }
                };
                pigeon.setMetaMonster(placement);
                actors.add(pigeon);
                scene.addEntity(pigeon);
            }
        }

        var team = player.getTeamManager();
        var avatar = team == null ? null : team.getCurrentAvatarEntity();
        var motion = avatar == null ? MotionState.MotionState_MOTION_NONE : avatar.getMotionState();
        if (player.getPosition().computeDistance(PIGEON_CLEARING) > 7 || !isQuietMotion(motion)) {
            quietSince = Long.MIN_VALUE;
            return;
        }
        if (quietSince == Long.MIN_VALUE) quietSince = now;
        if (now - quietSince >= QUIET_APPROACH_TIME) creditObjective("Q7007407");
    }

    static boolean isQuietMotion(MotionState motion) {
        return switch (motion) {
            case MotionState_MOTION_NONE, MotionState_MOTION_STANDBY, MotionState_MOTION_WALK,
                    MotionState_MOTION_DANGER_STANDBY, MotionState_MOTION_DANGER_WALK,
                    MotionState_MOTION_CROUCH_IDLE, MotionState_MOTION_CROUCH_MOVE -> true;
            default -> false;
        };
    }

    private void creditObjective(String signal) {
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

    private void spawnActor(int npcId, Position point, float yaw, int configId) {
        if (!GameData.getNpcDataMap().containsKey(npcId)
                || scene.getEntities().values().stream().anyMatch(entity -> entity instanceof EntityNPC
                        && entity.getEntityTypeId() == npcId
                        && entity.getPosition().computeDistance(point) <= 10)) return;
        var actor = new EntityNPC(scene, npcId, point, new Position(0, yaw, 0));
        actor.setConfigId(configId);
        actors.add(actor);
        scene.addEntity(actor);
    }
    synchronized void reset() {
        if (timer != null && timer.inProgress()) timer.abortQuiet();
        timer = null;
        if (scene != null) {
            scene.removeEntities(dummies, VisionType.VisionType_VISION_REMOVE);
            scene.removeEntities(actors, VisionType.VisionType_VISION_REMOVE);
        }
        dummies.clear();
        actors.clear();
        quietSince = Long.MIN_VALUE;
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
