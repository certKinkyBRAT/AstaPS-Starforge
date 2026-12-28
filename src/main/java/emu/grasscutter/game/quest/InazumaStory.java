package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestExec.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.data.excels.quest.QuestData.QuestExecParam;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.game.world.Scene;
import java.util.*;

/** Repair incomplete Chapter II actions and prerequisites in the 7.3 quest data. */
public final class InazumaStory {
    private InazumaStory() {}

    // The flattened story entries reference finished quest zero. Link only the
    // missing steps. Native parent handoffs handle both endings of 12005.
    private static final Map<Integer, Integer> PREVIOUS = Map.ofEntries(
            Map.entry(1200401, 200711), Map.entry(1201001, 200711),
            Map.entry(1200517, 1200507), Map.entry(1200514, 1200511),
            Map.entry(1200606, 1200603),
            Map.entry(1200703, 1200702),
            Map.entry(1200710, 1200703), Map.entry(1200711, 1200703));

    public static int predecessor(int step, int previous) {
        // All three wall talks require 1200708 active. Requiring the two decoy
        // talks before the search creates a cycle. Open them alongside the real wall.
        int exported = switch (step) {
            case 1200703 -> 1200710;
            case 1200710 -> 1200711;
            case 1200711 -> 1200702;
            default -> 0;
        };
        return previous == exported ? PREVIOUS.getOrDefault(step, 0) : 0;
    }

    static int reportedTalk(GameQuest quest) {
        // The festival conversation also satisfies its immediately following hidden
        // step. The repair conversation may arrive before the repair plot finishes.
        int step = quest.getSubQuestId();
        if (step != 1200816 && step != 200926) return 0;
        var parent = quest.getMainQuest();
        if (parent == null || parent.isFinished() || parent.getTalks() == null
                || quest.getState() != QuestState.QUEST_STATE_UNFINISHED) return 0;
        int talk = step == 1200816 ? 1200802 : 200935;
        var previous = parent.getChildQuestById(step == 1200816 ? 1200803 : 200904);
        if (previous == null || previous.getState() != QuestState.QUEST_STATE_FINISHED
                || !parent.getTalks().containsKey(talk)) return 0;
        var finish = quest.getQuestData().getFinishCond();
        return finish.size() == 1 && finish.getFirst().getType() == QuestContent.QUEST_CONTENT_COMPLETE_TALK
                && Arrays.equals(finish.getFirst().getParam(), new int[] {talk, 0}) ? talk : 0;
    }

    static void resumeOnLogin(QuestManager manager) {
        PREVIOUS.forEach((step, previous) -> {
            var data = GameData.getQuestDataMap().get(step);
            if (data == null || manager.wasSubQuestStarted(data)) return;
            var parent = manager.getMainQuestById(data.getMainId());
            if (parent != null && parent.isFinished()) return;
            var before = manager.getQuestById(previous);
            var gates = data.getAcceptCond();
            if (before != null && before.getState() == QuestState.QUEST_STATE_FINISHED
                    && gates.size() == 1 && gates.getFirst().getType() == QuestCond.QUEST_COND_STATE_EQUAL
                    && Arrays.equals(gates.getFirst().getParam(), new int[] {previous, 3})) {
                manager.addQuest(data);
            }
        });
    }

    private static QuestExecParam action(QuestExec type, String... params) {
        var action = new QuestExecParam();
        action.setType(type);
        action.setParam(params);
        return action;
    }

    private static QuestExecParam suite(int group, int number) {
        return action(QUEST_EXEC_REFRESH_GROUP_SUITE, group >= 166000000 ? "6" : "3", group + "," + number);
    }

    private static QuestExecParam notifyGroup(int scene, int group) {
        return action(QUEST_EXEC_NOTIFY_GROUP_LUA, Integer.toString(scene), Integer.toString(group));
    }

