package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestState.*;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.enums.QuestCond;
import emu.grasscutter.game.quest.enums.QuestContent;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntPredicate;

/** Repair only the placeholder or circular gates in the 7.3 export. */
public final class FontaineQuestSupport {
    private FontaineQuestSupport() {}

    // MainQuestFmtQuestRelate. These openings have STATE_EQUAL(0, FINISHED) and
    // no incoming suggested-track edge. Only the hidden dive tutorial needs a statue.
    static List<Integer> eligible(int rank, IntPredicate finished, boolean hasStatue) {
        var result = new java.util.ArrayList<Integer>();
        if (rank >= 40 && finished.test(8012)) result.add(4004);
        if (rank >= 40 && finished.test(4025)) result.add(8019);
        if (hasStatue && finished.test(311)) result.add(74668);
        if (finished.test(4002)) {
            result.add(74667);
            result.add(74034);
            result.add(74037);
            result.add(74800);
        }
        return result;
    }

    static void offer(QuestManager manager) {
        if (!QuestManager.isQuestingActive()) return;
        var player = manager.getPlayer();
        var points = player.getUnlockedScenePoints().get(3);
        boolean statue = points != null && List.of(770, 771, 772, 814, 815, 922, 923, 1121)
                .stream().anyMatch(points::contains);
        eligible(player.getLevel(), manager::finishedStory, statue)
                .forEach(manager::startMainQuestIfUnlinked);
    }

    record Link(int step, int exported, int after) {
        boolean matches(QuestData data, int expected) {
            if (data == null || data.getSubId() != step || data.getMainId() != step / 100
                    || data.getAcceptCond() == null || data.getAcceptCond().size() != 1) return false;
            var gate = data.getAcceptCond().getFirst();
            return gate.getType() == QuestCond.QUEST_COND_STATE_EQUAL
                    && Arrays.equals(gate.getParam(), new int[] {expected, QUEST_STATE_FINISHED.getValue()});
        }
    }

    // A watcher that finishes when a task finishes must run alongside that task.
    // Keep each original finish condition, including investigation and failure checks.
    static final List<Link> LINKS = List.of(
            new Link(400415, 0, 400428),
            new Link(400517, 400518, 400502),
            new Link(400503, 400517, 400502),
            new Link(400621, 400618, 400601),
            new Link(400626, 400602, 400601),
            new Link(400624, 400625, 400619),
            new Link(400602, 400624, 400619),
            new Link(400220, 0, 400204),
            new Link(400217, 0, 400208),
            new Link(401507, 0, 401505),
            new Link(401523, 0, 401569),
            new Link(401510, 401509, 401557),
            new Link(401588, 401587, 401561),
            new Link(401589, 401588, 401561),
            new Link(401508, 401589, 401561),
            new Link(401591, 401590, 401565),
            new Link(401592, 401591, 401565),
            new Link(401515, 401592, 401565),
            new Link(401805, 0, 401802),
            new Link(402401, 0, 402426),
            new Link(402406, 0, 402429),
            new Link(402422, 0, 402410),
            new Link(402511, 0, 402510),
            new Link(1400407, 0, 1400405),
            new Link(1400703, 0, 1400702),
            new Link(1401211, 0, 1401201),
            new Link(1402103, 1402121, 1402102),
            new Link(1402104, 0, 1402103),
            new Link(1402215, 0, 1402210),
            new Link(1402208, 0, 1402207),
            new Link(1403303, 0, 1403301),
            new Link(1404408, 1404406, 1404422),
            new Link(1404414, 1404420, 1404409),
            new Link(1404423, 1404412, 1404411),
            new Link(1404629, 1404603, 1404620),
            new Link(7400008, 7400017, 7400007),
            new Link(7400004, 0, 7400007),
            new Link(7400424, 0, 7400408),
            new Link(7400819, 7400830, 7400818),
            new Link(7401006, 7401002, 7401001),
            new Link(7401124, 0, 7401110),
            new Link(7401405, 0, 7401403),
            new Link(7401410, 0, 7401403),
            new Link(7401412, 0, 7401403),
            new Link(7401416, 0, 7401405),
            new Link(7404422, 7404404, 7404402),
            new Link(7404403, 7404423, 7404422),
            new Link(7404419, 7404418, 7404403),
            new Link(7405338, 7405383, 7405348),
            new Link(7405349, 7405338, 7405348),
            new Link(7408213, 7408205, 7408215),
            new Link(7411320, 7411304, 7411303),
            new Link(7418426, 7418404, 7418433),
            new Link(7418409, 7418420, 7418408),
            new Link(7418904, 7418903, 7418902),
            new Link(7419523, 7419531, 7419530),
            new Link(7422202, 7422201, 7422211),
            new Link(7422308, 7422307, 7422306));

    // Each TalkExcel row has exactly one begin condition: THIS step must be active.
    // The corresponding QuestExcel rows have no finish condition at all.
    public static boolean missingTalk(int parent, int step) {
        return parent == step / 100 && switch (step) {
            case 7411305, 7411521, 7411607, 7411623, 7411626, 7469901, 7471801 -> true;
            default -> false;
        };
    }

    public static void repairGate(QuestData data) {
        // The first Meropide morning is selected while the work/clue tracker is running.
        if ((data.getSubId() == 401504 || data.getSubId() == 401505) && data.getMainId() == 4015) {
            int expected = data.getSubId() == 401504 ? 0 : 401504;
            if (new Link(data.getSubId(), expected, 401501).matches(data, expected))
                data.getAcceptCond().getFirst().setParam(new int[] {401501, QUEST_STATE_UNFINISHED.getValue()});
            return;
        }
        for (var link : LINKS) {
            if (link.matches(data, link.exported())) {
                data.getAcceptCond().getFirst().setParam(
                        new int[] {link.after(), QUEST_STATE_FINISHED.getValue()});
                return;
            }
        }
    }

    static void resume(QuestManager manager) {
        if (!QuestManager.isQuestingActive()) return;
        offer(manager);
        var tracker = manager.getQuestById(401501);
        if (tracker != null && !tracker.getMainQuest().isFinished()
                && tracker.getState() == QUEST_STATE_UNFINISHED) tracker.triggerStateEvents();
        for (var link : LINKS) {
            var next = manager.getQuestById(link.step());
            if (next == null || next.getMainQuest().isFinished()
                    || next.getState() != QUEST_STATE_UNSTARTED) continue;
            var prior = next.getMainQuest().getChildQuestById(link.after());
            if (prior == null || prior.getState() != QUEST_STATE_FINISHED) continue;
            if (link.matches(next.getQuestData(), link.after()))
                manager.addQuest(next.getQuestData());
        }
        manager.queueEvent(QuestContent.QUEST_CONTENT_EVENTS_ITEM_STATUS);
    }
}
