package emu.grasscutter.game.entity.gadget;

import static com.mongodb.client.model.Filters.*;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.command.CommandHandler;
import emu.grasscutter.database.DatabaseManager;
import emu.grasscutter.database.RewardGrantJournal;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

public final class CrimsonAgates {
    private static final int AGATE = 107010;
    private static final int PERIOD = 910420, KILLS = 910421;

    private CrimsonAgates() {}

    // Only completed receipts for the 30 authored essence chests qualify for repair.
    private static final List<String> CHESTS =
            List.of(
                    "chest.3.133008024.24002",
                    "chest.3.133008032.32002",
                    "chest.3.133008034.34009",
                    "chest.3.133008035.35002",
                    "chest.3.133008040.40002",
                    "chest.3.133008042.42002",
                    "chest.3.133008064.64010",
                    "chest.3.133008082.82003",
                    "chest.3.133008133.133002",
                    "chest.3.133008135.135003",
                    "chest.3.133008155.155001",
                    "chest.3.133008163.163011",
                    "chest.3.133008228.228004",
                    "chest.3.133008230.230002",
                    "chest.3.133008271.271003",
                    "chest.3.133008273.273002",
                    "chest.3.133008308.308002",
                    "chest.3.133008320.320003",
                    "chest.3.133008322.322004",
                    "chest.3.133008345.345003",
                    "chest.3.133008365.365005",
                    "chest.3.133008379.379008",
                    "chest.3.133008380.380011",
                    "chest.3.133008398.398003",
                    "chest.3.133008399.399001",
                    "chest.3.133008479.479003",
                    "chest.3.133008523.523003",
                    "chest.3.133008565.565001",
                    "chest.3.133008567.567001",
                    "chest.3.133008624.624001");

    public static void restoreMissing(Player player) {
        try {
            var receipts = DatabaseManager.getGameDatabase().getCollection("reward_grant_receipts");
            var journal = new RewardGrantJournal();
            for (var row :
                    receipts.find(
                            and(
                                    eq("uid", player.getUid()),
                                    eq("source", "WORLD_CHEST"),
                                    eq("stage", "COMPLETED"),
                                    in("operationId", CHESTS),
                                    exists("rewards.0"),
                                    ne("rewards.itemId", AGATE)))) {
                var key =
                        new RewardGrantJournal.Key(
                                RewardGrantJournal.Source.WORLD_CHEST,
                                player.getUid(),
                                "agate." + row.getString("operationId"));
                if (journal.completed(key)) continue;
                var result =
                        player.getInventory()
                                .addItems(
                                        List.of(new GameItem(AGATE, 1)),
                                        ActionReason.OpenChest,
                                        InventoryAddPolicy.ALL_OR_NOTHING,
                                        () ->
                                                journal.prepare(
                                                        key,
                                                        List.of(
                                                                new RewardGrantJournal.Reward(
                                                                        AGATE, 1, 1))),
                                        () -> journal.confirm(key));
                if (result.allAccepted()) journal.complete(key);
            }
        } catch (RuntimeException error) {
            Grasscutter.getLogger()
                    .warn("Could not reconcile agate chests for {}", player.getUid(), error);
        }
    }

    static int period(LocalDate day) {
        var monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return (int) monday.toEpochDay() + (day.getDayOfWeek().getValue() >= 5 ? 4 : 0);
    }

    // Local combat equivalent of Crimson Wish. Only authored Dragonspine kills count.
    public static void onKill(EntityMonster monster) {
        if (monster.getGroupId() / 1000 != 133008
                || monster.getConfigId() <= 0
                || monster.getScene().getId() != 3) return;
        var player = monster.getScene().getHost();
        int level = OfferingHelper.getLevel(player, 1);
        if (level < 8 || level >= 12) return;
        var vars = player.getQuestGlobalVariables();
        int period = period(LocalDateTime.now().minusHours(4).toLocalDate());
        synchronized (vars) {
            int kills = vars.getOrDefault(PERIOD, 0) == period ? vars.getOrDefault(KILLS, 0) : 0;
            if (kills >= 20) return;
            if ((kills + 1) % 4 == 0) {
                if (!player.getInventory().addItem(AGATE, 1, ActionReason.RoutineHost)) return;
                CommandHandler.sendMessage(
                        player, "Crimson Wish  " + ((kills + 1) / 4) + "/5  •  +1 Crimson Agate");
            }
            vars.put(PERIOD, period);
            vars.put(KILLS, kills + 1);
            player.save();
        }
    }
}
