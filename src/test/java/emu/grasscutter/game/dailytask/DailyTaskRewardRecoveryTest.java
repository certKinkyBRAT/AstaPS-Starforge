package emu.grasscutter.game.dailytask;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.RewardPreviewData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.inventory.InventoryAddResult;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.packet.BasePacket;
import java.util.Collection;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class DailyTaskRewardRecoveryTest {
    private static final int TODAY = 20261129;
    private static final int MATERIAL = 991901;
    private static final int PREVIEW = 991902;
    private static final Gson GSON = new Gson();

    @Test
    void blockedIndividualRewardsSurviveRelogAndArePaidOnceEach() {
        var item =
                GSON.fromJson(
                        "{id:991901,itemType:ITEM_MATERIAL,materialType:MATERIAL_EXCHANGE}",
                        ItemData.class);
        var reward =
                GSON.fromJson(
                        "{id:991902,previewItemsArray:[{id:991901,count:2},{id:201,count:3000},{id:102,count:175},{id:105006,count:1}]}",
                        RewardPreviewData.class);
        var oldItem = GameData.getItemDataMap().put(MATERIAL, item);
        var oldExp = GameData.getItemDataMap().put(
                102, GSON.fromJson("{id:102,itemType:ITEM_VIRTUAL}", ItemData.class));
        var oldPrimogem = GameData.getItemDataMap().put(
                201, GSON.fromJson("{id:201,itemType:ITEM_VIRTUAL}", ItemData.class));
        var oldDust = GameData.getItemDataMap().put(
                105006, GSON.fromJson("{id:105006,itemType:ITEM_MATERIAL,stackLimit:99999}", ItemData.class));
        var oldReward = GameData.getRewardPreviewDataMap().put(PREVIEW, reward);
        try {
            var player = new RewardPlayer();
            var manager =
                    attach(
                            player,
                            """
                            {"lastGenerationDate":20261129,"dailyTasks":[
                              {"taskId":10102,"finishProgress":8,"rewardId":991902},
                              {"taskId":10103,"finishProgress":6,"rewardId":991902}
                            ]}
                            """);

            assertTrue(manager.finishDailyTask(10102));
            assertTrue(manager.finishDailyTask(10103));
            assertFalse(manager.finishDailyTask(10102));
            assertEquals(2, manager.getFinishedCount());
            assertEquals(List.of(PREVIEW, PREVIEW), manager.getPendingTaskRewards());
            assertEquals(0, player.inventory.delivered);

            var reloaded = attach(player, GSON.toJson(manager));
            reloaded.onPlayerLogin();
            assertEquals(List.of(PREVIEW, PREVIEW), reloaded.getPendingTaskRewards());
            player.inventory.accept = true;
            reloaded.onPlayerLogin();
            assertTrue(reloaded.getPendingTaskRewards().isEmpty());
            reloaded.onPlayerLogin();
            assertEquals(4, player.inventory.delivered);
            assertEquals(1_000, player.inventory.primogems);
            assertEquals(350, player.inventory.adventureExp);
            assertEquals(0, player.inventory.dust);
        } finally {
            if (oldExp == null) GameData.getItemDataMap().remove(102);
            else GameData.getItemDataMap().put(102, oldExp);
            if (oldItem == null) GameData.getItemDataMap().remove(MATERIAL);
            else GameData.getItemDataMap().put(MATERIAL, oldItem);
            if (oldPrimogem == null) GameData.getItemDataMap().remove(201);
            else GameData.getItemDataMap().put(201, oldPrimogem);
            if (oldDust == null) GameData.getItemDataMap().remove(105006);
            else GameData.getItemDataMap().put(105006, oldDust);
            if (oldReward == null) GameData.getRewardPreviewDataMap().remove(PREVIEW);
            else GameData.getRewardPreviewDataMap().put(PREVIEW, oldReward);
        }
    }

    private static RecordingManager attach(RewardPlayer player, String saved) {
        var manager = GSON.fromJson(saved, RecordingManager.class);
        manager.setPlayer(player);
        player.manager = manager;
        return manager;
    }

    private static final class RecordingManager extends DailyTaskManager {
        @Override
        int getCurrentDateKey() {
            return TODAY;
        }

        @Override
        public void save() {}
    }

    private static final class RewardPlayer extends Player {
        private RecordingManager manager;
        private final RewardInventory inventory = new RewardInventory(this);

        @Override
        public DailyTaskManager getDailyTaskManager() {
            return manager;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        @Override
        public int getLevel() {
            return 12;
        }

        @Override
        public void sendPacket(BasePacket packet) {}

        @Override
        public void save() {}
    }

    private static final class RewardInventory extends Inventory {
        private boolean accept;
        private int delivered;
        private int primogems;
        private int adventureExp;
        private int dust;

        private RewardInventory(Player player) {
            super(player);
        }

        @Override
        public InventoryAddResult addItems(Collection<GameItem> items, ActionReason reason) {
            assertEquals(ActionReason.DailyTaskHost, reason);
            if (!accept)
                return InventoryAddResult.rejected(items, InventoryAddResult.Status.CAPACITY_FULL);
            for (var item : items) {
                if (item.getItemId() == MATERIAL) delivered += item.getCount();
                if (item.getItemId() == 201) primogems += item.getCount();
                if (item.getItemId() == 102) adventureExp += item.getCount();
                if (item.getItemId() == 105006) dust += item.getCount();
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
    }
}
