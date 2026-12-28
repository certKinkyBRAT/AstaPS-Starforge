package emu.grasscutter.data.excels.quest;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.*;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.game.quest.InazumaStory;
import emu.grasscutter.game.quest.FontaineQuestSupport;
import emu.grasscutter.game.quest.SumeruEncounters;
import emu.grasscutter.game.quest.SumeruStory;
import emu.grasscutter.game.quest.NatlanQuests;
import emu.grasscutter.game.quest.SnezhnayaQuests;
import emu.grasscutter.game.quest.NodKraiQuests;
import emu.grasscutter.game.quest.WitchHomework;
import emu.grasscutter.game.quest.enums.*;
import java.util.*;
import javax.annotation.*;
import lombok.*;
import lombok.experimental.FieldDefaults;

@ResourceType(name = "QuestExcelConfigData.json")
@Getter
@ToString
public class QuestData extends GameResource {
    @Getter private int subId;
    @Getter private int mainId;
    @Getter private int order;
    @Getter private long descTextMapHash;
    @Getter private String showType;

    public boolean isHidden() {
        return "QUEST_HIDDEN".equals(showType);
    }

    @Getter private boolean finishParent;
    @Getter private boolean isRewind;

    @Getter private LogicType acceptCondComb;
    @Getter private LogicType finishCondComb;
    @Getter private LogicType failCondComb;

    @Getter private List<QuestAcceptCondition> acceptCond;
    @Getter private List<QuestContentCondition> finishCond;
    @Getter private List<QuestContentCondition> failCond;
    @Getter private List<QuestExecParam> beginExec;
    @Getter private List<QuestExecParam> finishExec;
    @Getter private List<QuestExecParam> failExec;
    @Getter private Guide guide;

    @Getter private List<Integer> trialAvatarList;
    @Getter private List<ItemParamData> gainItems;

    public static String questConditionKey(
            @Nonnull Enum<?> type, int firstParam, @Nullable String paramsStr) {
        return type.name() + firstParam + (paramsStr != null ? paramsStr : "");
    }

    // ResourceLoader not happy if you remove getId() ~~
    public int getId() {
        return subId;
    }

