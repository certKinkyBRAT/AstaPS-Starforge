package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestExec.*;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.data.excels.quest.QuestData.QuestExecParam;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.game.world.Scene;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Only fill empty begin actions when the quest still waits on this group's Lua callback. */
public final class SumeruEncounters {
    private SumeruEncounters() {}

    record Encounter(int step, int group, int suite, String key) {
        boolean matches(QuestData data) {
            return data.getFinishCond().stream().anyMatch(c ->
                    c.getType() == QuestContent.QUEST_CONTENT_LUA_NOTIFY && key.equals(c.getParamStr()));
        }
    }

    private static final List<Encounter> ROWS = List.of(
            new Encounter(300603, 133304160, 1, "13330416001"),
            new Encounter(300605, 133304162, 1, "13330416201"),
            new Encounter(300610, 133306001, 1, "13330600101"),
            new Encounter(301204, 133302084, 1, "1333020841"),
            new Encounter(301702, 133302159, 1, "Q301701"),
            new Encounter(301807, 133308024, 1, "Q301807"),
            new Encounter(301917, 133303130, 1, "301917"),
            new Encounter(302003, 133303131, 1, "302003"),
            new Encounter(302204, 133302555, 1, "133302555"),
            new Encounter(302408, 133310582, 1, "302408"),
            new Encounter(302507, 133303483, 1, "302507"),
            new Encounter(800921, 133302728, 1, "13330272801"),
            new Encounter(1300108, 133302028, 1, "1333020281"),
            new Encounter(1300118, 133302040, 1, "q1300118"),
            new Encounter(1300908, 133303394, 1, "1300908"),
            new Encounter(1301003, 133308030, 1, "1301003"),
            new Encounter(1301006, 133308281, 1, "1301006"),
            new Encounter(7301713, 133303426, 2, "7301713_fin"),
            new Encounter(7301710, 133303123, 2, "7301710_fin"),
            new Encounter(7302307, 133303026, 2, "7302307_finish"),
            new Encounter(7302507, 133301058, 2, "7302507_CLEAR"),
            new Encounter(7302508, 133301060, 2, "7302508_CLEAR"),
            new Encounter(7302509, 133301061, 2, "7302509_CLEAR"),
            new Encounter(7302528, 133301050, 2, "7302528_CLEAR"),
            new Encounter(7310413, 133302059, 1, "Q731041301"),
            new Encounter(7310414, 133304149, 1, "Q731041401"),
            new Encounter(7310415, 133302058, 1, "Q731041501"),
            new Encounter(7302315, 133303034, 2, "7302314_finish"),
            new Encounter(7302609, 133304013, 1, "133304013"),
            new Encounter(7302711, 133304039, 1, "133304039"),
            new Encounter(7304904, 133303038, 2, "7304904_finish"),
            new Encounter(7304909, 133304045, 2, "7304909_finish"),
            new Encounter(7304912, 133302006, 2, "7304912_finish"),
            new Encounter(7304915, 133301074, 2, "7304915_finish"),
            new Encounter(7304924, 133303039, 2, "7304924_finish"),
            new Encounter(7305219, 133308002, 1, "WQ7305219"),
            new Encounter(7305404, 133309010, 1, "7305404"),
            new Encounter(7305416, 133309018, 1, "7305416"),
            new Encounter(7305431, 133309026, 1, "7305431"),
            new Encounter(7305502, 133308008, 1, "WQ7305502"),
            new Encounter(7305512, 133308010, 1, "WQ7305512"),
            new Encounter(7305541, 133308023, 1, "WQ7305541"),
            new Encounter(7306118, 133302651, 1, "7306118"),
            new Encounter(7306125, 133315014, 1, "7306125"),
            new Encounter(7306308, 133302696, 1, "7306308"),
            new Encounter(7306310, 133302638, 1, "7306310"),
            new Encounter(7308317, 133309036, 1, "7308317"),
            new Encounter(7310408, 133304147, 1, "Q7310408"),
            new Encounter(7310504, 133302175, 1, "Q7310503"),
            new Encounter(7310902, 133302225, 1, "Q7310902"),
            new Encounter(7318501, 133303367, 1, "7318501_finish"),
            new Encounter(7318503, 133303366, 1, "7318503_finish"),
            new Encounter(7321208, 133308150, 1, "Q7321208"),
            new Encounter(7321936, 133307027, 1, "WQ7321936"),
            new Encounter(7321953, 133307119, 1, "WQ7328753"),
            new Encounter(7322505, 133307062, 1, "q7dujin"),
            new Encounter(7322510, 133308056, 1, "Q7322510"),
            new Encounter(7322521, 133308107, 1, "Q7322521"),
            new Encounter(7323807, 133317029, 1, "7323807"),
            new Encounter(7324406, 133308152, 1, "Q7324406"),
            new Encounter(7325135, 133316096, 1, "7325135"),
            new Encounter(7325615, 133316081, 1, "Q7325615"),
            new Encounter(7326403, 133313032, 1, "Q7326403"),
            new Encounter(7326416, 133313203, 1, "Q7326416"),
            new Encounter(7326411, 133313040, 1, "Q7326411"),
            new Encounter(7326707, 133308287, 1, "Q7326707"),
            new Encounter(7326709, 133308227, 1, "Q7326709"),
            new Encounter(7327905, 133307092, 2, "Q7327905"),
            new Encounter(7328130, 133314213, 1, "Q7328130"),
            new Encounter(7328131, 133314009, 1, "Q7328131"),
            new Encounter(7328133, 133314215, 1, "Q7328133"),
            new Encounter(7328140, 133314320, 1, "Q7328140"),
            new Encounter(7328106, 133314085, 1, "Q7328106"),
            new Encounter(7328109, 133314086, 1, "Q7328108"),
            new Encounter(7328113, 133314089, 1, "Q7328113"),
            new Encounter(7328115, 133314090, 1, "Q7328114"),
            new Encounter(7328120, 133314091, 1, "Q7328120"),
            new Encounter(7328122, 133314092, 1, "Q7328122"),
            new Encounter(7329503, 133318009, 1, "7329503"),
            new Encounter(7330511, 133307209, 1, "7330511"),
            new Encounter(7330906, 133316053, 1, "7330906"),
            new Encounter(7380010, 133302174, 1, "7380010"),
            new Encounter(7380101, 133304233, 1, "7380101_open"),
            new Encounter(7380107, 133304235, 1, "7380101"));

