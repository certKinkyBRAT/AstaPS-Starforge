package emu.grasscutter.game.tower;

import static org.junit.jupiter.api.Assertions.*;

import com.mongodb.client.MongoClients;
import dev.morphia.Morphia;
import dev.morphia.mapping.MapperOptions;
import emu.grasscutter.database.MorphiaDocuments;
import emu.grasscutter.game.player.Player;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.junit.jupiter.api.Test;

final class TowerPersistenceTest {
    @Test
    @SuppressWarnings("removal")
    void playerCodecLoadsLegacyProgressAndRoundTripsOrderedProgress() {
        // BSON only. A self-reference here breaks player login even with no Abyss save.
        try (var client = MongoClients.create("mongodb://127.0.0.1:1")) {
            var store =
                    Morphia.createDatastore(
                            client,
                            "test",
                            MapperOptions.builder().storeEmpties(true).storeNulls(false).build());
            store.getMapper().map(TowerData.class, TowerProgress.class, TowerLevelRecord.class, Player.class);
            assertNotNull(store.getCodecRegistry().get(Player.class));

            var legacy = new Document("lastScheduleId", 85).append("currentFloorId", 901);
            var data = MorphiaDocuments.fromDocument(store, TowerData.class, legacy);
            assertNull(data.orderedProgress);
            data.orderedProgress = new TowerProgress();
            data.orderedProgress.lastScheduleId = 99;
            data.orderedProgress.cycleStartMillis = 123456789L;
            data.orderedProgress.abyssTeamGuids = List.of(List.of(123L, 456L));
            data.orderedProgress.recordMap = Map.of(1101, new TowerLevelRecord(1101).setLevelStars(1, 3));

            var saved = MorphiaDocuments.toDocument(store, data);
            assertEquals(901, saved.getInteger("currentFloorId"));
            var restored = MorphiaDocuments.fromDocument(store, TowerData.class, saved);
            assertEquals(85, restored.lastScheduleId);
            assertEquals(99, restored.orderedProgress.lastScheduleId);
            assertEquals(123456789L, restored.orderedProgress.cycleStartMillis);
            assertEquals(data.orderedProgress.abyssTeamGuids, restored.orderedProgress.abyssTeamGuids);
            assertEquals(3, restored.orderedProgress.recordMap.get(1101).getStarCount());
        }
    }
}
