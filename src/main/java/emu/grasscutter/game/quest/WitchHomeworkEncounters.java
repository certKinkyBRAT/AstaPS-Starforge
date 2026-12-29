package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_LUA_NOTIFY;
import static emu.grasscutter.game.quest.enums.QuestState.QUEST_STATE_FINISHED;
import static emu.grasscutter.game.quest.enums.QuestState.QUEST_STATE_UNFINISHED;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.entity.gadget.CreditsOwnInteraction;
import emu.grasscutter.game.entity.gadget.GadgetContent;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.quest.enums.LogicType;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.InterOpTypeOuterClass.InterOpType;
import emu.grasscutter.net.proto.InteractTypeOuterClass.InteractType;
import emu.grasscutter.net.proto.SceneGadgetInfoOuterClass.SceneGadgetInfo;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.scripts.constants.ScriptGadgetState;
import emu.grasscutter.scripts.data.SceneMonster;
import emu.grasscutter.server.packet.send.PacketGadgetInteractRsp;
import emu.grasscutter.server.packet.send.PacketWorktopOptionNotify;
import emu.grasscutter.utils.FileUtils;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/** Local replacements for missing quest scene callbacks. */
public final class WitchHomeworkEncounters {
    private static final int CHEST_GADGET_ID = 70211101;
    private static final int CLUE_GADGET_ID = 70360003;
    private static final int INVESTIGATE_OPTION = 1000;
    private static final Set<Integer> FISCHL_CLUES = Set.of(1000303, 1000304, 1000305, 1000307);
    private static final int FISCHL_NOD_KRAI_FIGHT = 1000310;
    private static final int MONA_ABYSSAL_FIGHT = 1000405;
    private static final int RUIN_GUARD = 24010101;
    private static final int HILICHURL = 21010201;
    private static final int ANEMO_SLIME = 20010301;
    private static final int ELECTRO_SLIME = 20010501;
    private static final int EYE_OF_THE_STORM = 20020101;
    private static final int SUCROSE_WINDRISE_FIGHT = 1000903;
    private static final int SUCROSE_DRAGONSPINE_FIGHT = 1000910;
    private static final int OVERGROWN_WHOPPERFLOWER = 26010105;
    private static final int ANEMO_MIMESIS = 22120401;
    private static final int TENEBROUS_MIMIFLORA = 22120201;
    private static final int ELECTRO_RIFTHOUND_WHELP = 22040201;
    private static final int GEO_RIFTHOUND_WHELP = 22040101;
    private static final int ELECTRO_RIFTHOUND = 22050201;
    private static final int LARGE_HYDRO_SLIME = 20011101;
    private static final int WILDERNESS_EXILE_FEMALE = 22130005;
    private static final int WILDERNESS_EXILE_MALE = 22130110;
    private static final int LARGE_CRYO_SLIME = 20010901;
    private static final int WHIRLING_CRYO_FUNGUS = 26090501;
    private static final int HYDRO_HILICHURL_ROGUE = 21040201;
    private static final int WATER_SPOUTING_PHANTASM = 20051101;
    private static final Position DURIN_ARENA = new Position(0.166f, 56.703f, -26);
    private static final float WHOPPERFLOWER_DEFEAT_HP_RATIO = 0.03f;
    private static final long WHOPPERFLOWER_DEATH_DELAY = TimeUnit.SECONDS.toNanos(5);

    record Objective(int questId, int sceneId, Position position, int radius,
            List<Integer> nativeGroups, List<Round> rounds) {}

    record Round(String signal, List<Integer> enemies) {
        boolean isChest() {
            return enemies.isEmpty();
        }
    }

    // The Springvale group is unavailable. Reaching its guide point completes the travel step.
    private static final Objective SPRINGVALE_ARRIVAL =
            new Objective(1000905, 3, new Position(1964.885f, 211.574f, -904.084f), 6,
                    List.of(133002178),
                    List.of(new Round("Q1000905", List.of())));

