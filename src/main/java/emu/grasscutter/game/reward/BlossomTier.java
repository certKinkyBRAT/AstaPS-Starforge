package emu.grasscutter.game.reward;

import emu.grasscutter.game.drop.LootCount;
import emu.grasscutter.game.drop.YamlLootTables;
import java.util.Map;
import java.util.random.RandomGenerator;

/** The region comes from the selected encounter, even when the player crosses a border. */
public record BlossomTier(int levelBonus, int hp, int quarterYield, int primoChance, int enemyRolls) {
    public static BlossomTier forCity(int city) {
        return switch (city) {
            case 3, 4 -> new BlossomTier(20, 12, 7, 25, 3);
            case 5, 6 -> new BlossomTier(40, 15, 10, 30, 4);
            case 7, 8 -> new BlossomTier(60, 15, 14, 35, 5);
            default -> new BlossomTier(15, 10, 5, 20, 2);
        };
    }

    private int scaled(int count) {
        return Math.multiplyExact(count, quarterYield) / 4;
    }

    public void roll(CssRewards.KeySelection selection, YamlLootTables loot,
            RandomGenerator random, Map<Integer, Integer> total) {
        // Preserve the installed CSS tier inputs, EXP and friendship. Roll each book separately.
        selection.items().forEach((key, count) -> {
            int id = loot.resolveKey(key);
            switch (id) {
                case 201 -> {
                    if (random.nextInt(100) < primoChance) {
                        int low = Math.max(1, 5 * quarterYield * count / 75);
                        total.merge(id, random.nextInt(low, Math.max(low, 10 * quarterYield * count / 75) + 1), Math::addExact);
                    }
                }
                case 202 -> total.merge(id, scaled(count), Math::addExact);
                case 104013 -> {
                    if (random.nextInt(100) < primoChance + 5)
                        total.merge(101003, random.nextInt(scaled(8), scaled(12) + 1), Math::addExact);
                }
                default -> total.merge(id, count, Math::addExact);
            }
        });
        selection.rangedItems().forEach((key, spec) -> {
            int id = loot.resolveKey(key);
            if (id >= 104001 && id <= 104003) {
                if (random.nextInt(100) >= primoChance + 10) return;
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