    public void onLoad() {
        this.acceptCond = acceptCond.stream().filter(p -> p.getType() != null).toList();
        this.finishCond = finishCond.stream().filter(p -> p.getType() != null).toList();
        if (finishCond.isEmpty()) finishCond = NatlanQuests.restoreEmptyStep(this);
        // These openers have no exported finish event. Their first dialogue
        // requires the next step already active in the indicated scene.
        if ((subId == 7609001 || subId == 7611001 || subId == 7612801)
                && mainId == subId / 100 && finishCond.isEmpty()) {
            var arrival = new QuestContentCondition();
            arrival.setType(QuestContent.QUEST_CONTENT_PRESENT_AT_SPECIFIC_SCENE);
            arrival.setParam(new int[] {subId == 7612801 ? 102 : 3, 0});
            finishCond = List.of(arrival);
        }
        // Perilous Trail's travel step has no exported finish event. Its successor
        // 101901 starts the actual plot at guide_Q101901 in the underground Chasm.
        if (mainId == 1019 && subId == 101907 && finishCond.isEmpty()) {
            var arrival = new QuestContentCondition();
            arrival.setType(QuestContent.QUEST_CONTENT_PRESENT_AT_SPECIFIC_SCENE);
            arrival.setParam(new int[] {6, 0});
            finishCond = List.of(arrival);
        }
        this.failCond = failCond.stream().filter(p -> p.getType() != null).toList();

        this.beginExec = beginExec.stream().filter(p -> p.type != null).toList();
        this.finishExec = finishExec.stream().filter(p -> p.type != null).toList();
        this.failExec = failExec.stream().filter(p -> p.type != null).toList();

        if (this.acceptCondComb == null) this.acceptCondComb = LogicType.LOGIC_NONE;

        if (this.finishCondComb == null) this.finishCondComb = LogicType.LOGIC_NONE;

        if (this.failCondComb == null) this.failCondComb = LogicType.LOGIC_NONE;

        if (this.gainItems == null) this.gainItems = Collections.emptyList();

        if (this.acceptCond.size() == 1) {
            var gate = this.acceptCond.getFirst();
            int finished = QuestState.QUEST_STATE_FINISHED.getValue();
            if (gate.getType() == QuestCond.QUEST_COND_STATE_EQUAL
                    && gate.getParam() != null && gate.getParam().length == 2
                    && gate.getParam()[1] == finished) {
                int previous = gate.getParam()[0];
                int predecessor = previous == 0 ? WitchHomework.predecessor(subId) : 0;
                if (predecessor == 0 && mainId == subId / 100)
                    predecessor = InazumaStory.predecessor(subId, previous);
                if (predecessor == 0 && mainId == subId / 100)
                    predecessor = NodKraiQuests.predecessor(subId, previous);
                if (predecessor > 0) gate.setParam(new int[] {predecessor, finished});
                // The waypoint controller itself waits for all eight children.
                if (mainId == 76070 && subId == 7607004 && previous == 7607002)
                    gate.setParam(new int[] {7607002, QuestState.QUEST_STATE_UNFINISHED.getValue()});
            }
        }

        FontaineQuestSupport.repairGate(this);
        if (finishCond.isEmpty() && FontaineQuestSupport.missingTalk(mainId, subId)) {
            var talk = new QuestContentCondition();
            talk.setType(QuestContent.QUEST_CONTENT_COMPLETE_TALK);
            talk.setParam(new int[] {subId, 0});
            finishCond = List.of(talk);
        }
        // Require every investigation branch and all three dogs. The already completed
        // introduction (400621) must not count as the final clue.
        if (((subId == 400626 || subId == 7400004) && finishCond.size() == 3
                        && finishCond.stream().allMatch(c ->
                                c.getType() == QuestContent.QUEST_CONTENT_QUEST_STATE_EQUAL))
                || (subId == 400602 && finishCond.size() == 2
                        && finishCond.getFirst().getType() == QuestContent.QUEST_CONTENT_EVENTS_ITEM_STATUS)) {
            finishCondComb = LogicType.LOGIC_AND;
        }
        if (mainId >= 73090 && mainId <= 73099) finishCond = SumeruStory.collectionConditions(this);
        SumeruStory.repairGate(this);
        NatlanQuests.repairGate(this);
        // Wait for every conversation or waypoint before releasing its controller.
        if ((subId == 601803 || subId == 602024 || subId == 7600320 || subId == 7607002)
                && finishCondComb == LogicType.LOGIC_NONE && finishCond.size() > 1
                && finishCond.stream().allMatch(c -> c.getType() == QuestContent.QUEST_CONTENT_QUEST_STATE_EQUAL)) {
            finishCondComb = LogicType.LOGIC_AND;
        }
        this.addToCache();
    }