    private static final List<Objective> HOMEWORK = List.of(
            new Objective(1001004, 3, new Position(2384.473f, 204.613f, -1142.478f), 25,
                    List.of(133003186, 133003155),
                    List.of(new Round("Q100100401", List.of(ANEMO_SLIME, ANEMO_SLIME)),
                            new Round("Q100100402", List.of(ELECTRO_SLIME, ANEMO_SLIME)))),
            new Objective(1001007, 3, new Position(2562.470f, 212.922f, -1333.075f), 30,
                    List.of(133003134),
                    List.of(new Round("Q1001007", List.of(HILICHURL, HILICHURL, ANEMO_SLIME)))),
            new Objective(7615907, 20354, new Position(49.194f, 5.831f, -4.851f), 40,
                    List.of(220354001),
                    List.of(new Round("Q7615906", List.of()))),
            new Objective(SUCROSE_WINDRISE_FIGHT, 3, new Position(1957.817f, 195.023f, -1265.416f), 35,
                    List.of(133001186),
                    List.of(new Round("Q1000903", List.of(EYE_OF_THE_STORM)))),
            SPRINGVALE_ARRIVAL,
            new Objective(SUCROSE_DRAGONSPINE_FIGHT, 3, new Position(1084.830f, 285.861f, -439.052f), 30,
                    List.of(133002177),
                    List.of(new Round("Q1000910", List.of(OVERGROWN_WHOPPERFLOWER)))),
            new Objective(VentiHomework.AMBUSH, 3, new Position(2630.297f, 200.207f, -2356.108f), 45,
                    List.of(VentiHomework.AMBUSH_GROUP),
                    List.of(new Round("Q1000706", List.of(ANEMO_MIMESIS, ELECTRO_RIFTHOUND_WHELP,
                            ELECTRO_RIFTHOUND_WHELP, LARGE_HYDRO_SLIME, LARGE_HYDRO_SLIME)))),
            new Objective(1000303, 3, new Position(1734.930f, 276.538f, 473.086f), 18,
                    List.of(133102309, 133102310), List.of(new Round("Q1000303", List.of()))),
            new Objective(1000304, 3, new Position(1743.594f, 275.186f, 477.531f), 18,
                    List.of(133102309, 133102310), List.of(new Round("Q100304", List.of()))),
            new Objective(1000305, 3, new Position(1739.781f, 275.688f, 465.709f), 18,
                    List.of(133102309, 133102310), List.of(new Round("Q100305", List.of()))),
            new Objective(1000307, 3, new Position(1743.876f, 274.695f, 463.978f), 18,
                    List.of(133102304), List.of(new Round("Q100307", List.of()))),
            new Objective(FISCHL_NOD_KRAI_FIGHT, 20299, new Position(1604.090f, 204.580f, 9690.480f), 30,
                    List.of(), List.of(new Round("Q1000310", List.of(WILDERNESS_EXILE_FEMALE, WILDERNESS_EXILE_MALE)))),
            new Objective(MONA_ABYSSAL_FIGHT, 20300, new Position(451.250f, 53.007f, 6033.828f), 20,
                    List.of(), List.of(new Round("Q1000405",
                            List.of(ANEMO_MIMESIS, TENEBROUS_MIMIFLORA, TENEBROUS_MIMIFLORA)))),
            new Objective(1000603, DurinHomework.SCENE_ID, DURIN_ARENA, 38, List.of(),
                    List.of(new Round("Q1000603", List.of(LARGE_CRYO_SLIME, LARGE_CRYO_SLIME,
                            WHIRLING_CRYO_FUNGUS, WHIRLING_CRYO_FUNGUS, WHIRLING_CRYO_FUNGUS)))),
            new Objective(1000604, DurinHomework.SCENE_ID, DURIN_ARENA, 38, List.of(),
                    List.of(new Round("Q1000604", List.of(HYDRO_HILICHURL_ROGUE)))),
            new Objective(1000605, DurinHomework.SCENE_ID, DURIN_ARENA, 38, List.of(),
                    List.of(new Round("Q1000605", List.of(WATER_SPOUTING_PHANTASM, WATER_SPOUTING_PHANTASM)))),
            new Objective(1000802, RazorHomework.SCENE_ID, new Position(2164.588f, 237.021f, -421.249f), 35,
                    List.of(), List.of(new Round("Q1000802", List.of(ELECTRO_RIFTHOUND)))),
            new Objective(1000808, RazorHomework.SCENE_ID, new Position(2106.889f, 254.216f, -403.485f), 30,
                    List.of(), List.of(new Round("Q1000808", List.of(ELECTRO_RIFTHOUND)))),
            new Objective(1000805, RazorHomework.SCENE_ID, new Position(1992.764f, 250.190f, -267.328f), 50,
                    List.of(), List.of(new Round("Q1000805", List.of(ELECTRO_RIFTHOUND, ELECTRO_RIFTHOUND_WHELP,
                            ELECTRO_RIFTHOUND_WHELP, ELECTRO_RIFTHOUND_WHELP, GEO_RIFTHOUND_WHELP)))),
            new Objective(LohenHomework.RUIN_GUARD_STEP, 3, LohenHomework.CANYON, 45,
                    List.of(LohenHomework.RUIN_GUARD_GROUP), List.of(new Round("Q7009604", List.of(RUIN_GUARD)))));