    private static final Map<Integer, Encounter> BY_STEP = ROWS.stream()
            .collect(Collectors.toUnmodifiableMap(Encounter::step, Function.identity()));
    private static final Map<Integer, Encounter> BY_GROUP = ROWS.stream()
            .collect(Collectors.toUnmodifiableMap(Encounter::group, Function.identity()));

    private static QuestExecParam action(QuestExec type, String... params) {
        var action = new QuestExecParam();
        action.setType(type);
        action.setParam(params);
        return action;
    }

    private static QuestExecParam suite(int scene, int group, int index) {
        return action(QUEST_EXEC_REFRESH_GROUP_SUITE, Integer.toString(scene), group + "," + index);
    }

    public static List<QuestExecParam> begin(QuestData data) {
        var existing = data.getBeginExec();
        if (!existing.isEmpty()) return existing;
        var row = BY_STEP.get(data.getSubId());
        if (row != null && row.matches(data)) return List.of(suite(3, row.group, row.suite));
        return switch (data.getSubId()) {
            case 7301715, 7301712, 7301714 ->
                    List.of(action(QUEST_EXEC_NOTIFY_GROUP_LUA, "3", "133303042"));
            case 7302525, 7302506, 7302511, 7302514, 7302518, 7302519, 7302515,
                    7303201, 7303202, 7303203, 7303301, 7303501 ->
                    List.of(action(QUEST_EXEC_NOTIFY_GROUP_LUA, "3", "133301306"));
            case 7302002 -> List.of(suite(3, 133301032, 2));
            case 7302004 -> List.of(suite(3, 133301373, 1));
            case 7302104 -> List.of(suite(3, 133301042, 1));
            case 7302202, 7302208 -> List.of(suite(3, 133301037, 2));
            case 7302210 -> List.of(suite(3, 133301034, 3));
            case 7309802 -> List.of(suite(3, 133301165, 1));
            case 7309805 -> List.of(suite(3, 133301277, 3));
            case 7309102, 7309202, 7309302, 7309402, 7309502, 7309602, 7309702 ->
                    List.of(suite(3, 133301165 + (data.getMainId() - 73090), 1));
            case 7309903 -> List.of(suite(3, 133301277, 5));
            case 7323304 -> List.of(suite(3, 133308063, 2));
            case 7350207 -> List.of(suite(3, 133302264, 2));
            case 7350208 -> List.of(suite(3, 133302265, 2));
            case 7350209 -> List.of(suite(1073, 201073002, 2));
            case 7350210 -> List.of(suite(3, 133302266, 2));
            case 7310402 -> List.of(suite(3, 133302073, 1));
            case 7310405 -> List.of(suite(3, 133304148, 1));
            case 302209 -> List.of(suite(20162, 220162002, 2));
            case 7302401 -> List.of(suite(3, 133301021, 3));
            case 7302402 -> List.of(suite(3, 133301021, 2));
            default -> existing;
        };
    }

