package emu.grasscutter.game.reward;

import emu.grasscutter.game.drop.LootCount;
import emu.grasscutter.game.drop.YamlLootTables;
import java.util.Map;
import java.util.random.RandomGenerator;

/** The region comes from the selected encounter, even when the player crosses a border. */
public record BlossomTier(int levelBonus, int hp, int twiceYield) {
    public static BlossomTier forCity(int city) {
        return switch (city) {
            case 3, 4 -> new BlossomTier(8, 12, 3);
            case 5, 6 -> new BlossomTier(10, 15, 4);
            case 7, 8 -> new BlossomTier(15, 15, 6);
            default -> new BlossomTier(5, 10, 2);
        };
    }

    private int scaled(int count) {
        return Math.multiplyExact(count, twiceYield) / 2;
    }

    public void roll(CssRewards.KeySelection selection, YamlLootTables loot,
            RandomGenerator random, Map<Integer, Integer> total) {
        // Preserve the installed CSS tier inputs, EXP and friendship. Roll each book separately.
        selection.items().forEach((key, count) -> {
            int id = loot.resolveKey(key);
            switch (id) {
                case 201 -> {
                    if (random.nextInt(100) < 15) {
                        int low = Math.max(1, 10 * twiceYield * count / 75);
                        total.merge(id, random.nextInt(low, Math.max(low, 20 * twiceYield * count / 75) + 1), Math::addExact);
                    }
                }
                case 202 -> total.merge(id, scaled(count), Math::addExact);
                case 104013 -> {
                    if (random.nextInt(100) < 20)
                        total.merge(101003, random.nextInt(scaled(8), scaled(12) + 1), Math::addExact);
                }
                default -> total.merge(id, count, Math::addExact);
            }
        });
        selection.rangedItems().forEach((key, spec) -> {
            int id = loot.resolveKey(key);
            if (id >= 104001 && id <= 104003) {
                if (random.nextInt(100) >= 25) return;
                int count = spec instanceof LootCount.Range range
                        ? random.nextInt(scaled(range.low()), scaled(range.high()) + 1)
                        : scaled(spec.sample(random));
                total.merge(id, count, Math::addExact);
            } else {
                total.merge(id, spec.sample(random), Math::addExact);
            }
        });
    }
}
