package emu.grasscutter.game.drop;

import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.ItemType;
import java.util.ArrayList;
import java.util.List;
import java.util.random.RandomGenerator;

/** Applies the same conversion to native and configured boss rewards before payment. */
public final class BossRewardPayout {
    private static final int ESSENCE = 105003;
    private static final int ESSENCE_EXP = 10_000;

    private BossRewardPayout() {}

    static int materialCount(int wl, boolean weekly, RandomGenerator random) {
        if (random.nextInt(100) >= (weekly ? 30 : 25)) return 0;
        if (weekly) return random.nextInt(1, 3);
        if (wl < 3) return 1;
        if (wl < 6) return random.nextInt(1, 3);
        return wl < 8 ? 2 : random.nextInt(2, 4);
    }

    public static List<GameItem> convert(List<GameItem> drops, RandomGenerator random) {
        return convert(drops, random, -1, java.util.Set.of());
    }

    public static List<GameItem> convert(List<GameItem> drops, RandomGenerator random,
            int worldLevel, java.util.Set<Integer> eligibleTalents) {
        boolean weekly = worldLevel < 0;
        boolean gems = random.nextInt(100) < 30;
        int quantity = materialCount(worldLevel, weekly, random);
        var materials = new java.util.LinkedHashSet<>(eligibleTalents);

        var payout = new ArrayList<GameItem>();
        long artifactExp = 0;
        for (var item : drops) {
            int id = item.getItemId();
            if (id == 113021) continue;
            if (id >= 113000 && id < 114000) {
                materials.add(id);
                continue;
            }
            if (item.getItemType() == ItemType.ITEM_RELIQUARY) {
                artifactExp += (long) item.getItemData().getBaseConvExp() * item.getCount();
            } else if (isAscensionGem(item.getItemId())) {
                if (!gems) continue;
                int count = roundExpected(item.getCount(), 2, random);
                if (count > 0) payout.add(new GameItem(item.getItemData(), count));
            } else {
                payout.add(item);
            }
        }
        if (quantity > 0 && !materials.isEmpty()) {
            var pool = new ArrayList<>(materials);
            // One material family per reward. Weekly units roll their own type.
            var counts = new java.util.LinkedHashMap<Integer, Integer>();
            for (int n = 0; n < (weekly ? quantity : 1); n++) {
                counts.merge(pool.get(random.nextInt(pool.size())), weekly ? 1 : quantity, Integer::sum);
            }
            counts.forEach((id, count) -> DropSystem.appendNativeDrop(id, count, payout));
        }
        int existingEssence = payout.stream().filter(item -> item.getItemId() == ESSENCE)
                .mapToInt(GameItem::getCount).sum();
        int essenceCount = essenceCount(artifactExp, existingEssence, random);
        if (essenceCount > 0) DropSystem.appendNativeDrop(ESSENCE, essenceCount, payout);
        return payout;
    }

    static int essenceCount(long artifactExp, int existingEssence, RandomGenerator random) {
        return Math.max(existingEssence == 0 ? 1 : 0, roundExpected(artifactExp, ESSENCE_EXP, random));
    }

    static boolean isAscensionGem(int id) {
        return id >= 104111 && id <= 104174 && id % 10 >= 1 && id % 10 <= 4;
    }

    /** Round probabilistically so the average payout equals the converted XP or gem count. */
    static int roundExpected(long amount, int unit, RandomGenerator random) {
        long remainder = amount % unit;
        return Math.toIntExact(amount / unit + (remainder > 0 && random.nextInt(unit) < remainder ? 1 : 0));
    }
}
