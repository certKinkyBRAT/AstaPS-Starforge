package emu.grasscutter.game.quest;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.binout.MainQuestData.SubQuestData;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.quest.enums.QuestState;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/** Repairs for the 7.3 export. Keep these separate from the ordinary quest loader. */
public final class SnezhnayaQuests {
    private SnezhnayaQuests() {}

    public static boolean includes(int id) {
        return id >= 7000 && id <= 7043 || id == 70100 || id >= 77000 && id <= 77909;
    }

    // Parent links missing in both exports, with a matching populated RewardExcel row.
    // Never infer a reward for a new parent or replace an explicit zero/choice list.
    private static final Set<Integer> MISSING_REWARDS = Set.of(
            7005, 7006, 7007, 7008, 7009, 7012, 7013, 7014, 7015, 7016, 7017, 7018, 7019,
            7020, 7023, 7028, 7030, 7031, 7033, 7034, 7035, 7036, 7037,
            77100, 77101, 77102, 77103, 77104, 77107, 77110, 77111, 77112, 77113, 77114,
            77115, 77116, 77128, 77135, 77136, 77145, 77146, 77155, 77160, 77227, 77248,
            77250, 77252);

    public static boolean missingReward(int id) {
        return MISSING_REWARDS.contains(id);
    }

    public static void linkSteps(MainQuestData parent) {
        var steps = Arrays.stream(parent.getSubQuests())
                .sorted(Comparator.comparingInt(SubQuestData::getOrder)).toList();
        if (steps.stream().noneMatch(SubQuestData::isFinishParent)) return;
        int previous = 0;
        for (var step : steps) {
            int id = step.getSubId();
            var data = GameData.getQuestDataMap().get(id);
            if (data == null || data.getMainId() != parent.getId()) break;
            // Chapter 1700 starts at 701101. The alternate talk 701119 fails when
            // 701101 is complete and cannot be a prerequisite for reaching the north.
            if (id == 701152) data.replaceFinishedGate(701119, 701101);
            // The exporter also sequenced rollback-only detours as mandatory story
            // steps. They rewind the very checkpoint needed to accept their successor.
            switch (id) {
                case 701105 -> data.replaceFinishedGate(701139, 701104);
                case 701107 -> data.replaceFinishedGate(701138, 701106);
                case 701126 -> data.replaceFinishedGate(701137, 701130);
                case 701211 -> data.replaceFinishedGate(701251, 701210);
                case 701321 -> data.replaceFinishedGate(701326, 701317);
                case 701303 -> data.replaceFinishedGate(701327, 701302);
                case 701312 -> data.replaceFinishedGate(701323, 701311);
                case 701119, 701139, 701138, 701137, 701250, 701251, 701326, 701327, 701323 -> {
                    data.detachRecoveryStep();
                    continue;
                }
            }
            // A state observer waiting for a later sibling cannot also gate that sibling.
            // E.g. 701733 waits for 701702, which Excel incorrectly puts behind 701733.
            if (previous != 0) {
                data.replaceFinishedGate(0, previous);
                if (id == 701702) data.replaceFinishedGate(701733, 701719);
            }
            if (step.isFinishParent()) break; // do not chain alternate endings or test rows
            if (!waitsForLaterStep(step, steps)) previous = id;
        }
    }

    private static boolean waitsForLaterStep(SubQuestData step, List<SubQuestData> steps) {
        var conditions = step.getFinishCond();
        return conditions != null && !conditions.isEmpty() && conditions.stream().allMatch(c ->
                c.getType() == QuestContent.QUEST_CONTENT_QUEST_STATE_EQUAL
                        && c.getParam() != null && c.getParam().length >= 2
                        && c.getParam()[1] == QuestState.QUEST_STATE_FINISHED.getValue()
                        && steps.stream().anyMatch(other -> other.getSubId() == c.getParam()[0]
                                && other.getOrder() > step.getOrder()));
    }

    // Ordinary story route. Act VI branches enter through their own opening plot.
    // The links across acts are absent from suggestTrackMainQuestList.
    private static final int[] STORY = {
        6038, 7011, 7012, 7013, 7014, 7005, 7006, 7007, 7008, 7009,
        7015, 7016, 7017, 7018, 7019, 7020, 7030, 7031, 7023, 7028, 7033, 7034, 7035, 7036, 7037
    };

