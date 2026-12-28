package emu.grasscutter.game.quest;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.RewardData;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.utils.JsonUtils;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Run in a separate JVM against an unpacked 7.3 Resource tree. No server or database required. */
public final class SnezhnayaQuestAudit {
    private static Path resources;

    private static <T> T table(String name, Class<T> type) throws Exception {
        return JsonUtils.decode(Files.readString(resources.resolve(
                "ExcelBinOutput/" + name + "ExcelConfigData.json")), type);
    }

    public static void main(String[] args) throws Exception {
        resources = Path.of(args[0]);
        var items = new HashSet<Integer>();
        for (String name : List.of("Material", "Weapon", "HomeWorldFurniture", "TpsWeapon", "Reliquary"))
            for (var item : table(name, ItemData[].class))
                if (item.getItemType() != null) items.add(item.getId());
        for (var row : table("Reward", RewardData[].class)) {
            row.onLoad();
            GameData.getRewardDataMap().put(row.getId(), row);
        }

        int recovered = 0, steps = 0, rewarded = 0, fates = 0, payouts = 0, parents = 0, linked = 0;
        var ids = new TreeSet<Integer>();
        for (var data : table("Quest", QuestData[].class)) {
            if (!SnezhnayaQuests.includes(data.getMainId())) continue;
            data.onLoad();
            if (data.getFinishCond().isEmpty()) recovered++;
            ids.add(data.getMainId());
            GameData.getQuestDataMap().put(data.getId(), data);
            steps++;
        }

        for (int id : ids) {
            var parent = JsonUtils.decode(Files.readString(resources.resolve(
                    "BinOutput/Quest/" + id + ".json")), MainQuestData.class);
            parent.onLoad();
            GameData.getMainQuestDataMap().put(id, parent);
            if (parent.getRewardIdList() != null) {
                for (int reward : parent.getRewardIdList()) {
                    if (reward == 0) continue;
                    var row = GameData.getRewardDataMap().get(reward);
                    if (row == null || row.getAllRewardItems().isEmpty()) throw new AssertionError(reward);
                    for (var item : row.getAllRewardItems()) {
                        if (!items.contains(item.getId()) || QuestRewardAmounts.count(parent, item) <= 0)
                            throw new AssertionError("Invalid item " + item.getId() + " in " + reward);
                        payouts++;
                    }
                    rewarded++;
                }
            }
            fates += QuestFateRewards.count(id);
            var ordered = Arrays.stream(parent.getSubQuests())
                    .sorted(Comparator.comparingInt(MainQuestData.SubQuestData::getOrder)).toList();
            // Test the acceptance index from the opener to a parent-ending step.
            // This models the delivery of each required objective, not the client event source.
            var reachable = new HashSet<Integer>();
            reachable.add(id == 7011 ? 701101 : ordered.getFirst().getSubId());
            boolean terminal = false, reached = false;
            for (var step : ordered) {
                var data = GameData.getQuestDataMap().get(step.getSubId());
                if (data == null || data.getFinishCond().isEmpty())
                    throw new AssertionError("Missing condition " + step.getSubId());
                var gate = data.getAcceptCond().getFirst();
                var indexed = GameData.getBeginCondQuestMap().get(gate.asKey());
                if (reachable.contains(gate.getParam()[0]) && indexed != null && indexed.contains(data))
                    reachable.add(data.getSubId());
                if (data.isFinishParent()) {
                    terminal = true;
                    if (reachable.contains(data.getSubId())) reached = true;
                }
            }
            if (terminal) {
                parents++;
                if (reached) linked++;
                else System.err.println("Disconnected ending " + id);
            }
        }
        var monsters = new HashSet<Integer>();
        for (var monster : table("Monster", MonsterData[].class))
            if (monster.getBaseHp() > 0) monsters.add(monster.getId());
        int fights = 0;
        for (var objective : SnezhnayaEncounters.OBJECTIVES) {
            var step = GameData.getQuestDataMap().get(objective.questId());
            if (!WitchHomeworkEncounters.matchesObjectives(step, objective))
                throw new AssertionError("Signal mismatch " + objective.questId());
            for (var round : objective.rounds()) {
                if (!monsters.containsAll(round.enemies())) throw new AssertionError(objective.questId());
                if (!round.enemies().isEmpty()) fights++;
            }
        }
        System.out.printf("steps=%d recovered=%d linked=%d/%d rewards=%d items=%d fates=%d fights=%d%n",
                steps, recovered, linked, parents, rewarded, payouts, fates, fights);
        if (steps != 2692 || linked != parents || rewarded != 181 || fates != 120 || fights != 20)
            throw new AssertionError("Review changes against the 7.3 baseline");
    }
}
