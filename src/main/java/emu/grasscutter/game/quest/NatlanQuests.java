package emu.grasscutter.game.quest;

import static emu.grasscutter.game.quest.enums.QuestState.*;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.game.world.Position;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Missing 7.3 links only. A real prerequisite in a newer resource pack always wins. */
public final class NatlanQuests {
    private NatlanQuests() {}

    // MainQuestFmtQuestRelate and ChapterFmtQuestRelate (Mavuika). Ordinary links within
    // acts are already handled by GameMainQuest. The first tribal acts use reputation gates.
    record Gate(int parent, int rank, int... requires) {
        boolean earned(QuestManager manager) {
            return manager.getPlayer().getLevel() >= rank
                    && Arrays.stream(requires).allMatch(manager::finishedStory);
        }
    }

    static final List<Gate> GATES = List.of(
            new Gate(5000, 28, 8021),
            new Gate(8016, 28, 5029),
            new Gate(5032, 28, 5029),
            new Gate(15001, 28, 15000),
            new Gate(15002, 28, 15001, 5007),
            new Gate(15006, 28, 15005),
            new Gate(15007, 28, 15006, 5006),
            new Gate(15017, 28, 15012),
            new Gate(15013, 28, 15017, 5014),
            new Gate(15020, 28, 15019),
            new Gate(15021, 28, 15020, 5014),
            new Gate(15025, 28, 15024),
            new Gate(15026, 28, 15025, 5029),
            new Gate(15033, 28, 15018, 5001, 5002),
            new Gate(15030, 28, 15033, 5029),
            // World quest continuations without a suggestTrackMainQuestList link.
            new Gate(75004, 0, 75001),
            new Gate(75011, 0, 75006),
            new Gate(75019, 0, 75011, 75004, 75016),
            new Gate(75002, 0, 75019),
            new Gate(75008, 0, 75002),
            new Gate(75014, 0, 75079),
            new Gate(75086, 0, 75014),
            new Gate(75087, 0, 75086),
            new Gate(75070, 0, 75064),
            new Gate(75071, 0, 75070),
            new Gate(75247, 0, 75246),
            new Gate(75650, 0, 5001));

    // These are hidden listeners, not visible commissions. The player must still trigger
    // the actual conversation, plot, gadget or Lua event in the world.
    static final int[] COMPANION_FOLLOWUPS = {
        75001, 75006, 75009, 75010, 75015, 75016, 75017, 75018, 75022, 75024, 75025,
        75028, 75029, 75030, 75032, 75034, 75035, 75036, 75048, 75079, 75094, 75104,
        75107, 75178, 75179, 75233, 75252
    };

    static void offer(QuestManager manager) {
        if (!QuestManager.isQuestingActive()) return;
        for (var gate : GATES) {
            if (gate.earned(manager)) manager.startMainQuestIfUnlinked(gate.parent());
        }
        if (manager.finishedStory(75000)) {
            for (int parent : COMPANION_FOLLOWUPS) {
                if (!QuestManager.canResumeUnlinkedParent(manager.getMainQuestById(parent))) continue;
                var opening = QuestManager.openingStep(parent);
                if (opening != null && opening.isHidden())
                    manager.startMainQuestIfUnlinked(parent);
            }
            if (manager.finishedStory(75016)) manager.startMainQuestIfUnlinked(75023);
        }
    }

    // Surface path between the two "Go deeper into Natlan" markers, and the quest cave.
    private static final Position ENTRANCE = new Position(-1409.003f, 134.388f, 7397.680f);
    private static final Position CAVE = new Position(-1323.463f, -6.230f, 7516.612f);

    static void checkEntrance(Player player) {
        if (!QuestManager.isQuestingActive() || player.getSceneId() != 3
                || player.getSceneLoadState() != Player.SceneLoadState.LOADED
                || player.getWorld().getHost() != player || player.getWorld().isMultiplayer()
                || (player.getPosition().computeDistance(ENTRANCE) > 60
                        && player.getPosition().computeDistance(CAVE) > 45)) return;
        var manager = player.getQuestManager();
        if (manager.canStartMainQuestIfUnlinked(75000))
            QuestManager.eventExecutor.execute(() -> manager.startMainQuestIfUnlinked(75000));
    }

    // Each mapped pair is consecutive in the exported quest order.
    // Do not infer dependencies for discarded tails or parallel chapter controllers.
    static int predecessor(int id) {
        return switch (id) {
            case 500210 -> 500209;
            case 500310 -> 500308;
            case 500406 -> 500404;
            case 500505 -> 500502;
            case 500510 -> 500508;
            case 500602 -> 500601;
            case 501402 -> 501401;
            case 502902 -> 502901;
            case 503320 -> 503304;
            case 1500305 -> 1500319;
            case 1500807 -> 1500806;
            case 1502518 -> 1502517;
            case 1502710 -> 1502706;
            case 1502707 -> 1502710;
            default -> 0;
        };
    }

    // A controller cannot wait for one of its own descendants while holding the only
    // entrance to that chain. Open the first child when the controller STARTS.
    static final Map<Integer, Integer> CONTROLLERS = Map.ofEntries(
            Map.entry(500607, 500620), Map.entry(500614, 500610), Map.entry(501602, 501618),
            Map.entry(1500003, 1500002), Map.entry(1500415, 1500402),
            Map.entry(1500603, 1500604), Map.entry(1500615, 1500603),
            Map.entry(1501018, 1501016), Map.entry(1501024, 1501018),
            Map.entry(1501914, 1501916), Map.entry(1502412, 1502415),
            Map.entry(1504421, 1504420), Map.entry(1504430, 1504421),
            Map.entry(7517908, 7517914), Map.entry(7517904, 7517911),
            Map.entry(7500001, 7500012), Map.entry(7501005, 7501004),
            Map.entry(7501412, 7501415), Map.entry(7502506, 7502504),
            Map.entry(7510420, 7510422), Map.entry(7517802, 7517812),
            Map.entry(7521221, 7521204), Map.entry(7521223, 7521207),
            Map.entry(7524706, 7524702));

