package emu.grasscutter.game.dungeons;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.game.drop.DropSystem;
import emu.grasscutter.game.inventory.GameItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * Resolve sourceType-35 loot by encounter. Low tiers lack exclusive materials and Azhdaha's four
 * native roots share a material family, so preview matching alone cannot identify the root.
 */
final class WeeklyBossDropResolver {
    private static final String SHOUKI_NO_KAMI = "「正机之神」";
    private static final int DREAM_SOLVENT = 113021;
    private static final Map<Integer, String> NATIVE_TAGS =
            Map.of(
                    20025, "风魔龙",
                    20034, "公子",
                    20106, "若陀龙王火电",
                    20108, "若陀龙王水电",
                    20109, "若陀龙王火冰",
                    20110, "若陀龙王水冰",
                    20115, "女士",
                    20125, "雷电将军",
                    20154, SHOUKI_NO_KAMI);

    // The bundled sourceType-35 tables stop at Shouki no Kami. Reuse its level-specific
    // quantities and probabilities for these encounters, substituting their own material pools.
    private static final Map<Integer, ReplacementLoot> REPLACEMENTS =
            Map.of(
                    20179, new ReplacementLoot(113046, List.of(104130), 101111),
                    20199, new ReplacementLoot(113054, List.of(104120), 101111),
                    20214, new ReplacementLoot(113060, List.of(104110), 101111),
                    20236, new ReplacementLoot(113068, List.of(104110), 101116),
                    20258, new ReplacementLoot(113073, List.of(104110, 104120, 104140), 101101),
                    20335, new ReplacementLoot(113081, List.of(104120, 104140, 104160), 101116),
                    20342, new ReplacementLoot(113087, List.of(104110, 104140, 104160), 101111),
                    20412, new ReplacementLoot(113094, List.of(104160), 101116));

    private WeeklyBossDropResolver() {}

    static List<GameItem> roll(DropSystem drops, DungeonData dungeon) {
        int level = dungeon.getShowLevel();
        var replacement = REPLACEMENTS.get(dungeon.getSceneId());
        String tag = NATIVE_TAGS.get(dungeon.getSceneId());
        int root = dungeon.getStatueDrop();
        boolean useTemplate = root <= 0 && replacement != null;
        if (root <= 0) {
            if (useTemplate) tag = SHOUKI_NO_KAMI;
            if (tag == null) return List.of();
            root = drops.weeklyBossRewardRoot(tag, level);
        }
        if (!drops.hasUsableDungeonRewardRoot(root)) return List.of();

        var leaves =
                DomainDropSafety.nativeLeafIds(
                        root,
                        id -> {
                            var table = GameData.getDropTableDataMap().get(id);
                            return table == null
                                    ? null
                                    : table.getDropVec().stream()
                                            .filter(entry -> entry != null && entry.getWeight() > 0)
                                            .map(emu.grasscutter.data.common.DropItemData::getId)
                                            .toList();
                        });
        if (leaves.isEmpty() || !leaves.stream().allMatch(GameData.getItemDataMap()::containsKey)) {
            return List.of();
        }

        Set<Integer> expected = bossMaterials(advertisedItems(dungeon));
        var materialIds = bossMaterials(leaves);
        if (useTemplate) {
            if (!materialIds.equals(level < 70 ? Set.of() : Set.of(113041, 113042, 113043))
                    || !replacement.matches(advertisedItems(dungeon), level)) {
                return List.of();
            }
            return replacement.replace(drops.handleDungeonRewardDrop(root, false));
        }
        return expected.equals(materialIds) && bossIdentity(dungeon) > 0
                ? drops.handleDungeonRewardDrop(root, false)
                : List.of();
    }

    private record ReplacementLoot(int firstTalent, List<Integer> gemFamilies, int firstBillet) {
        boolean matches(Set<Integer> preview, int level) {
            if (level < 60 || level > 90) return false;
            var talents =
                    level < 70
                            ? Set.<Integer>of()
                            : Set.of(firstTalent, firstTalent + 1, firstTalent + 2);
            var gems =
                    gemFamilies.stream()
                            .flatMap(family ->
                                    java.util.stream.IntStream.rangeClosed(1, level < 80 ? 3 : 4)
                                            .mapToObj(tier -> family + tier))
                            .collect(Collectors.toUnmodifiableSet());
            var billets =
                    java.util.stream.IntStream.range(firstBillet, firstBillet + 5)
                            .boxed()
                            .collect(Collectors.toUnmodifiableSet());
            return talents.equals(bossMaterials(preview))
                    && preview.containsAll(gems)
                    && preview.containsAll(billets)
                    && java.util.stream.Stream.of(talents, gems, billets)
                            .flatMap(Set::stream)
                            .allMatch(GameData.getItemDataMap()::containsKey);
        }

        List<GameItem> replace(List<GameItem> template) {
            var result = new ArrayList<GameItem>();
            var random = ThreadLocalRandom.current();
            for (GameItem item : template) {
                int id = item.getItemId();
                if (id >= 104111 && id <= 104174 && id % 10 >= 1 && id % 10 <= 4) {
                    for (int i = 0; i < item.getCount(); i++) {
                        int gem = gemFamilies.get(random.nextInt(gemFamilies.size())) + id % 10;
                        result.add(new GameItem(gem, 1));
                    }
                } else if (id >= 113041 && id <= 113043) {
                    result.add(new GameItem(firstTalent + id - 113041, item.getCount()));
                } else if (id >= 101111 && id <= 101115) {
                    result.add(new GameItem(firstBillet + id - 101111, item.getCount()));
                } else {
                    result.add(item);
                }
            }
            return result;
        }
    }

    /** Weekly difficulties and Azhdaha elemental variants share exclusive talent materials. */
    static int bossIdentity(Set<Integer> advertisedItems) {
        return bossMaterials(advertisedItems).stream().min(Integer::compareTo).orElse(0);
    }

    /**
     * Lowest-difficulty rows (e.g. 103, 2020) advertise no talent material, so fall back to a
     * sibling weekly-boss row in the same scene; without this those claims would be refused.
     */
    static int bossIdentity(DungeonData data) {
        if (data == null) return 0;
        int own = bossIdentity(advertisedItems(data));
        if (own > 0) return own;
        var all = GameData.getDungeonDataMap();
        return all.values().stream()
                .filter(d ->
                        d != null
                                && d.getId() != data.getId()
                                && d.getSceneId() == data.getSceneId()
                                && d.getType() == data.getType()
                                && d.getSubType() == data.getSubType())
                .mapToInt(d -> bossIdentity(advertisedItems(d)))
                .filter(id -> id > 0)
                .min()
                .orElse(0);
    }

    private static Set<Integer> advertisedItems(DungeonData data) {
        var preview = data.getRewardPreviewData();
        if (preview == null && data.getPassRewardPreviewID() > 0) {
            preview = GameData.getRewardPreviewDataMap().get(data.getPassRewardPreviewID());
        }
        return preview == null ? Set.of() : preview.getAdvertisedItemIds();
    }

    static Set<Integer> talentPool(DungeonData dungeon) {
        return dungeon.getShowLevel() < 70 ? Set.of() : bossMaterials(advertisedItems(dungeon));
    }

    private static Set<Integer> bossMaterials(Set<Integer> ids) {
        if (ids == null) return Set.of();
        return ids.stream()
                .filter(id -> id >= 113000 && id < 114000 && id != DREAM_SOLVENT)
                .collect(Collectors.toUnmodifiableSet());
    }
}