    /**
     * Keep QuestExcel actions authoritative when present, but use the per-subquest BinOutput
     * actions when the Excel export has no usable entries. Quest 35302 requires its beginExec
     * group-suite refresh to spawn the combat-training slime.
     */
    public void applyFrom(MainQuestData.SubQuestData additionalData) {
        if (additionalData.getShowType() != null) this.showType = additionalData.getShowType();
        this.isRewind = additionalData.isRewind();
        this.finishParent = additionalData.isFinishParent();
        this.beginExec = effectiveExecList(this.beginExec, additionalData.getBeginExec());
        this.finishExec = effectiveExecList(this.finishExec, additionalData.getFinishExec());
        if (mainId == subId / 100) {
            this.beginExec = InazumaStory.begin(subId, beginExec);
            this.finishExec = InazumaStory.finish(subId, finishExec);
            this.beginExec = SumeruEncounters.begin(this);
            this.finishExec = SumeruEncounters.finish(this);
        }
        if (mainId == 4005 && subId == 400503 && beginExec.isEmpty()
                && finishExec.stream().anyMatch(e -> e.getType() == QuestExec.QUEST_EXEC_REMOVE_TRIAL_AVATAR
                        && Arrays.equals(e.getParam(), new String[] {"68"}))) {
            var trial = new QuestExecParam();
            trial.setType(QuestExec.QUEST_EXEC_GRANT_TRIAL_AVATAR);
            trial.setParam(new String[] {"68"});
            beginExec = List.of(trial);
        }
        // Both 7.2 exports omit the transition from Wangshu's prop to the live Ruin Hunter.
        // Use the normal quest action so start, rewind and deferred scene loads share one path.
        if (mainId == 1003 && subId == 100314 && beginExec.isEmpty()
                && finishCond != null && finishCond.size() == 1
                && finishCond.getFirst().getType() == QuestContent.QUEST_CONTENT_CLEAR_GROUP_MONSTER
                && Arrays.equals(finishCond.getFirst().getParam(), new int[] {133104424, 0})
                && finishExec.stream().anyMatch(e ->
                        e.getType() == QuestExec.QUEST_EXEC_REFRESH_GROUP_SUITE
                                && Arrays.equals(e.getParam(), new String[] {"3", "133104424,3"}))) {
            var battle = new QuestExecParam();
            battle.setType(QuestExec.QUEST_EXEC_REFRESH_GROUP_SUITE);
            battle.setParam(new String[] {"3", "133104424,2"});
            this.beginExec = List.of(battle);
        }
        // Sea Gazer's Seelie circles in suite 1 during the introduction. Only suite 2
        // listens for the player approaching and reports the final point of the escort.
        if (mainId == 11013 && subId == 1101306 && beginExec.isEmpty()
                && finishCond != null && finishCond.size() == 1
                && finishCond.getFirst().getType() == QuestContent.QUEST_CONTENT_LUA_NOTIFY
                && "1331072041".equals(finishCond.getFirst().getParamStr())
                && finishExec.stream().anyMatch(e ->
                        e.getType() == QuestExec.QUEST_EXEC_UNREGISTER_DYNAMIC_GROUP
                                && Arrays.equals(e.getParam(), new String[] {"133107204"}))) {
            var escort = new QuestExecParam();
            escort.setType(QuestExec.QUEST_EXEC_REFRESH_GROUP_SUITE);
            escort.setParam(new String[] {"3", "133107204,2"});
            this.beginExec = List.of(escort);
        }
        this.failExec = effectiveExecList(this.failExec, additionalData.getFailExec());
        this.gainItems = effectiveGainItems(this.gainItems, additionalData.getGainItems());
        if (SnezhnayaQuests.includes(mainId)) {
            if (finishCond.isEmpty()) finishCond = recoveredConditions(additionalData.getFinishCond());
            if (failCond.isEmpty()) failCond = recoveredConditions(additionalData.getFailCond());
        }
        this.finishCondComb =
                effectiveConditionCombinator(
                        this.finishCondComb, additionalData.getFinishCondComb(), this.finishCond);
        this.failCondComb =
                effectiveConditionCombinator(
                        this.failCondComb, additionalData.getFailCondComb(), this.failCond);

        // Reviewed BinOutput prerequisites govern 35101 and the 36301 chapter gate.
        // A flattened quest-0 placeholder must not start the chapter before hilltop 35202.
        var corrected =
                selectNativePrologueAcceptConditions(
                        this.mainId, this.acceptCond, additionalData.getAcceptCond());
        if (!sameAcceptConditions(this.acceptCond, corrected)) {
            removeFromAcceptCache();
            this.acceptCond = corrected;
            addToCache();
        }
        if ((this.mainId == 351 || this.mainId == 363)
                && additionalData.getAcceptCondComb() != null) {
            this.acceptCondComb = additionalData.getAcceptCondComb();
        }

        // Keep this data-only merge free of Grasscutter bootstrap side effects:
        // resource-level diagnostics are emitted by ResourceLoader after loading.
    }

