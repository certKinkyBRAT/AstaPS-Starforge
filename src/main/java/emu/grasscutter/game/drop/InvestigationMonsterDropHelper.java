package emu.grasscutter.game.drop;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.utils.FileUtils;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Open-world Common/Elite drops from InvestigationMonster reward previews (bounty handbook "chance
 * to obtain"). Official killDropId rows are energy-only, so materials never land without this.
 */
public final class InvestigationMonsterDropHelper {
    // Resolved through FileUtils, so these follow the configured resource folder. Hardcoding
    // "resources" meant every server that names its folder anything else - Resources-main, say -
    // failed to read these and logged a stack trace on each monster kill.
    private static final Path INVEST_FILE =
            FileUtils.getExcelPath("InvestigationMonsterConfigData.json");
    private static final Path PREVIEW_FILE =
            FileUtils.getExcelPath("RewardPreviewExcelConfigData.json");

    /** monsterId -> material entries (expected counts from preview). */
    private static volatile Map<Integer, MonsterDrops> byMonsterId;

    private record MonsterDrops(List<MatRate> rates, boolean elite) {}

    private InvestigationMonsterDropHelper() {}

    private static final class MatRate {
        final int itemId;
        final double expected;

        MatRate(int itemId, double expected) {
            this.itemId = itemId;
            this.expected = expected;
        }
    }

    private static void ensureLoaded() {
        if (byMonsterId != null) {
            return;
        }
        synchronized (InvestigationMonsterDropHelper.class) {
            if (byMonsterId != null) {
                return;
            }
            Map<Integer, MonsterDrops> map = new HashMap<>();
            try {
                Map<Integer, List<MatRate>> previews = loadPreviews();
                JsonArray invest =
                        JsonParser.parseString(
                                        Files.readString(INVEST_FILE, StandardCharsets.UTF_8))
                                .getAsJsonArray();
                int linked = 0;
                for (JsonElement el : invest) {
                    JsonObject o = el.getAsJsonObject();
                    String cat =
                            o.has("monsterCategory") ? o.get("monsterCategory").getAsString() : "";
                    if (!"Common".equals(cat) && !"Elite".equals(cat)) {
                        continue;
                    }
                    int previewId =
                            o.has("rewardPreviewId") ? o.get("rewardPreviewId").getAsInt() : 0;
                    List<MatRate> rates = previews.get(previewId);
                    if (rates == null || rates.isEmpty()) {
                        continue;
                    }
                    if (!o.has("monsterIdList")) {
                        continue;
                    }
                    for (JsonElement mid : o.getAsJsonArray("monsterIdList")) {
                        map.put(mid.getAsInt(), new MonsterDrops(rates, "Elite".equals(cat)));
                        linked++;
                    }
                }
                byMonsterId = map;
                Grasscutter.getLogger()
                        .info(
                                "InvestigationMonsterDropHelper loaded monsters={} previewLinks={}",
                                map.size(),
                                linked);
            } catch (Throwable t) {
                byMonsterId = Map.of();
                Grasscutter.getLogger().error("InvestigationMonsterDropHelper load failed", t);
            }
        }
    }

    private static Map<Integer, List<MatRate>> loadPreviews() throws Exception {
        Map<Integer, List<MatRate>> out = new HashMap<>();
        JsonArray arr =
                JsonParser.parseString(Files.readString(PREVIEW_FILE, StandardCharsets.UTF_8))
                        .getAsJsonArray();
        for (JsonElement el : arr) {
            JsonObject o = el.getAsJsonObject();
            if (!o.has("id")) {
                continue;
            }
            int id = o.get("id").getAsInt();
            if (!o.has("previewItems")) {
                continue;
            }
            List<MatRate> rates = new ArrayList<>();
            for (JsonElement pe : o.getAsJsonArray("previewItems")) {
                JsonObject p = pe.getAsJsonObject();
                int itemId = p.has("id") ? p.get("id").getAsInt() : 0;
                if (itemId <= 0 || itemId == 202) {
                    continue; // mora handled separately
                }
                // Skip artifact placeholders / empty rates
                if (itemId >= 400000 && itemId < 500000) {
                    continue;
                }
                String count = p.has("count") ? p.get("count").getAsString() : "";
                if (count == null || count.isBlank()) {
                    continue;
                }
                try {
                    double expected = Double.parseDouble(count.trim());
                    if (expected > 0) {
                        rates.add(new MatRate(itemId, expected));
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            if (!rates.isEmpty()) {
                out.put(id, List.copyOf(rates));
            }
        }
        return out;
    }

    // Regional camp variants omitted by the 7.3 handbook. Use the same family's
    // material preview only for a Ley Line kill with no explicit entry.
    static int campFamily(int id) {
        return switch (id) {
            case 25410201, 25410301, 25410401 -> 25210101; // Eremites
            case 25500201, 25501301, 25502401, 25504201, 25505301 -> 25500101;
            case 25510801, 25511101 -> 25510101; // Tribal warriors
            case 26260901 -> 26260101; // Wayob
            case 26250101 -> 26200101; // Young saurian
            case 26250201 -> 26200201;
            case 26300401 -> 26300101; // Radiant beast
            case 26310701, 26310801 -> 26310101; // Chimera
            default -> id; // Wildlife keeps its own drops.
        };
    }

    static int materialRolls(boolean elite, int itemId, int normalRolls) {
        // One elite preview already contains a full stack. Only common materials repeat.
        return !elite && itemId >= 112000 && itemId < 113000 ? normalRolls : 1;
    }

    public static void tryDrop(EntityMonster monster) {
        if (monster == null || monster.getScene() == null) return;
        tryDrop(monster, MonsterLoot.recipient(monster, null));
    }

    static void tryDrop(EntityMonster monster, Player recipient) {
        if (monster == null || monster.getScene() == null || monster.getMonsterData() == null) {
            return;
        }
        // Domains / dungeons keep their own drop tables.
        if (monster.getScene().getDungeonManager() != null) {
            return;
        }
        // TrainingPads / empty-drop marker: killDropId rewritten to 99900001.
        String cn = monster.getClass().getName();
        if (cn != null && cn.startsWith("com.local.trainingpads.")) {
            return;
        }
        if (monster.getMonsterData().getKillDropId() == 99900001) {
            return;
        }
        ensureLoaded();
        int id = monster.getMonsterData().getId();
        MonsterDrops drops = byMonsterId.get(id);
        if (drops == null && monster.getBlossomEnemyRolls() > 1) {
            drops = byMonsterId.get(campFamily(id));
        }
        if (drops == null || recipient == null) return;

        List<GameItem> items = new ArrayList<>();
        int moraRolls = monster.getBlossomEnemyRolls();
        int mora = 0;
        for (int i = 0; i < moraRolls; i++) mora += moraForLevel(monster.getLevel());
        if (mora > 0) {
            items.add(new GameItem(202, mora));
        }
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (MatRate rate : drops.rates()) {
            int amount = 0;
            int attempts = materialRolls(drops.elite(), rate.itemId, monster.getEnemyMaterialRolls());
            for (int i = 0; i < attempts; i++) amount += rollExpected(rate.expected, rng);
            if (amount > 0) {
                items.add(new GameItem(rate.itemId, amount));
            }
        }
        deliver(monster, recipient, items);
    }

    static void deliver(EntityMonster monster, Player recipient, List<GameItem> items) {
        for (var item : items) {
            try {
                if (!MonsterLoot.collect(recipient, item, ActionReason.MonsterDie)) {
                    monster.getScene().addItemEntity(item.getItemId(), item.getCount(), monster);
                }
            } catch (RuntimeException e) {
                // Never replay a batch after a grant that may already have been persisted.
                Grasscutter.getLogger().warn("Monster drop failed monster={} item={} uid={}",
                        monster.getEntityTypeId(), item.getItemId(), recipient.getUid(), e);
            }
        }
    }

    private static int rollExpected(double expected, ThreadLocalRandom rng) {
        if (expected <= 0) {
            return 0;
        }
        int guaranteed = (int) Math.floor(expected);
        double frac = expected - guaranteed;
        int extra = rng.nextDouble() < frac ? 1 : 0;
        return guaranteed + extra;
    }

    private static int moraForLevel(int level) {
        if (level < 1) {
            level = 1;
        }
        // Rough official open-world band (matches MonsterDrop vanguard-ish scaling).
        if (level < 20) {
            return 14 + ThreadLocalRandom.current().nextInt(8);
        }
        if (level < 40) {
            return 20 + ThreadLocalRandom.current().nextInt(12);
        }
        if (level < 60) {
            return 26 + ThreadLocalRandom.current().nextInt(14);
        }
        if (level < 80) {
            return 30 + ThreadLocalRandom.current().nextInt(16);
        }
        return 32 + ThreadLocalRandom.current().nextInt(18);
    }
}