    static final List<Objective> OBJECTIVES =
            java.util.stream.Stream.concat(HOMEWORK.stream(), NatlanEncounters.STEPS.stream()).toList();
    private static final List<Objective> ALL_OBJECTIVES = java.util.stream.Stream
            .concat(OBJECTIVES.stream(), SnezhnayaEncounters.OBJECTIVES.stream()).toList();

    private final Player player;
    private final VentiHomework venti;
    private final DurinHomework durin;
    private final RazorHomework razor;
    private final VarkaHomework varka;
    private final LohenHomework lohen;
    private final NicoleHomework nicole;
    private final LoomingShadows shadows = new LoomingShadows();
    private final Set<String> dispatchedSignals = new HashSet<>();
    private final List<GameEntity> spawned = new ArrayList<>();
    private final ArrayDeque<Round> remainingRounds = new ArrayDeque<>();
    private GameQuest quest;
    private Objective encounter;
    private boolean replayQueued;
    private int startedAt;
    private Scene scene;
    private Round round;
    private EntityMonster researchAnimal;

    WitchHomeworkEncounters(Player player) {
        this.player = player;
        this.venti = new VentiHomework(player);
        this.durin = new DurinHomework(player);
        this.razor = new RazorHomework(player);
        this.varka = new VarkaHomework(player);
        this.lohen = new LohenHomework(player);
        this.nicole = new NicoleHomework(player);
    }

    void tick() {
        tick(System.nanoTime());
    }