    /**
     * When a flattened QuestExcel row omits an explicit multi-objective combinator, recover it from
     * BinOutput. Preserve any meaningful Excel rule and do not apply an absent source or a
     * multi-condition rule to a single predicate.
     */
    static LogicType effectiveConditionCombinator(
            LogicType excel, LogicType bin, List<QuestContentCondition> conditions) {
        if (conditions == null
                || conditions.size() <= 1
                || (excel != null && excel != LogicType.LOGIC_NONE)
                || bin == null
                || bin == LogicType.LOGIC_NONE) {
            return excel;
        }
        return bin;
    }

    private static List<QuestContentCondition> recoveredConditions(List<QuestContentCondition> source) {
        // Never drop just one predicate of a multi-part objective.
        if (source == null || source.stream().anyMatch(c -> c == null || c.getType() == null
                || c.getParam() == null || c.getParam().length == 0)) return List.of();
        return List.copyOf(source);
    }

    public void detachRecoveryStep() {
        if (!SnezhnayaQuests.includes(mainId) || acceptCond == null || acceptCond.size() != 1) return;
        var gate = acceptCond.getFirst();
        var params = gate.getParam();
        if (gate.getType() == QuestCond.QUEST_COND_STATE_EQUAL && params != null && params.length >= 2
                && params[1] == QuestState.QUEST_STATE_FINISHED.getValue()
                && params[0] / 100 == mainId) removeFromAcceptCache();
    }

    public void replaceFinishedGate(int expected, int predecessor) {
        if (acceptCond == null || acceptCond.size() != 1 || predecessor <= 0
                || predecessor == subId || expected == predecessor) return;
        var gate = acceptCond.getFirst();
        var params = gate.getParam();
        if (gate.getType() != QuestCond.QUEST_COND_STATE_EQUAL || params == null
                || params.length < 2 || params[0] != expected
                || params[1] != QuestState.QUEST_STATE_FINISHED.getValue()) return;
        removeFromAcceptCache();
        params[0] = predecessor;
        addToCache();
    }

    static List<QuestExecParam> effectiveExecList(
            List<QuestExecParam> excel, List<QuestExecParam> bin) {
        var validExcel = validExecs(excel);
        return validExcel.isEmpty() ? validExecs(bin) : validExcel;
    }

    /**
     * Preserve explicit QuestExcel rewards; recover converter-dropped rewards from materialized
     * BinOutput when the flattened row contains none. E.g. native 35402 grants item 1021 on
     * completing Amber's introductory talk.
     */
    static List<ItemParamData> effectiveGainItems(
            List<ItemParamData> excel, List<ItemParamData> bin) {
        var validExcel = validGainItems(excel);
        return validExcel.isEmpty() ? validGainItems(bin) : validExcel;
    }

    private static List<ItemParamData> validGainItems(List<ItemParamData> items) {
        if (items == null || items.isEmpty()) return Collections.emptyList();
        return items.stream()
                .filter(Objects::nonNull)
                .filter(item -> item.getId() > 0 && item.getCount() > 0)
                .toList();
    }

    private static List<QuestExecParam> validExecs(List<QuestExecParam> execs) {
        if (execs == null || execs.isEmpty()) return Collections.emptyList();
        return execs.stream()
                .filter(Objects::nonNull)
                .filter(exec -> exec.getType() != null)
                .toList();
    }

    /** Use reviewed 351/363 BinOutput prerequisites for the hilltop 35202 -> 36301 gate. */
    static List<QuestAcceptCondition> selectNativePrologueAcceptConditions(
            int mainId, List<QuestAcceptCondition> excel, List<QuestAcceptCondition> nativeValues) {
        if ((mainId != 351 && mainId != 363) || nativeValues == null || nativeValues.isEmpty())
            return excel;
        var validNative =
                nativeValues.stream()
                        .filter(Objects::nonNull)
                        .filter(c ->
                                c.getType() != null
                                        && c.getParam() != null
                                        && c.getParam().length > 0)
                        .toList();
        return validNative.isEmpty() ? excel : validNative;
    }

