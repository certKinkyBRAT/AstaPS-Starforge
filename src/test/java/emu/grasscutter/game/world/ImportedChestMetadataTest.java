package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.reward.RewardAreaResolver;
import emu.grasscutter.game.reward.RewardContext;
import org.junit.jupiter.api.Test;

class ImportedChestMetadataTest {
    @Test
    void importedChestsHaveARewardLevelAndRegion() {
        String[] regions = {"fontaine", "natlan", "nodkrai", "snezhnaya"};
        for (int i = 0; i < regions.length; i++) {
            var meta =
                    NodKraiExploreSpawnHelper.importedChestMeta(
                            70211111, 12345, "chest_exquisite", regions[i]);
            assertEquals("normal", meta.chestType);
            assertEquals("exquisite", meta.chestGrade);
            assertEquals(1, meta.level);
            var context = new RewardContext(3, 0, meta.rewardRegion);
            assertEquals(i + 5, RewardAreaResolver.resolve(context).cityId());
            assertTrue(meta.isOneoff);
        }
    }

    @Test
    void moraBoxesUseNativeDropsAcrossImportedRegions() {
        String[] regions = {"fontaine", "natlan", "nodkrai", "snezhnaya"};
        int[] drops = {8100400, 8100500, 8100000, 8100600};
        for (int i = 0; i < regions.length; i++) {
            var meta =
                    NodKraiExploreSpawnHelper.importedChestMeta(
                            70211101, 12345, "chest_mora", regions[i]);
            assertEquals("mora", meta.chestType);
            assertNull(meta.chestGrade);
            assertEquals(drops[i], meta.chest_drop_id);
        }
    }
}