    synchronized void tick(long nowNanos) {
        var currentScene = player.getScene();
        if (!QuestManager.isQuestingActive()
                || currentScene == null
                || currentScene.getWorld().getHost() != player
                || currentScene.getWorld().isMultiplayer()
                || player.getSceneLoadState() != Player.SceneLoadState.LOADED) {
            shadows.reset();
            venti.reset();
            durin.reset();
            razor.reset();
            varka.reset();
            lohen.reset();
            nicole.reset();
            researchAnimal = NodKraiObjectives.researchTarget(player, null, researchAnimal);
            reset();
            return;
        }

        venti.tick(currentScene, nowNanos);
        if (player.getSceneLoadState() != Player.SceneLoadState.LOADED) {
            reset();
            return;
        }
        durin.tick(currentScene);
        razor.tick(currentScene, nowNanos);
        varka.tick(currentScene, nowNanos);
        lohen.tick(currentScene, nowNanos);
        nicole.tick(currentScene);
        shadows.tick(player, currentScene);

        researchAnimal = NodKraiObjectives.researchTarget(player, currentScene, researchAnimal);
        var regional = NodKraiObjectives.nearby(player, currentScene);
        var candidates = regional == null ? ALL_OBJECTIVES : List.of(regional);
        for (var objective : candidates) {
            if (currentScene.getId() != objective.sceneId()
                    || player.getPosition().computeDistance(objective.position()) > objective.radius()) {
                continue;
            }
            var active = player.getQuestManager().getQuestById(objective.questId());
            if (!isActive(active)) continue;
            if (objective == SPRINGVALE_ARRIVAL) {
                var fight = active.getMainQuest().getChildQuestById(SUCROSE_WINDRISE_FIGHT);
                if (fight == null || fight.getState() != QUEST_STATE_FINISHED) continue;
            }
            if (quest != active || scene != currentScene || startedAt != active.getStartTime()) {
                reset();
                if ((regional == null && !matchesObjectives(active.getQuestData(), objective))
                        || hasNativeEncounter(objective)) return;
                quest = active;
                encounter = objective;
                startedAt = active.getStartTime();
                scene = currentScene;
                remainingRounds.addAll(objective.rounds());
            }
            if (round == null) {
                advance(objective);
            } else if (objective.questId() == SUCROSE_DRAGONSPINE_FIGHT
                    && !spawned.isEmpty()
                    && spawned.getFirst() instanceof QuestMonster whopperflower) {
                whopperflower.finishScriptedDeath(nowNanos);
            }
            return;
        }
        reset();
    }

    private static boolean isActive(GameQuest quest) {
        return quest != null && quest.getState() == QUEST_STATE_UNFINISHED
                && !quest.getMainQuest().isFinished();
    }

    private static boolean hasNativeEncounter(Objective objective) {
        if (SnezhnayaEncounters.OBJECTIVES.contains(objective))
            return SnezhnayaEncounters.hasScript(objective);
        if (objective.sceneId() == DurinHomework.SCENE_ID) return DurinHomework.hasNativeBlock();
        if (objective.sceneId() == RazorHomework.SCENE_ID) return RazorHomework.hasNativeBlock();
        if (objective.questId() == FISCHL_NOD_KRAI_FIGHT || objective.questId() == MONA_ABYSSAL_FIGHT
                || (NatlanEncounters.STEPS.contains(objective) && objective.sceneId() != 3)) {
            int sceneId = objective.sceneId();
            if (Files.isRegularFile(FileUtils.getResourcePath(
                    "Scripts/Scene/%d/scene%d_block%d.lua".formatted(sceneId, sceneId, sceneId)))) return true;
        }
        // Both supplied groups contain only a scenery gadget with no triggers.
        if (objective.questId() == 500203 || objective.questId() == 7517905) {
            var file = FileUtils.getResourcePath("Scripts/Scene/3/scene3_group%d.lua"
                    .formatted(objective.nativeGroups().getFirst()));
            try {
                return Files.isRegularFile(file)
                        && Files.readString(file).contains(objective.rounds().getFirst().signal());
            } catch (java.io.IOException unreadable) {
                return true;
            }
        }
        return objective.nativeGroups().stream().anyMatch(group -> Files.isRegularFile(
                FileUtils.getResourcePath("Scripts/Scene/%d/scene%d_group%d.lua"
                        .formatted(objective.sceneId(), objective.sceneId(), group))));
    }