    static boolean sameAcceptConditions(
            List<QuestAcceptCondition> a, List<QuestAcceptCondition> b) {
        if (a == b) return true;
        if (a == null || b == null || a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            var left = a.get(i);
            var right = b.get(i);
            if (left == null || right == null) return false;
            if (left.getType() != right.getType()
                    || !Arrays.equals(left.getParam(), right.getParam())
                    || !Objects.equals(left.getParamStr(), right.getParamStr())) return false;
        }
        return true;
    }

    /** Invalidate old QuestExcel condition index entries before installing BinOutput keys. */
    private void removeFromAcceptCache() {
        if (this.acceptCond == null) return;
        var keys = new HashSet<String>();
        if (this.acceptCond.isEmpty()) {
            keys.add(questConditionKey(QuestCond.QUEST_COND_NONE, 0, null));
        } else {
            for (var cond : this.acceptCond) {
                if (cond != null
                        && cond.getType() != null
                        && cond.getParam() != null
                        && cond.getParam().length > 0) {
                    keys.add(cond.asKey());
                }
            }
        }
        for (var key : keys) {
            var quests = GameData.getBeginCondQuestMap().get(key);
            if (quests != null) {
                quests.remove(this);
                if (quests.isEmpty()) GameData.getBeginCondQuestMap().remove(key);
            }
        }
    }

    private void addToCache() {
        // This discarded Nicole test step follows the actual quest ending in the export.
        if (this.subId == 7615904) return;
        if (this.acceptCond == null) {
            Grasscutter.getLogger().warn("missing AcceptConditions for quest {}", getSubId());
            return;
        }

        var cacheMap = GameData.getBeginCondQuestMap();
        if (getAcceptCond().isEmpty()) {
            var list =
                    cacheMap.computeIfAbsent(
                            QuestData.questConditionKey(QuestCond.QUEST_COND_NONE, 0, null),
                            e -> new ArrayList<>());
            list.add(this);
        } else {
            this.getAcceptCond()
                    .forEach(questCondition -> {
                        if (questCondition.getType() == null) {
                            Grasscutter.getLogger()
                                    .warn("null accept type for quest {}", getSubId());
                            return;
                        }

                        var key = questCondition.asKey();
                        var list = cacheMap.computeIfAbsent(key, e -> new ArrayList<>());
                        list.add(this);
                    });
        }
    }

    @Data
    @FieldDefaults(level = AccessLevel.PRIVATE)
    public static class QuestExecParam {
        @SerializedName(
                value = "_type",
                alternate = {"type"})
        QuestExec type;

        @SerializedName(
                value = "_param",
                alternate = {"param"})
        String[] param;

        @SerializedName(
                value = "_count",
                alternate = {"count"})
        String count;
    }

    public static class QuestAcceptCondition extends QuestCondition<QuestCond> {}

    public static class QuestContentCondition extends QuestCondition<QuestContent> {}

    @Data
    public static class QuestCondition<TYPE extends Enum<?> & QuestTrigger> {
        @SerializedName(
                value = "_type",
                alternate = {"type"})
        private TYPE type;

        @SerializedName(
                value = "_param",
                alternate = {"param"})
        private int[] param;

        @SerializedName(
                value = "_param_str",
                alternate = {"param_str"})
        private String paramStr = "";

        @SerializedName(
                value = "_count",
                alternate = {"count"})
        private int count;

        public String asKey() {
            return questConditionKey(getType(), getParam()[0], getParamStr());
        }
    }

    @Data
    public static class Guide {
        private String type;
        private List<String> param;
        private int guideScene;
    }
}
