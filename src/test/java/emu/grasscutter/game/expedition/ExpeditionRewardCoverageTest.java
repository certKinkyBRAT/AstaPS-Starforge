package emu.grasscutter.game.expedition;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.utils.JsonUtils;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ExpeditionRewardCoverageTest {
    @Test
    void regionalMaterialSpotsWithoutNativeDropsCoverEveryDuration() throws Exception {
        // In 7.2 only the Mora spot in each of these regions has native drop tables.
        var nativeSpots = Set.of(506, 603, 703, 803);
        var missing = new HashSet<Integer>();
        for (int id : ExpeditionHelper.allOpenExpeditionIds()) {
            if (id >= 501 && id <= 806 && !nativeSpots.contains(id)) missing.add(id);
        }
        assertEquals(20, missing.size());

        try (var stream = getClass().getResourceAsStream("/defaults/data/ExpeditionReward.json")) {
            assertNotNull(stream);
            var reader = new InputStreamReader(stream, StandardCharsets.UTF_8);
            for (var spot : JsonUtils.loadToList(reader, ExpeditionRewardInfo.class)) {
                int id = spot.getExpId();
                if (id < 501 || id > 806) continue;
                assertTrue(missing.remove(id), "Duplicate or unexpected override for " + id);
                var hours = new HashSet<Integer>();
                for (var tier : spot.getExpeditionRewardDataList()) {
                    assertTrue(hours.add(tier.getHourTime()), "Duplicate duration for " + id);
                    assertFalse(tier.getExpeditionRewardData().isEmpty(), "Empty payout for " + id);
                    for (var item : tier.getExpeditionRewardData()) {
                        assertTrue(item.getItemId() > 0 && item.getMinCount() > 0);
                        assertTrue(item.getMaxCount() >= item.getMinCount());
                    }
                }
                assertEquals(Set.of(4, 8, 12, 20), hours, "Durations for " + id);
            }
        }
        assertTrue(missing.isEmpty(), "Missing expedition payouts for " + missing);
    }
}
