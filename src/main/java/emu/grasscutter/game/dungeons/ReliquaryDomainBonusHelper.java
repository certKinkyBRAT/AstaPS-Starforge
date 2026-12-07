package emu.grasscutter.game.dungeons;

import emu.grasscutter.game.dungeons.enums.DungeonSubType;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.ItemType;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;

final class ReliquaryDomainBonusHelper {
    private static final int SANCTIFYING_ESSENCE = 105003;
    private static final int SANCTIFYING_UNCTION = 105002;
    private static final int SANCTIFYING_ELIXIR = 105005;
    private static final int DUST_OF_ENLIGHTENMENT = 105006;

    private ReliquaryDomainBonusHelper() {}

    static int prepareRewards(DungeonManager dungeon, List<GameItem> rewards) {
        MaterialDomainTripleHelper.multiplyRewards(dungeon, rewards);
        if (dungeon.getDungeonData().getSubType() != DungeonSubType.DUNGEON_SUB_RELIQUARY) {
            return 0;
        }

        int convertedExp = replaceLowRarityArtifacts(rewards);
        var random = ThreadLocalRandom.current();
        if (convertedExp == 0
                && rewards.stream()
                        .noneMatch(item ->
                                item.getItemId() == SANCTIFYING_ESSENCE
                                        || item.getItemId() == SANCTIFYING_UNCTION)) {
            rewards.add(new GameItem(SANCTIFYING_ESSENCE, random.nextInt(6, 13)));
            rewards.add(new GameItem(SANCTIFYING_UNCTION, random.nextInt(7, 11)));
        }
        rollBonusMaterials(rewards, random);
        return convertedExp;
    }

    /** Roll once per claim, after the regular rewards have been multiplied. */
    static void rollBonusMaterials(List<GameItem> rewards, RandomGenerator random) {
        rewards.removeIf(item ->
                item.getItemId() == DUST_OF_ENLIGHTENMENT || item.getItemId() == SANCTIFYING_ELIXIR);
        if (random.nextInt(100) < 25) {
            rewards.add(new GameItem(DUST_OF_ENLIGHTENMENT, 1));
        }
        if (random.nextInt(100) < 10) {
            rewards.add(new GameItem(SANCTIFYING_ELIXIR, 1));
        }
    }

    static int replaceLowRarityArtifacts(List<GameItem> rewards) {
        int convertedExp = 0;
        for (var iterator = rewards.iterator(); iterator.hasNext(); ) {
            GameItem item = iterator.next();
            if (item.getItemType() != ItemType.ITEM_RELIQUARY) continue;
            if (item.getItemData().getRankLevel() == 1) {
                int baseExp = item.getItemData().getBaseConvExp();
                if (baseExp <= 0) {
                    throw new IllegalArgumentException(
                            "Missing artifact XP for " + item.getItemId());
                }
                convertedExp =
                        Math.addExact(convertedExp, Math.multiplyExact(baseExp, item.getCount()));
                iterator.remove();
            } else {
                item.rollDomainStartingStats();
            }
        }
        return convertedExp;
    }
}