    // These rows have no predicate in either export. Preserve them in saved games.
    // The three transitions have no action of their own. Both path checkpoints need
    // an actual visit, including the one that activates the monster encounter.
    public static List<QuestData.QuestContentCondition> restoreEmptyStep(QuestData row) {
        int id = row.getSubId();
        int previous = switch (id) {
            case 503324 -> 503303; // "Temporarily discarded" before the ball launcher.
            case 7501731 -> 7501702;
            case 7503202 -> 7503207;
            case 7517901 -> 7517903;
            case 7517904 -> 7517911;
            default -> 0;
        };
        if (previous == 0 || row.getMainId() != id / 100 || row.getAcceptCond().size() != 1
                || row.getAcceptCond().getFirst().getType() != QuestCond.QUEST_COND_STATE_EQUAL
                || !Arrays.equals(row.getAcceptCond().getFirst().getParam(), new int[] {previous, 3}))
            return row.getFinishCond();
        var condition = new QuestData.QuestContentCondition();
        if (id == 7517901 || id == 7517904) {
            condition.setType(QuestContent.QUEST_CONTENT_LUA_NOTIFY);
            condition.setParam(new int[] {0, 0});
            condition.setParamStr("natlan_path_" + id);
            condition.setCount(1);
        } else {
            condition.setType(QuestContent.QUEST_CONTENT_QUEST_STATE_EQUAL);
            condition.setParam(new int[] {previous, 3});
        }
        return List.of(condition);
    }

    public static void repairGate(QuestData row) {
        int id = row.getSubId();
        if (row.getMainId() != id / 100 || row.getAcceptCond().size() != 1) return;
        var gate = row.getAcceptCond().getFirst();
        if (gate.getType() != QuestCond.QUEST_COND_STATE_EQUAL) return;
        int before = predecessor(id);
        if (before != 0 && Arrays.equals(gate.getParam(), new int[] {0, 3})) {
            gate.setParam(new int[] {before, 3});
        } else if (CONTROLLERS.containsKey(id)
                && Arrays.equals(gate.getParam(), new int[] {CONTROLLERS.get(id), 3})) {
            gate.setParam(new int[] {CONTROLLERS.get(id), QUEST_STATE_UNFINISHED.getValue()});
        }
    }

    // Consecutive steps sharing a single conversation. Restrict replay to this parent
    // and the exact saved talk, including when the session ended between the steps.
    private static final Map<Integer, Integer> SHARED_TALKS = Map.ofEntries(
            Map.entry(500007, 500019), Map.entry(500110, 500112), Map.entry(502324, 502323),
            Map.entry(503208, 503205), Map.entry(1500011, 1500005), Map.entry(1503310, 1503309),
            Map.entry(7500138, 7500135), Map.entry(7500142, 7500141),
            Map.entry(7501010, 7501011), Map.entry(7521002, 7521001));

    static int sharedTalk(GameQuest step) {
        var previous = SHARED_TALKS.get(step.getSubQuestId());
        if (previous == null || step.getState() != QUEST_STATE_UNFINISHED) return 0;
        var parent = step.getMainQuest();
        var before = parent.getChildQuestById(previous);
        if (parent.isFinished() || before == null || before.getState() != QUEST_STATE_FINISHED
                || parent.getTalks() == null) return 0;
        int talk = onlyTalk(step.getQuestData());
        return talk > 0 && talk == onlyTalk(before.getQuestData()) && parent.getTalks().containsKey(talk)
                ? talk : 0;
    }

    private static int onlyTalk(QuestData data) {
        if (data == null || data.getFinishCond().size() != 1) return 0;
        var condition = data.getFinishCond().getFirst();
        return condition.getType() == QuestContent.QUEST_CONTENT_COMPLETE_TALK
                && condition.getParam() != null && condition.getParam().length > 0
                ? condition.getParam()[0] : 0;
    }

    static void resume(QuestManager manager) {
        if (!QuestManager.isQuestingActive()) return;
        for (var parent : manager.getActiveMainQuests()) {
            for (var step : List.copyOf(parent.getChildQuests().values())) {
                int id = step.getSubQuestId();
                int previous = predecessor(id);
                boolean controller = CONTROLLERS.containsKey(id);
                if (controller) previous = CONTROLLERS.get(id);
                if (previous == 0 || step.getState() != QUEST_STATE_UNSTARTED
                        || step.getQuestData() == null) continue;
                var gates = step.getQuestData().getAcceptCond();
                var before = parent.getChildQuestById(previous);
                var required = controller ? QUEST_STATE_UNFINISHED : QUEST_STATE_FINISHED;
                if (before != null && before.getState() == required && gates.size() == 1
                        && gates.getFirst().getType() == QuestCond.QUEST_COND_STATE_EQUAL
                        && Arrays.equals(gates.getFirst().getParam(), new int[] {previous, required.getValue()}))
                    manager.addQuest(step.getQuestData());
            }
        }
        offer(manager);
    }

    static boolean waitingForWorldTrigger(GameMainQuest parent) {
        int id = parent.getParentQuestId();
        if (id < 75000 || id >= 76000) return false;
        var opening = QuestManager.openingStep(id);
        if (opening == null || !opening.isHidden()) return false;
        var first = parent.getChildQuestById(opening.getSubId());
        return first != null && first.getState() == QUEST_STATE_UNFINISHED
                && parent.getActiveQuests().size() == 1;
    }
}
