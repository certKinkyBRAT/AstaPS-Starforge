package emu.grasscutter.game.entity.gadget;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.game.entity.gadget.chest.WorldChestLootHelper;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

final class CrimsonAgatesTest {
    @Test
    void onlyEssenceChestsInTeyvat() {
        for (int id = 70211145; id <= 70211147; id++)
            assertTrue(WorldChestLootHelper.isAgateChest(3, id));
        assertFalse(WorldChestLootHelper.isAgateChest(3, 70211149));
        assertFalse(WorldChestLootHelper.isAgateChest(3, 70211131));
        assertFalse(WorldChestLootHelper.isAgateChest(100, 70211145));
    }

    @Test
    void scalingExactlyOnce() {
        for (int[] row :
                new int[][] {
                    {1, 224, 1, 10},
                    {2, 224, 1, 10},
                    {3, 104003, 5, 15},
                    {5, 224, 2, 20},
                    {6, 223, 2, 20},
                    {7, 104003, 5, 15},
                    {11, 104319, 1, 2},
                    {12, 140006, 1, 1},
                    {2, 202, 50000, 50000}
                }) {
            var input = List.of(new ItemParamData(row[1], row[2]));
            var once = OfferingHelper.scaleRewards(1, row[0], input);
            assertEquals(row[3], once.getFirst().getCount());
            assertEquals(
                    row[3], OfferingHelper.scaleRewards(1, row[0], once).getFirst().getCount());
            assertEquals(
                    row[2], OfferingHelper.scaleRewards(2, row[0], input).getFirst().getCount());
        }
    }

    @Test
    void wishResetsOnlyMondaysAndFridays() {
        var monday = LocalDate.of(2026, 12, 14);
        int start = CrimsonAgates.period(monday);
        for (int i = 0; i <= 7; i++)
            assertEquals(
                    start + (i < 4 ? 0 : i < 7 ? 4 : 7), CrimsonAgates.period(monday.plusDays(i)));
    }
}