    static void offerStory(QuestManager manager) {
        if (!QuestManager.isQuestingActive() || manager.getPlayer().getLevel() < 18) return;
        for (int i = STORY.length - 1; i > 0; i--) {
            if (manager.finishedStory(STORY[i])) return;
            if (!manager.finishedStory(STORY[i - 1])) continue;
            int next = STORY[i];
            if (!manager.canStartMainQuestIfUnlinked(next)) return;
            if (next == 7011 && GameData.getQuestDataMap().containsKey(701101)
                    && GameData.getChapterDataMap().containsKey(1700)
                    && GameData.getChapterDataMap().get(1700).getBeginQuestId() == 701101) {
                manager.addQuest(701101);
            } else {
                manager.startMainQuestIfUnlinked(next);
            }
            return;
        }
    }

    static void offerWidgetQuest(QuestManager manager) {
        var step = manager.getQuestById(701129);
        if (step == null || step.getState() != QuestState.QUEST_STATE_UNFINISHED
                || step.getMainQuest().isFinished() || manager.getPlayer().getInventory().hasWidget(220133))
            return;
        // Hidden 7002 owns the widget. The pack has no script to report its companion
        // plot. Require the preceding story checkpoint and the exact one-item reward.
        var checkpoint = manager.getQuestById(701131);
        var reward = GameData.getRewardDataMap().get(107002);
        var source = GameData.getMainQuestDataMap().get(7002);
        if (checkpoint == null || checkpoint.getState() != QuestState.QUEST_STATE_FINISHED
                || source == null || !Arrays.equals(source.getRewardIdList(), new int[] {107002})
                || reward == null || reward.getAllRewardItems().size() != 1
                || reward.getAllRewardItems().getFirst().getId() != 220133
                || reward.getAllRewardItems().getFirst().getCount() != 1) return;
        manager.startMainQuestIfUnlinked(7002);
        var widget = manager.getQuestById(700201);
        if (widget != null && widget.getState() == QuestState.QUEST_STATE_UNFINISHED
                && !widget.getMainQuest().isFinished()) {
            manager.triggerEvent(QuestContent.QUEST_CONTENT_FINISH_PLOT, "", 700201);
        }
    }

    public static boolean keepTrainWidget(int step, int item) {
        // These temporary removals have no matching restore action in 7.3.
        return item == 220133 && (step == 701211 || step == 7716002
                || step == 7716030 || step == 7716032);
    }

    static void offerFollowups(QuestManager manager) {
        offerStory(manager);
        // Time and state openers need to be running before their first event.
        if (manager.finishedStory(396) && manager.getPlayer().getQuestGlobalVariables().getOrDefault(701204, 0) == 1)
            manager.startMainQuestIfUnlinked(77129);
        if (manager.finishedStory(77129)) manager.startMainQuestIfUnlinked(77130);
        if (manager.finishedStory(7012) && manager.finishedStory(77112)
                && manager.finishedStory(77101)) manager.startMainQuestIfUnlinked(77160);
        if (manager.finishedStory(77651) && manager.finishedStory(77204)
                && manager.finishedStory(77144)) manager.startMainQuestIfUnlinked(77656);
        if (manager.finishedStory(77249)) manager.startMainQuestIfUnlinked(77134);
        for (int previous = 77658; previous < 77663; previous++) {
            if (manager.finishedStory(previous)) manager.startMainQuestIfUnlinked(previous + 1);
        }
    }

    private static boolean active(QuestManager manager, int step) {
        var quest = manager.getQuestById(step);
        return quest != null && quest.getState() == QuestState.QUEST_STATE_UNFINISHED
                && !quest.getMainQuest().isFinished();
    }

    static void onSignal(QuestManager manager, String signal) {
        if (signal == null || !(signal.startsWith("Q77") || signal.startsWith("77"))) return;
        for (var route : SIDE) {
            if (!signal.startsWith(Integer.toString(route[0]), signal.startsWith("Q") ? 1 : 0)
                    && !(route[0] == 77655 && "7765401".equals(signal))) continue;
            var parent = GameData.getMainQuestDataMap().get(route[0]);
            if (parent == null || !manager.canStartMainQuestIfUnlinked(route[0])) continue;
            var first = Arrays.stream(parent.getSubQuests())
                    .min(Comparator.comparingInt(SubQuestData::getOrder)).orElseThrow();
            var data = GameData.getQuestDataMap().get(first.getSubId());
            if (data.getFinishCond().stream().noneMatch(c ->
                    c.getType() == QuestContent.QUEST_CONTENT_LUA_NOTIFY
                            && signal.equals(c.getParamStr()))) continue;
            for (int i = 1; i < route.length; i++) if (!manager.finishedStory(route[i])) return;
            manager.startMainQuestIfUnlinked(route[0]);
            return;
        }
    }