    // Each number selects an existing suite. Lua owns subsequent waves, timers,
    // targets, worktop options and success/failure. No synthetic quest credit.
    public static List<QuestExecParam> begin(int step, List<QuestExecParam> existing) {
        if (!existing.isEmpty()) return existing;
        return switch (step) {
            case 200102 -> List.of(suite(133108907, 1));
            case 200105 -> List.of(suite(133108908, 1));
            case 200112 -> List.of(suite(133108006, 1));
            case 200205 -> List.of(suite(133108003, 1));
            case 200207 -> List.of(suite(133108003, 2));
            case 200208 -> List.of(suite(133108909, 1));
            case 200210 -> List.of(suite(133108910, 1));
            case 201309 -> List.of(suite(133209024, 1));
            case 200502 -> List.of(suite(133221001, 2));
            case 1200507 -> List.of(suite(133220142, 1));
            case 1200510 -> List.of(suite(133220074, 2));
            case 1200703 -> List.of(suite(133220078, 2));
            case 1201208 -> List.of(suite(133220126, 1));
            case 1201209, 1201202 -> List.of(notifyGroup(3, 133220126));
            case 1201303 -> List.of(suite(133209002, 1));
            case 1201306 -> List.of(suite(133209003, 1), notifyGroup(3, 133209003));
            case 200922 -> List.of(suite(133212145, 1));
            case 200918 -> List.of(suite(133212160, 1));
            case 200911 -> List.of(suite(133212147, 2));
            case 200907 -> List.of(suite(133212144, 2));
            case 200928 -> List.of(suite(133212144, 3));
            case 200930 -> List.of(suite(133212144, 4));
            case 201401 -> List.of(suite(133211001, 1));
            case 201602 -> List.of(suite(133220353, 2));
            case 201603 -> List.of(suite(133220353, 3));
            case 202004 -> List.of(notifyGroup(20117, 220117001));
            case 800502 -> List.of(suite(166001123, 1), notifyGroup(6, 166001123));
            case 800506 -> List.of(suite(166001124, 1));
            case 800509 -> List.of(suite(166001125, 1));
            case 800613 -> List.of(suite(166001282, 1));
            case 800607 -> List.of(suite(166001137, 1));
            case 800701 -> List.of(notifyGroup(6, 166001327));
            case 800702 -> List.of(suite(166001126, 1));
            case 800704, 800705, 800706, 800707 -> List.of(suite(166001127 + step - 800704, 1));
            default -> existing;
        };
    }

    public static List<QuestExecParam> finish(int step, List<QuestExecParam> existing) {
        // Signora's first form and cold climate belong to the dialogue finish event.
        if (step == 201901 && existing.isEmpty()) return List.of(notifyGroup(20114, 220114001));
        if (step == 200911 && existing.isEmpty()) return List.of(suite(133212147, 1));
        if (step == 200208 && existing.stream().noneMatch(a ->
                a.getType() == QUEST_EXEC_UNREGISTER_DYNAMIC_GROUP
                        && a.getParam().length > 0 && "133108909".equals(a.getParam()[0]))) {
            var actions = new ArrayList<>(existing);
            actions.add(action(QUEST_EXEC_UNREGISTER_DYNAMIC_GROUP, "133108909"));
            return List.copyOf(actions);
        }
        return existing;
    }

    /** Scripted waves can be retried immediately, without resetting ordinary camps. */
    public static boolean activeBattle(Scene scene, int group) {
        if (scene == null || scene.getWorld() == null || scene.getWorld().getHost() == null) return false;
        int step = switch (group) {
            case 133108907 -> 200102;
            case 133108908 -> 200105;
            case 133108006 -> 200112;
            case 133108909 -> 200208;
            case 133108910 -> 200210;
            case 133209024 -> 201309;
            case 133221001 -> 200502;
            case 133220074 -> 1200510;
            case 133209002 -> 1201303;
            case 133209003 -> 1201306;
            case 133212145 -> 200922;
            case 133212147 -> 200911;
            case 133210215 -> 201007;
            case 133210216 -> 201008;
            case 133211001 -> 201404;
            case 133220353 -> 201603;
            case 166001123 -> 800502;
            case 166001124 -> 800506;
            case 166001125 -> 800509;
            case 166001137 -> 800607;
            case 166001126 -> 800702;
            case 166001127, 166001128, 166001129, 166001130 -> 800704 + group - 166001127;
            default -> 0;
        };
        if (step == 0 && group != 133212144) return false;
        if (scene.getId() != (group >= 166000000 ? 6 : 3)) return false;
        var manager = scene.getWorld().getHost().getQuestManager();
        if (group == 133212144)
            return active(manager, 200907) || active(manager, 200928) || active(manager, 200930);
        return active(manager, step) || group == 133211001 && active(manager, 201403);
    }

    private static boolean active(QuestManager manager, int step) {
        var quest = manager.getQuestById(step);
        return quest != null && quest.getState() == QuestState.QUEST_STATE_UNFINISHED
                && !quest.getMainQuest().isFinished();
    }
}