    static boolean matchesObjectives(QuestData data, Objective objective) {
        return data.getSubId() == objective.questId()
                && (data.getFinishCond().size() == objective.rounds().size()
                        || (objective.sceneId() == 51327 && data.getFinishCond().size() == 2
                                && (data.getFinishCond().get(1).getType() == QuestContent.QUEST_CONTENT_QUEST_GLOBAL_VAR_EQUAL
                                        || (data.getSubId() == 701255 && data.getFinishCond().get(1).getType()
                                                == QuestContent.QUEST_CONTENT_FINISH_PLOT))
                                && data.getFinishCondComb() == LogicType.LOGIC_NONE))
                && objective.rounds().stream().allMatch(round -> data.getFinishCond().stream()
                        .anyMatch(cond -> cond.getType() == QUEST_CONTENT_LUA_NOTIFY
                                && round.signal().equals(cond.getParamStr())
                                && (cond.getCount() == 1
                                        || (objective.questId() == 500203 && cond.getCount() == 0))));
    }

    private void advance(Objective objective) {
        while (!remainingRounds.isEmpty()) {
            var next = remainingRounds.peek();
            if (hasProgress(next)) {
                remainingRounds.remove();
                continue;
            }
            if (objective == SPRINGVALE_ARRIVAL
                    || NodKraiObjectives.is(objective.questId(), NodKraiObjectives.Kind.ARRIVAL)) {
                round = remainingRounds.remove();
                dispatch(round);
                return;
            }
            EntityGadget clue = null;
            if (FISCHL_CLUES.contains(objective.questId())
                    || NatlanEncounters.INTERACTIONS.contains(objective.questId())
                    || SnezhnayaEncounters.isInteraction(objective.questId())
                    || NodKraiObjectives.is(objective.questId(), NodKraiObjectives.Kind.INVESTIGATE)) {
                if (!GameData.getGadgetDataMap().containsKey(CLUE_GADGET_ID)) return;
                clue = createClue(objective);
                spawned.add(clue);
            } else if (next.isChest()) {
                if (!GameData.getGadgetDataMap().containsKey(CHEST_GADGET_ID)) return;
                var chest = new EntityGadget(scene, CHEST_GADGET_ID, objective.position());
                chest.replaceContent(new QuestChest(chest));
                spawned.add(chest);
            } else {
                if (!next.enemies().stream().allMatch(GameData.getMonsterDataMap()::containsKey)) return;
                for (int i = 0; i < next.enemies().size(); i++) {
                    var data = GameData.getMonsterDataMap().get(next.enemies().get(i));
                    var position = new Position(objective.position());
                    if (NatlanEncounters.STEPS.contains(objective)
                            || NodKraiObjectives.is(objective.questId(), NodKraiObjectives.Kind.BATTLE)) {
                        double angle = 2 * Math.PI * i / next.enemies().size();
                        float radius = next.enemies().size() == 1 ? 0 : 3.5f;
                        position.add(new Position(radius * (float) Math.cos(angle), 0,
                                radius * (float) Math.sin(angle)));
                    } else {
                        position.add(new Position((i - 1) * 2.5f, 0, 2f));
                    }
                    spawned.add(new QuestMonster(scene, data, position));
                }
            }
            round = remainingRounds.remove();
            spawned.forEach(scene::addEntity);
            if (clue != null) player.sendPacket(new PacketWorktopOptionNotify(clue));
            if (objective.questId() == MONA_ABYSSAL_FIGHT) {
                Grasscutter.getLogger().info("Spawned {} Abyssal monsters for Mona's homework uid={}",
                        spawned.size(), player.getUid());
            }
            if (objective.sceneId() == DurinHomework.SCENE_ID) {
                Grasscutter.getLogger().info("Spawned {} monsters for Durin's homework wave {} uid={}",
                        spawned.size(), objective.questId() - 1000602, player.getUid());
            }
            if (objective.sceneId() == RazorHomework.SCENE_ID) {
                Grasscutter.getLogger().info("Spawned {} monsters for Razor's homework step {} uid={}",
                        spawned.size(), objective.questId(), player.getUid());
            }
            if (objective.questId() == LohenHomework.RUIN_GUARD_STEP) {
                Grasscutter.getLogger().info("Spawned the Ruin Guard for Lohen's homework uid={}", player.getUid());
            }
            return;
        }
        if (!replayQueued) {
            replayQueued = true;
            dispatch(null);
        }
    }