    public static List<QuestExecParam> finish(QuestData data) {
        var existing = data.getFinishExec();
        int step = data.getSubId();
        if (step == 303107 && existing.isEmpty())
            return List.of(action(QUEST_EXEC_NOTIFY_GROUP_LUA, "20171", "220171001"));
        if (step == 7302402 && existing.isEmpty()) return List.of(suite(3, 133301021, 0));
        if (step == 7318504 && existing.isEmpty())
            return List.of(action(QUEST_EXEC_UNREGISTER_DYNAMIC_GROUP, "133303366"));
        var row = BY_STEP.get(step);
        if (row == null || !row.matches(data) || step == 7318503) return existing;
        var actions = new ArrayList<>(existing);
        // The arrest challenge has only three suites. Native cleanup unregisters it.
        if (step == 302408) actions.removeIf(a -> a.getType() == QUEST_EXEC_REFRESH_GROUP_SUITE
                && Arrays.equals(a.getParam(), new String[] {"3", "133310582,4"}));
        String group = Integer.toString(row.group);
        for (var action : actions) {
            var params = action.getParam();
            if (params == null || params.length == 0) continue;
            if (action.getType() == QUEST_EXEC_UNREGISTER_DYNAMIC_GROUP && group.equals(params[0])
                    || action.getType() == QUEST_EXEC_REFRESH_GROUP_SUITE && params.length > 1
                            && params[1].startsWith(group + ",")) return List.copyOf(actions);
        }
        if (row.suite == 2 && step != 7327905) actions.add(suite(3, row.group, 0));
        else actions.add(action(QUEST_EXEC_UNREGISTER_DYNAMIC_GROUP, group));
        return List.copyOf(actions);
    }

    public static boolean activeBattle(Scene scene, int group) {
        var row = BY_GROUP.get(group);
        if (row == null && group != 133301021) return false;
        if (scene == null || scene.getId() != 3 || scene.getWorld() == null
                || scene.getWorld().getHost() == null) return false;
        var manager = scene.getWorld().getHost().getQuestManager();
        if (group == 133301021)
            return active(manager, 7302401) || active(manager, 7302410) || active(manager, 7302402);
        return active(manager, row.step) || group == 133303366 && active(manager, 7318504);
    }

    private static boolean active(QuestManager manager, int step) {
        var quest = manager.getQuestById(step);
        return quest != null && quest.getState() == QuestState.QUEST_STATE_UNFINISHED
                && !quest.getMainQuest().isFinished();
    }
}
