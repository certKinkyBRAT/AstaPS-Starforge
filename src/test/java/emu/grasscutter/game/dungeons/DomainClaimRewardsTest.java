package emu.grasscutter.game.dungeons;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.google.gson.Gson;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.net.proto.GadgetAutoPickDropInfoNotifyOuterClass.GadgetAutoPickDropInfoNotify;
import emu.grasscutter.server.packet.send.PacketGadgetAutoPickDropInfoNotify;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

final class DomainClaimRewardsTest {
    private static GameItem item(String json, int count) {
        return new GameItem(new Gson().fromJson(json, ItemData.class), count);
    }

    @Test
    void tripleClaimShowsOneXpCardAndPreservesDistinctArtifacts() throws Exception {
        String xp = """
                {"id":102,"itemType":"ITEM_VIRTUAL"}
                """;
        String artifact = """
                {"id":60210,"itemType":"ITEM_RELIQUARY","rankLevel":2}
                """;
        var first = item(artifact, 1);
        var second = item(artifact, 1);
        var rewards = new ArrayList<>(List.of(item(xp, 200), first, item(xp, 100), second));

        DomainStatueDropService.groupStackableRewards(rewards);

        var packet = GadgetAutoPickDropInfoNotify.parseFrom(
                new PacketGadgetAutoPickDropInfoNotify(rewards).getData());
        assertEquals(3, packet.getItemListCount());
        assertEquals(300, packet.getItemList(0).getMaterial().getCount());
        assertSame(first, rewards.get(1));
        assertSame(second, rewards.get(2));
    }

    @Test
    void oneStarArtifactsContributeTheirExactEnhancementXp() {
        String artifact = """
                {"id":60110,"itemType":"ITEM_RELIQUARY","rankLevel":1,"baseConvExp":420}
                """;
        String xp = """
                {"id":102,"itemType":"ITEM_VIRTUAL"}
                """;
        var adventureExp = item(xp, 100);
        var rewards = new ArrayList<>(List.of(item(artifact, 1), adventureExp, item(artifact, 1)));

        assertEquals(840, ReliquaryDomainBonusHelper.replaceLowRarityArtifacts(rewards));
        assertEquals(List.of(adventureExp), rewards);
    }

    @ParameterizedTest
    @CsvSource({"24,9,1,1", "24,10,1,0", "25,9,0,1", "25,10,0,0"})
    void bonusMaterialsRollIndependentlyAndAwardAtMostOneEach(
            int dustRoll, int elixirRoll, int expectedDust, int expectedElixir) {
        var dust = item("{\"id\":105006,\"itemType\":\"ITEM_MATERIAL\"}", 3);
        var elixir = item("{\"id\":105005,\"itemType\":\"ITEM_MATERIAL\"}", 3);
        var xp = item("{\"id\":102,\"itemType\":\"ITEM_VIRTUAL\"}", 100);
        var rewards = new ArrayList<>(List.of(dust, elixir, xp));
        var items = GameData.getItemDataMap();
        var previousDust = items.put(dust.getItemId(), dust.getItemData());
        var previousElixir = items.put(elixir.getItemId(), elixir.getItemData());
        var rolls = List.of(dustRoll, elixirRoll).iterator();
        try {
            ReliquaryDomainBonusHelper.rollBonusMaterials(rewards, new Random() {
                @Override
                public int nextInt(int bound) {
                    assertEquals(100, bound);
                    return rolls.next();
                }
            });
            assertFalse(rolls.hasNext());
            assertSame(xp, rewards.getFirst());
            assertEquals(1 + expectedDust + expectedElixir, rewards.size());
            assertEquals(expectedDust, rewards.stream()
                    .filter(reward -> reward.getItemId() == dust.getItemId())
                    .mapToInt(GameItem::getCount)
                    .sum());
            assertEquals(expectedElixir, rewards.stream()
                    .filter(reward -> reward.getItemId() == elixir.getItemId())
                    .mapToInt(GameItem::getCount)
                    .sum());
        } finally {
            if (previousDust == null) items.remove(dust.getItemId());
            else items.put(dust.getItemId(), previousDust);
            if (previousElixir == null) items.remove(elixir.getItemId());
            else items.put(elixir.getItemId(), previousElixir);
        }
    }
}
