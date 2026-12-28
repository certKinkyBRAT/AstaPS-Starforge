package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestContent.QUEST_CONTENT_LUA_NOTIFY;
import static emu.grasscutter.game.quest.enums.QuestState.QUEST_STATE_UNFINISHED;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.WitchHomeworkEncounters.Objective;
import emu.grasscutter.game.quest.WitchHomeworkEncounters.Round;
import emu.grasscutter.game.quest.content.ContentLeaveSceneRange;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.utils.FileUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Guide-bound substitutes for absent 7.3 Lua callbacks. No parent completion or item grants. */
public final class NodKraiObjectives {
    private NodKraiObjectives() {}

    enum Kind { BATTLE, ARRIVAL, INVESTIGATE }
    record Step(int id, String signal, Kind kind, int group, List<Integer> enemies) {}

    private static Step battle(int id, String signal, int group, Integer... enemies) {
        return new Step(id, signal, Kind.BATTLE, group, List.of(enemies));
    }

    private static Step arrive(int id, String signal, int group) {
        return new Step(id, signal, Kind.ARRIVAL, group, List.of());
    }

    private static Step interact(int id, String signal, int group) {
        return new Step(id, signal, Kind.INVESTIGATE, group, List.of());
    }

    // Group numbers come from the quest actions and level placements. The spawn-only
    // exports mix friendly actors with enemies. Rebuild only the hostile part on retries.
    // Where no roster survives, use a representative formation for the named objective.
    static final List<Step> STEPS = List.of(
            battle(600404, "600404", 133507034, 24090101, 24090101),
            battle(600509, "600509", 133509164, 24090101, 24090101),
            battle(600014, "600014", 133606104, 23070101, 23072101, 23077101),
            battle(600207, "600207", 220276004, 23080201, 23080301),
            battle(600915, "600915", 133607161, 22130001, 22130101, 22130201),
            battle(601016, "601016", 220278001, 24100101),
            battle(601010, "6010101", 220278001, 24100101),
            battle(601206, "Q601206", 133606204, 22130001, 22130101, 22130201, 22131001),
            battle(1600904, "Q1600904", 220334001, 22130001, 22130101, 22131001),
            battle(1600914, "Q1600914", 220333001, 22130001, 22130101, 22130201),
            battle(1601026, "Q1601026", 220334005, 22131001, 22130101, 22130001, 22130201),
            battle(7600306, "Q7600306", 133601124, 23070101, 23072101, 23077101),
            battle(7600308, "Q7600308", 133601124, 23071102, 23072101, 23075101),
            battle(7600349, "Q7600349", 133601229, 23073101, 23076101),
            battle(7600359, "Q7600359", 133601173, 23072101, 23071101, 23076101),
            battle(7600323, "Q7600323", 133601037, 23071101, 23079201, 23074102),
            battle(7600327, "Q7600327", 133601342, 23070101, 23075101),
            battle(7600335, "Q76003351", 133601039, 23072101, 23070102, 23079202, 23077102),
            battle(7600338, "Q7600338", 133601139, 23079401),
            battle(7600408, "Q7600408", 133607048, 23070101, 23072101, 23077101),
            battle(7609304, "Q7609304", 133611422, 22130101, 22130101, 22130002, 22130002, 22130101),
            battle(7609903, "Q7609903", 133611001, 22050201, 22050201),
            battle(7610035, "Q7610035", 133610013, 22130002, 22130101, 22130101, 22130101, 22131003),
            battle(7610019, "Q7610019", 133610041, 22140103, 22140103, 22140103, 22140103, 22140103, 22140103),
            battle(7610023, "Q7610023", 133610033, 22150103),
            battle(7611703, "Q7611703", 133607366, 25010101, 25010301, 25010701),
            battle(7667108, "7667108", 133611192, 22140101, 22140101, 22140101, 22131001, 22130101, 22130101),
            battle(7667308, "7667308", 133611452, 20081202),
            arrive(600023, "600023", 133607032),
            arrive(600113, "600113", 220277003),
            arrive(600225, "600225", 133604080),
            arrive(600602, "600602", 220274014),
            arrive(600906, "600906", 133607161),
            arrive(600908, "600908", 133607161),
            arrive(600909, "6009091", 133607190),
            arrive(601015, "601015", 220278001),
            arrive(601810, "Q601810_Finish", 220280001),
            arrive(601842, "Q601842_Finish", 220295002),
            arrive(7610056, "Q7610003", 133610080),
            arrive(7610106, "Q7610106", 133611239),
            interact(600013, "600013", 133607157),
            interact(600407, "600407", 133504652),
            interact(600408, "600408", 133504653),
            interact(600907, "600907", 133607161),
            interact(600919, "6009191", 133607161),
            interact(7600310, "Q7600310", 133601073),
            interact(7600348, "Q7600348", 133601229),
            interact(7609913, "Q7609913", 133611587));