    // MainQuestFmtQuestRelate parent requirements, plus the two within-chapter
    // transitions confirmed by the chapter ends 7710117 and 7711204.
    private static final int[][] SIDE = {
        {77001,77000}, {77002,77000}, {77003,77000}, {77004,77000}, {77005,77000},
        {77006,77000}, {77007,77000}, {77008,77000}, {77009,77000}, {77010,77000},
        {77011,77000}, {77012,77000}, {77013,77000}, {77235,77000}, {77236,77000}, {77237,77000},
        {77249,7012}, {77260,77259}, {77261,77260}, {77262,77261}, {77263,77262}, {77264,77263},
        {77665,77664}, {77666,77665}, {77667,77666}, {77668,77667}, {77669,77668},
        {77681,77669}, {77682,77681}, {77683,77682}, {77684,77683}, {77685,77684}, {77686,77685},
        {70100,7017}, {77000,7009,77671}, {77014,77137,7009}, {77100,7012}, {77101,77100},
        {77102,77110}, {77103,77116}, {77104,7012}, {77105,77128}, {77107,77128},
        {77110,77103}, {77111,77102}, {77112,77111}, {77115,7012}, {77116,77115},
        {77125,7012}, {77128,77104}, {77129,396}, {77130,77129}, {77131,77128},
        {77132,77130}, {77137,7014}, {77142,7012}, {77143,77142}, {77144,7009},
        {77148,77153}, {77160,7012}, {77163,77137}, {77195,77101}, {77202,7012},
        {77204,7009}, {77209,7012}, {77210,77209}, {77211,77210}, {77650,7012},
        {77651,7009}, {77652,77650}, {77653,77650}, {77654,77653}, {77655,77653,77654},
        {77656,77651,77204,77144}, {77657,7009}, {77658,77657}, {77659,77658},
        {77660,77659}, {77661,77660}, {77662,77661}, {77663,77662}, {77664,7017,77657},
        {77670,77675}, {77671,7014}, {77676,7013}, {77113,77248}, {77118,77249},
        {77135,77145}, {77136,77248}, {77140,77135}, {77141,77135,77140}, {77145,77146},
        {77146,77113,77136}, {77155,77113}, {77188,77699}, {77192,77146}, {77205,77146},
        {77229,77136}, {77248,77134}, {77250,77114}, {77304,77249}, {77307,77136}, {77699,396}
    };

    // Start only the side quest whose opening interaction was actually reported.
    // A region unlock alone must not flood the journal with every side quest.
    static void onInteraction(QuestManager manager, QuestContent type, int eventId) {
        if (eventId <= 0) return;
        // Four independent Act VI plot openers set global 702303 to 1, then 2
        // at their respective endings. Only accept one branch per waiting step.
        if (type == QuestContent.QUEST_CONTENT_FINISH_PLOT
                && (eventId == 702516 || eventId == 702613 || eventId == 702705 || eventId == 702913)
                && (active(manager, 702302) || active(manager, 702305)
                        || active(manager, 702309) || active(manager, 702312))) {
            for (int branch : new int[] {7025, 7026, 7027, 7029}) {
                var parent = manager.getMainQuestById(branch);
                if (parent != null && !parent.isFinished() && !parent.getActiveQuests().isEmpty()) return;
            }
            manager.startMainQuestIfUnlinked(eventId / 100);
            return;
        }
        if (eventId == 7725901 && type == QuestContent.QUEST_CONTENT_COMPLETE_TALK
                && manager.finishedStory(77241) && manager.finishedStory(7037)) {
            manager.startMainQuestIfUnlinked(77259);
            return;
        }
        for (var route : SIDE) {
            if (eventId / 100 != route[0] || !manager.canStartMainQuestIfUnlinked(route[0])) continue;
            for (int i = 1; i < route.length; i++) {
                // Schedule subquests take place during 77000, before its final talk.
                if (route[i] == 77000) {
                    if (!active(manager, 7700003) && !active(manager, 7700004)) return;
                } else if (!manager.finishedStory(route[i])) return;
            }
            var parent = GameData.getMainQuestDataMap().get(route[0]);
            var first = Arrays.stream(parent.getSubQuests())
                    .min(Comparator.comparingInt(SubQuestData::getOrder)).orElseThrow();
            var data = GameData.getQuestDataMap().get(first.getSubId());
            if (data.getFinishCond().stream().anyMatch(c -> c.getType() == type
                    && c.getParam() != null && c.getParam().length > 0 && c.getParam()[0] == eventId)) {
                manager.startMainQuestIfUnlinked(route[0]);
            }
            return;
        }
    }
}