    private boolean hasProgress(Round action) {
        return player.getPlayerProgress().getCurrentProgress(action.signal()) >= 1;
    }

    private EntityGadget createClue(Objective objective) {
        var clue = new EntityGadget(scene, CLUE_GADGET_ID, new Position(objective.position()));
        clue.setConfigId(objective.questId());
        clue.setInteractEnabled(true);
        var worktop = new GadgetWorktop(clue);
        worktop.addWorktopOptions(new int[] {INVESTIGATE_OPTION});
        worktop.setOnSelectWorktopOptionEvent((context, option) -> investigateClue(clue, context, option));
        clue.replaceContent(worktop);
        return clue;
    }

    private synchronized boolean investigateClue(EntityGadget clue, GadgetWorktop worktop, int option) {
        if (option != INVESTIGATE_OPTION || !worktop.getWorktopOptions().contains(option)
                || player.getScene() != scene || scene == null || scene.getWorld().isMultiplayer()
                || scene.getWorld().getHost() != player || !isActive(quest)
                || player.getPosition().computeDistance(clue.getPosition()) > 6
                || !spawned.contains(clue)) return false;
        if (quest.getSubQuestId() == 600625 && !NodKraiObjectives.rideModule(player, scene)) return false;
        worktop.removeWorktopOption(option);
        dispatch(round);
        return true;
    }

    private void dispatch(Round completed) {
        if (completed != null && !dispatchedSignals.add(completed.signal())) return;
        var active = quest;
        var objective = encounter;
        int startedAt = active.getStartTime();
        QuestManager.eventExecutor.execute(() -> {
            if (!isActive(active) || active.getStartTime() != startedAt) return;
            if (completed != null && !hasProgress(completed)) {
                player.getPlayerProgress().addToCurrentProgress(completed.signal(), 1);
                player.save();
            }
            // The exported first fight has no explicit AND combinator. Hold callbacks until
            // the player clears every fallback wave, then use the existing quest dispatcher.
            if (objective.rounds().stream().allMatch(this::hasProgress)) {
                for (var wave : objective.rounds()) {
                    if (!isActive(active)) break;
                    player.getQuestManager().triggerEvent(QUEST_CONTENT_LUA_NOTIFY, wave.signal(), 0);
                }
            }
        });
    }

    private synchronized void defeated(QuestMonster monster) {
        if (!spawned.remove(monster) || !spawned.isEmpty() || !isActive(quest)) return;
        if (LoomingShadows.battle(encounter.questId(), scene.getId())
                && remainingRounds.isEmpty() && GameData.getGadgetDataMap().containsKey(73169058)) {
            var core = new ShadowCore(scene, new Position(encounter.position()).addZ(4));
            spawned.add(core);
            scene.addEntity(core);
            player.dropMessage("Destroy the exposed Shadow Realm core.");
            return;
        }
        dispatch(round);
        round = null;
    }

    // Use the region's shootable target where the dungeon has no scripted core.
    public final class ShadowCore extends EntityGadget {
        private ShadowCore(Scene area, Position position) {
            super(area, 73169058, position);
            setInteractEnabled(true);
        }

        public void strike(GameEntity attacker) {
            if (attacker instanceof emu.grasscutter.game.entity.EntityAvatar a && a.getPlayer() == player
                    || attacker instanceof emu.grasscutter.game.entity.EntityClientGadget c && c.getOwner() == player)
                destroy(player, 50);
        }

        private boolean destroy(Player actor, int radius) {
            synchronized (WitchHomeworkEncounters.this) {
                if (actor != player || actor.getScene() != getScene()
                        || getScene().getEntityById(getId()) != this
                        || !(actor.getPosition().computeDistance(getPosition()) <= radius)
                        || !spawned.contains(this) || !isActive(quest)) return false;
                spawned.remove(this);
                getScene().removeEntity(this);
                dispatch(round);
                round = null;
                return true;
            }
        }

