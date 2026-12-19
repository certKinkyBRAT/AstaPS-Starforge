package emu.grasscutter.game.reward;

import emu.grasscutter.game.drop.LootCount;
import emu.grasscutter.game.drop.YamlLootTables;
import java.util.Map;
import java.util.random.RandomGenerator;

/** The region comes from the selected encounter, even when the player crosses a border. */
public record BlossomTier(int levelBonus, int hp, int quarterYield, int primoChance,
        int primoMin, int primoMax, int revelationChance, int adviceChance, int enemyRolls) {
    public static BlossomTier forCity(int city) {
        return switch (city) {
            case 3, 4 -> new BlossomTier(20, 12, 7, 75, 50, 50, 60, 35, 3);
            case 5, 6 -> new BlossomTier(40, 15, 10, 75, 51, 90, 75, 40, 4);
            case 7, 8 -> new BlossomTier(60, 15, 14, 85, 80, 140, 85, 45, 5);
            default -> new BlossomTier(15, 10, 5, 75, 25, 25, 50, 30, 2);
        };
    }

    private int scaled(int count) {
        return Math.multiplyExact(count, quarterYield) / 4;
    }

    public void roll(CssRewards.KeySelection selection, YamlLootTables loot,
            RandomGenerator random, Map<Integer, Integer> total) {
        // The region sets Primogem payouts. World Level still controls Mora and available books.
        selection.items().forEach((key, count) -> {
            int id = loot.resolveKey(key);
            switch (id) {
                case 201 -> {
                    if (random.nextInt(100) < primoChance) {
                        int amount = primoMin == primoMax ? primoMin : random.nextInt(primoMin, primoMax + 1);
                        total.merge(id, amount, Math::addExact);
                    }
                }
                case 202 -> total.merge(id, scaled(count), Math::addExact);
                case 104013 -> {
                    if (random.nextInt(100) < revelationChance)
                        total.merge(101003, random.nextInt(scaled(8), scaled(12) + 1), Math::addExact);
                }
                default -> total.merge(id, count, Math::addExact);
            }
        });
        selection.rangedItems().forEach((key, spec) -> {
            int id = loot.resolveKey(key);
            if (id >= 104001 && id <= 104003) {
                int chance = id == 104001 ? adviceChance : revelationChance;
                if (random.nextInt(100) >= chance) return;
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