    private static final Map<Integer, Step> BY_ID = new HashMap<>();
    private static final Map<Integer, Boolean> NATIVE = new ConcurrentHashMap<>();
    static {
        for (var step : STEPS) BY_ID.put(step.id, step);
    }

    static boolean is(int id, Kind kind) {
        var step = BY_ID.get(id);
        return step != null && step.kind == kind;
    }

    static Objective objective(Step step, QuestData data) {
        if (data == null || data.getSubId() != step.id || data.getMainId() != step.id / 100
                || data.getFinishCond() == null || data.getFinishCond().size() != 1) return null;
        var cond = data.getFinishCond().getFirst();
        if (cond.getType() != QUEST_CONTENT_LUA_NOTIFY || !step.signal.equals(cond.getParamStr())
                || cond.getCount() > 1) return null;
        var guide = data.getGuide();
        var pos = ContentLeaveSceneRange.parseGuidePoint(guide);
        int scene = step.group < 200000000 ? 3 : (step.group - 200000000) / 1000;
        if (pos == null || guide.getGuideScene() != scene
                || !guide.getParam().getFirst().startsWith("[" + scene + "_")) return null;
        int radius = switch (step.kind) {
            case BATTLE -> 35;
            case ARRIVAL -> 6;
            case INVESTIGATE -> 16;
        };
        return new Objective(step.id, scene, pos, radius, List.of(),
                List.of(new Round(step.signal, step.enemies)));
    }

    private static boolean nativeScript(Step step, int scene) {
        return NATIVE.computeIfAbsent(step.id, unused -> {
            var root = FileUtils.getResourcePath("Scripts/Scene/" + scene);
            if (scene != 3 && Files.isRegularFile(root.resolve("scene" + scene + "_block" + scene + ".lua")))
                return true;
            var path = root.resolve("scene" + scene + "_group" + step.group + ".lua");
            if (!Files.isRegularFile(path)) return false;
            try {
                var lua = Files.readString(path);
                return lua.contains("AddQuestProgress") || lua.contains("require(")
                        || lua.contains("require ") || lua.contains("function ");
            } catch (IOException e) {
                return true;
            }
        });
    }

    static Objective nearby(Player player, Scene scene) {
        for (var step : STEPS) {
            var quest = player.getQuestManager().getQuestById(step.id);
            if (!active(quest)) continue;
            var obj = objective(step, quest.getQuestData());
            if (obj == null || scene.getId() != obj.sceneId()
                    || player.getPosition().computeDistance(obj.position()) > obj.radius()
                    || nativeScript(step, scene.getId())) continue;
            if (step.kind == Kind.BATTLE && hasEnemies(scene, step)) continue;
            return obj;
        }
        return null;
    }

    private static boolean active(GameQuest quest) {
        return quest != null && quest.getState() == QUEST_STATE_UNFINISHED
                && !quest.getMainQuest().isFinished();
    }

    private static boolean hasEnemies(Scene scene, Step step) {
        return scene.getEntities().values().stream().anyMatch(e -> e instanceof EntityMonster m
                && m.getGroupId() == step.group && step.enemies.contains(m.getEntityTypeId()) && m.isAlive());
    }

    /** Static placement exports have no last-death Lua event. Credit only a real group kill. */
    public static void onDeath(EntityMonster monster) {
        int group = monster.getGroupId();
        if (group < 133600000 || group >= 133700000 || !QuestManager.isQuestingActive()) return;
        var scene = monster.getScene();
        if (scene.getId() != 3 || scene.getWorld().isMultiplayer()) return;
        var player = scene.getWorld().getHost();
        if (player == null || player.getScene() != scene) return;
        for (var step : STEPS) {
            if (group != step.group || !step.enemies.contains(monster.getEntityTypeId())) continue;
            var quest = player.getQuestManager().getQuestById(step.id);
            if (!active(quest)) continue;
            var obj = objective(step, quest.getQuestData());
            if (obj == null || nativeScript(step, 3) || hasEnemies(scene, step)
                    || player.getPosition().computeDistance(obj.position()) > 60) continue;
            int started = quest.getStartTime();
            QuestManager.eventExecutor.execute(() -> {
                if (!active(quest) || quest.getStartTime() != started || player.getScene() != scene
                        || scene.getWorld().isMultiplayer() || !QuestManager.isQuestingActive()
                        || hasEnemies(scene, step)) return;
                if (player.getPlayerProgress().getCurrentProgress(step.signal) < 1) {
                    player.getPlayerProgress().addToCurrentProgress(step.signal, 1);
                    player.save();
                }
                player.getQuestManager().triggerEvent(QUEST_CONTENT_LUA_NOTIFY, step.signal, 0);
            });
            return;
        }
    }
}