        @Override
        public void onInteract(Player actor, GadgetInteractReq req) {
            boolean ok = req.getOpType() == InterOpType.InterOpType_INTER_OP_START
                    || destroy(actor, 5);
            actor.sendPacket(new PacketGadgetInteractRsp(this, InteractType.InteractType_INTERACT_CONSUM,
                    req.getOpType(), ok ? 0 : -1));
        }
    }

    private synchronized boolean openChest(Player actor, EntityGadget chest, GadgetInteractReq req) {
        if (actor != player || actor.getScene() != scene
                || !spawned.contains(chest) || !isActive(quest)
                || actor.getPosition().computeDistance(chest.getPosition()) > 6) return false;

        actor.sendPacket(new PacketGadgetInteractRsp(
                chest, InteractType.InteractType_INTERACT_OPEN_CHEST, req.getOpType()));
        if (req.getOpType() == InterOpType.InterOpType_INTER_OP_FINISH && chest.getState() != ScriptGadgetState.ChestOpened) {
            chest.setState(ScriptGadgetState.ChestOpened);
            dispatch(round);
        }
        // The parent quest owns the reward. Retain the chest until the next quest-state check.
        return false;
    }

    private void reset() {
        if (scene != null) scene.removeEntities(spawned, VisionType.VisionType_VISION_REMOVE);
        spawned.clear();
        remainingRounds.clear();
        dispatchedSignals.clear();
        quest = null;
        encounter = null;
        replayQueued = false;
        scene = null;
        round = null;
    }

    private final class QuestMonster extends EntityMonster {
        private long defeatSince = Long.MIN_VALUE;

        QuestMonster(Scene scene, MonsterData data, Position position) {
            super(scene, data, position, new Position(), Math.clamp(player.getWorldLevel() * 8 + 12, 12, 90));
            if (data.getId() == OVERGROWN_WHOPPERFLOWER) {
                var names = new SceneMonster();
                names.title_id = 10544;
                names.special_name_id = 10455;
                setMetaMonster(names);
            }
        }

        @Override
        public boolean isQuestEncounter() {
            return true;
        }

        // The native animation hides the boss at 3% HP, then runs a filtered KillSelf after 5 s.
        // Settle that death on the server if the client action leaves the boss in the scene.
        void finishScriptedDeath(long nowNanos) {
            if (!isAlive() || getScene().getEntityById(getId()) != this) return;
            float hp = getFightProperty(FightProperty.FIGHT_PROP_CUR_HP);
            float maxHp = getFightProperty(FightProperty.FIGHT_PROP_MAX_HP);
            if (!(hp > 0 && Float.isFinite(maxHp) && hp <= maxHp * WHOPPERFLOWER_DEFEAT_HP_RATIO)) {
                defeatSince = Long.MIN_VALUE;
                return;
            }
            if (defeatSince == Long.MIN_VALUE) {
                defeatSince = nowNanos;
            } else if (nowNanos - defeatSince >= WHOPPERFLOWER_DEATH_DELAY) {
                getScene().killEntity(this);
            }
        }

        @Override
        public void onDeath(int killerId) {
            super.onDeath(killerId);
            defeated(this);
        }
    }

    private final class QuestChest extends GadgetContent implements CreditsOwnInteraction {
        QuestChest(EntityGadget gadget) {
            super(gadget);
        }

        @Override
        public boolean onInteract(Player actor, GadgetInteractReq req) {
            return openChest(actor, getGadget(), req);
        }

        @Override
        public void onBuildProto(SceneGadgetInfo.Builder info) {
            info.setIsEnableInteract(getGadget().getState() != ScriptGadgetState.ChestOpened);
        }
    }
}
