package emu.grasscutter.game.combine;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.GameDepot;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.reliquary.ReliquaryAffixData;
import emu.grasscutter.game.inventory.GameItem;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;

@ResourceLock("GameData")
final class StrongboxRewardsTest {
    @Test
    @SuppressWarnings("unchecked")
    void threeLineBasesGetFourMaxRollsAndEachOutputRollsBothBonuses() throws Exception {
        var gson = new Gson();
        var items = GameData.getItemDataMap();
        var affixes = GameData.getReliquaryAffixDataMap();
        var field = GameDepot.class.getDeclaredField("relicAffixDepot");
        field.setAccessible(true);
        var depots = (Int2ObjectMap<List<ReliquaryAffixData>>) field.get(null);
        var pool = new ArrayList<ReliquaryAffixData>();
        var oldDepot = depots.put(9942, pool);
        var oldItems = new HashMap<Integer, ItemData>();
        var oldAffixes = new HashMap<Integer, ReliquaryAffixData>();
        try {
            for (int id : List.of(994201, 994202, 105006, 105005)) {
                String type = id >= 994201 ? "ITEM_RELIQUARY" : "ITEM_MATERIAL";
                var item = gson.fromJson("""
                        {"id":%d,"itemType":"%s","rankLevel":5,
                         "appendPropDepotId":9942,"appendPropNum":3}
                        """.formatted(id, type), ItemData.class);
                oldItems.put(id, items.put(id, item));
            }
            for (String stat : List.of("CRITICAL", "CRITICAL_HURT", "ATTACK_PERCENT", "ELEMENT_MASTERY")) {
                for (int tier : List.of(1, 2)) {
                    int id = 9942100 + pool.size();
                    var affix = gson.fromJson("""
                            {"id":%d,"depotId":9942,"propType":"FIGHT_PROP_%s",
                             "propValue":%d,"weight":100}
                            """.formatted(id, stat, tier), ReliquaryAffixData.class);
                    pool.add(affix);
                    oldAffixes.put(id, affixes.put(id, affix));
                }
            }
            var slots = List.of(0, 1, 0, 1).iterator();
            var draws = List.of(9, 4, 10, 5, 9, 5, 10, 4).iterator();
            var rewards = CombineManger.rollStrongboxes(List.of(994201, 994202), 4, new Random() {
                @Override
                public int nextInt(int bound) {
                    if (bound == 2) return slots.next();
                    assertEquals(100, bound);
                    return draws.next();
                }
            });
            assertFalse(draws.hasNext());
            assertEquals(List.of(994201, 994202, 994201, 994202, 105006, 105005),
                    rewards.stream().map(GameItem::getItemId).toList());
            assertNotSame(rewards.get(0), rewards.get(2));
            for (var artifact : rewards.subList(0, 4)) {
                assertEquals(4, artifact.getAppendPropIdList().size());
                assertEquals(Set.of(9942101, 9942103, 9942105, 9942107),
                        Set.copyOf(artifact.getAppendPropIdList()));
            }
            assertEquals(2, rewards.get(4).getCount());
            assertEquals(2, rewards.get(5).getCount());
        } finally {
            if (oldDepot == null) depots.remove(9942);
            else depots.put(9942, oldDepot);
            oldItems.forEach((id, old) -> items.compute(id.intValue(), (key, current) -> old));
            oldAffixes.forEach((id, old) -> affixes.compute(id.intValue(), (key, current) -> old));
        }
    }
}
