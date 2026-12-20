package emu.grasscutter.game.dailytask;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.DailyTaskLevelData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.RewardPreviewData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryAddResult;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.utils.GameDay;
import emu.grasscutter.utils.Utils;
import java.util.Collection;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
final class DailyTaskScorePreviewTest {
    private static final Gson GSON = new Gson();

    @Test
    void rankChangeDuringThePayoutKeepsItsOriginalPreviewAcrossReload() {
        var levels = GameData.getDailyTaskLevelDataMap();
        var previews = GameData.getRewardPreviewDataMap();
        var items = GameData.getItemDataMap();
        var oldLowLevel = levels.put(3, level(3, 11, 15, 2003));
        var oldHighLevel = levels.put(4, level(4, 16, 20, 2004));
        var oldLowPreview = previews.put(2003, preview(2003, 5575));
        var oldHighPreview = previews.put(2004, preview(2004, 6425));
        var oldExp = items.put(102, GSON.fromJson("{id:102,itemType:ITEM_VIRTUAL}", ItemData.class));
        var oldMora =
                items.put(202, GSON.fromJson("{id:202,itemType:ITEM_VIRTUAL}", ItemData.class));
        var oldPrimogem =
                items.put(201, GSON.fromJson("{id:201,itemType:ITEM_VIRTUAL}", ItemData.class));
        var oldElixir = items.put(
                105005, GSON.fromJson("{id:105005,itemType:ITEM_MATERIAL,stackLimit:99999}", ItemData.class));
        try {
            var player = new RecordingPlayer();
            int date = GameDay.dateKey(Utils.getCurrentSeconds());
            var manager =
                    GSON.fromJson(
                            """
                            {"lastGenerationDate":%d,"dailyTasks":[
                              {"taskId":10102,"finished":true},{"taskId":10103,"finished":true},
                              {"taskId":10104,"finished":true},{"taskId":10105,"finished":true}]}
                            """
                                    .formatted(date),
                            RecordingManager.class);
            manager.setPlayer(player);
            assertEquals(2003, manager.getScoreRewardId());
            assertEquals(500, manager.getScoreRewardItems().get(2).getCount());
            assertTrue(manager.claimScoreReward());
            assertEquals(500, player.adventureExpPaid);
            assertEquals(16, player.getLevel());
            assertEquals(5575, player.moraPaid);
            assertEquals(1_000, player.primogemsPaid);
            assertEquals(0, player.elixirsPaid);
            assertEquals(2003, manager.getScoreRewardId());
            assertEquals(5575, manager.getScoreRewardItems().getFirst().getCount());
            assertEquals(1_000, manager.getScoreRewardItems().get(1).getCount());
            assertEquals(3, manager.getScoreRewardItems().size());
            assertEquals(102, manager.getScoreRewardItems().getLast().getId());
            assertEquals(500, previews.get(2003).getPreviewItems()[2].getCount());
            assertEquals(8_000, previews.get(2003).getPreviewItems()[1].getCount());
            assertFalse(manager.claimScoreReward());
            assertEquals(500, player.adventureExpPaid);
            assertEquals(0, player.elixirsPaid);

            var saved = GSON.toJsonTree(manager).getAsJsonObject();
            var reloaded = GSON.fromJson(saved, RecordingManager.class);
            reloaded.setPlayer(player);
            assertEquals(2003, reloaded.getScoreRewardId());
            assertEquals(5575, reloaded.getScoreRewardItems().getFirst().getCount());
            assertEquals(3, reloaded.getScoreRewardItems().size());
            assertEquals(500, reloaded.getScoreRewardItems().getLast().getCount());

            saved.addProperty("claimedScoreRewardIncludesElixir", true);
            var legacy = GSON.fromJson(saved, RecordingManager.class);
            legacy.setPlayer(player);
            assertTrue(legacy.isScoreRewardTaken());
            assertTrue(legacy.getScoreRewardItems().stream().noneMatch(item -> item.getId() == 105005));
        } finally {
            restore(levels, 3, oldLowLevel);
            restore(levels, 4, oldHighLevel);
            restore(previews, 2003, oldLowPreview);
            restore(previews, 2004, oldHighPreview);
            restore(items, 202, oldMora);
            restore(items, 102, oldExp);
            restore(items, 201, oldPrimogem);
            restore(items, 105005, oldElixir);
        }
    }

    private static DailyTaskLevelData level(int id, int low, int high, int previewId) {
        return GSON.fromJson(
                "{ID:%d,minPlayerLevel:%d,maxPlayerLevel:%d,scorePreviewRewardId:%d}"
                        .formatted(id, low, high, previewId),
                DailyTaskLevelData.class);
    }

    private static RewardPreviewData preview(int id, int mora) {
        return GSON.fromJson(
                "{id:%d,previewItemsArray:[{id:202,count:%d},{id:201,count:8000},{id:102,count:500},{id:105005,count:1}]}"
                        .formatted(id, mora),
                RewardPreviewData.class);
    }

    private static <T> void restore(Map<Integer, T> map, int id, T previous) {
        if (previous == null) map.remove(id);
        else map.put(id, previous);
    }

    private static final class RecordingManager extends DailyTaskManager {
        @Override
        public void save() {}
    }

    private static final class RecordingPlayer extends Player {
        int rank = 15;
        int moraPaid;
        int primogemsPaid;
        int adventureExpPaid;
        int elixirsPaid;
        private final Inventory inventory =
                new Inventory(this) {
                    @Override
                    public void addItemParamDatas(
                            Collection<ItemParamData> items, ActionReason reason) {
                        recordPayout(items.stream().mapToInt(ItemParamData::getCount).sum());
                    }

                    @Override
                    public InventoryAddResult addItems(
                            Collection<GameItem> items, ActionReason reason) {
                        for (var item : items) {
                            if (item.getItemId() == 202) recordPayout(item.getCount());
                            if (item.getItemId() == 201) primogemsPaid += item.getCount();
                            if (item.getItemId() == 102) adventureExpPaid += item.getCount();
                            if (item.getItemId() == 105005) elixirsPaid += item.getCount();
                        }
                        return new InventoryAddResult(
                                items.stream()
                                        .map(item ->
                                                new InventoryAddResult.Entry(
                                                        item.getItemId(),
                                                        item.getCount(),
                                                        item.getCount(),
                                                        InventoryAddResult.Status.ADDED))
                                        .toList());
                    }
                };

        private void recordPayout(int mora) {
            moraPaid += mora;
            // The same native preview also grants Adventure EXP, which can raise AR here.
            rank = 16;
        }

        @Override
        public int getLevel() {
            return rank;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public void save() {}
    }
}
