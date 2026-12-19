package emu.grasscutter.game.drop;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.ServerResourceFixture;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.ItemType;
import emu.grasscutter.utils.JsonUtils;
import java.util.ArrayList;
import java.util.HashMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(ServerResourceFixture.class)
class WorldBossRewardBatchTest {
    @Test
    void weeklyAndOverworldMaterialChecksAreIndependentOfGemChecks() {
        for (int i = 0; i < 100; i++) {
            int roll = i;
            var random = new java.util.Random() {
                @Override public int nextInt(int bound) { assertEquals(100, bound); return roll; }
                @Override public int nextInt(int origin, int bound) { return bound - 1; }
            };
            assertEquals(i < 75 ? 2 : 0, BossRewardPayout.materialCount(-1, true, random));
            assertEquals(i < 25 ? 3 : 0, BossRewardPayout.materialCount(9, false, random));
        }
    }

    @Test
    void baptistPaysEveryWorldLevelWhenItsRewardTablesAreMissing() {
        int[] materialsAndCurrencies = {
            101, 102, 105, 202, 105003, 113045, 104111, 104112, 104121, 104122, 104141, 104142,
            104161, 104162
        };
        int[] artifacts = {57510, 57511, 57513, 57520, 57522, 57524};
        var itemData = GameData.getItemDataMap();
        var previous = new HashMap<Integer, ItemData>();
        try {
            for (int id : materialsAndCurrencies) {
                previous.put(
                        id,
                        itemData.put(
                                id,
                                JsonUtils.decode(
                                        "{\"id\":" + id + ",\"itemType\":\"ITEM_MATERIAL\"}",
                                        ItemData.class)));
            }
            for (int id : artifacts) {
                previous.put(
                        id,
                        itemData.put(
                                id,
                                JsonUtils.decode(
                                        "{\"id\":"
                                                + id
                                                + ",\"itemType\":\"ITEM_RELIQUARY\",\"baseConvExp\":3780}",
                                        ItemData.class)));
            }
            assertFalse(GameData.getDropTableDataMap().containsKey(482001800));
            var drops = new DropSystem(null);
            for (int level = 0; level <= 9; level++) {
                int hits = 0;
                for (int trial = 0; trial < 100; trial++) {
                    var payout = drops.rollNativeBossChestDrop("\u6df1\u7f6a\u6d78\u793c\u8005", level);
                    if (payout.stream().anyMatch(item -> item.getItemId() == 113045)) hits++;
                assertTrue(payout.stream().anyMatch(item -> item.getItemId() == 105003));
                assertTrue(
                        payout.stream()
                                .noneMatch(item -> item.getItemType() == ItemType.ITEM_RELIQUARY));
                }
                assertTrue(hits > 0 && hits < 100);
            }
        } finally {
            previous.forEach((id, item) -> {
                if (item == null) itemData.remove(id);
                else itemData.put(id, item);
            });
        }
    }

    @Test
    void repeatedNativeWeaponsAreDistinctButMoraStillStacks() {
        var weapon =
                JsonUtils.decode("{\"id\": 11101, \"itemType\": \"ITEM_WEAPON\"}", ItemData.class);
        var mora =
                JsonUtils.decode("{\"id\": 202, \"itemType\": \"ITEM_VIRTUAL\"}", ItemData.class);
        var map = GameData.getItemDataMap();
        var priorWeapon = map.put(11101, weapon);
        var priorMora = map.put(202, mora);
        try {
            var batch = new ArrayList<GameItem>();
            DropSystem.appendNativeDrop(11101, 3, batch);
            DropSystem.appendNativeDrop(202, 2000, batch);
            DropSystem.appendNativeDrop(202, 1000, batch);
            assertEquals(4, batch.size());
            for (int n = 0; n < 3; n++) {
                assertEquals(11101, batch.get(n).getItemId());
                assertEquals(1, batch.get(n).getCount());
                for (int m = 0; m < n; m++) assertNotSame(batch.get(m), batch.get(n));
            }
            assertEquals(202, batch.get(3).getItemId());
            assertEquals(3000, batch.get(3).getCount());
        } finally {
            if (priorWeapon == null) map.remove(11101);
            else map.put(11101, priorWeapon);
            if (priorMora == null) map.remove(202);
            else map.put(202, priorMora);
        }
    }
}
