package emu.grasscutter.game.world;

import emu.grasscutter.data.GameData;
import emu.grasscutter.database.RewardGrantJournal;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.inventory.ItemType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.EntityType;
import emu.grasscutter.scripts.data.SceneGroup;
import java.util.*;

/** WidgetTreasureKey 121601, GadgetInteract 341, and the block 3009 equipment slots. */
public final class WindrestTreasury {
    private WindrestTreasury() {}

    public static final int GROUP = 133009016;
    static final int SEAL = 121601, GATE = 16001, LEGACY_CACHE = 16003;
    private static final int OPEN = 910677, COMBINED = 1, INDIVIDUAL = 2;
    static final Position PORT = new Position(3122.336f, 208.459f, -198.633f);
    private static final List<Integer> ITEMS = List.of(
            105006, 43513, 43523, 43533, 43543, 43553, 44513, 44523, 44533, 44543, 44553);

    // The export omits the room and all coordinates. Use the port search point as an anchor.
    public static void register(Map<Integer, SceneGroup> groups) {
        if (groups.containsKey(GROUP) || !groups.containsKey(133009076)) return;
        var entry = SceneGroup.of(GROUP);
        entry.pos = PORT.clone();
        groups.put(GROUP, entry);
    }

    private static int reward(int config, int gadget) {
        int slot = config - 16002;
        if (slot < 0 || slot >= ITEMS.size() || gadget != (slot == 0 ? 73190024 : 70217045)) return 0;
        return ITEMS.get(slot);
    }

    static boolean complete(SceneGroup group) {
        if (group.id != GROUP || group.getBindings() == null
                || !group.getBindings().containsKey("windrest_treasury")
                || group.suites.size() != 3 || group.gadgets.size() != ITEMS.size() + 1
                || !group.getSuiteByIndex(1).gadgets.equals(List.of(GATE))
                || !group.getSuiteByIndex(3).gadgets.equals(List.of(LEGACY_CACHE))) return false;
        var gate = group.gadgets.get(GATE);
        var pickups = group.getSuiteByIndex(2).sceneGadgets;
        if (gate == null || gate.gadget_id != 70350081 || pickups.size() != ITEMS.size()) return false;
        var seen = new HashSet<Integer>();
        for (var g : pickups) {
            if (!seen.add(g.config_id) || reward(g.config_id, g.gadget_id) == 0
                    || g.state != 0 || !g.isOneoff || !g.persistent || !"windrest".equals(g.chestType)
                    || g.drop_id != 0 || g.chest_drop_id != 0 || g.boss_chest != null) return false;
        }
        return true;
    }

    // The player save owns the payment. A stale group snapshot must never re-lock
    // the gate or expose extra pickups to a player who opened the old cache.
    public static int suite(Player player) {
        return switch (player.getQuestGlobalVariables().getOrDefault(OPEN, 0)) {
            case COMBINED -> 3;
            case INDIVIDUAL -> 2;
            default -> 1;
        };
    }

    static boolean open(Player player) {
        return suite(player) != 1;
    }

    public static int bonus(Player player, EntityGadget chest, String grade) {
        if (!"precious".equals(grade) && !"luxurious".equals(grade)) return 0;
        var scene = chest.getScene();
        if (scene.getId() != 3 || chest.getGroupId() / 1000 != 133009
                || scene.getHost() != player || chest.getGroupId() == GROUP || open(player)
                || player.getInventory().getItemCountById(SEAL) >= 2
                || !GameData.getItemDataMap().containsKey(SEAL)) return 0;
        var pos = chest.getPosition();
        return WorldAreaIndex.forScene(3).level1AreaAt(pos.getX(), pos.getZ()) == 77 ? SEAL : 0;
    }

    // Receipts for pre-upgrade chests without a seal still count. Never replay the original loot.
    private static long legacy(Player player) {
        var keys = List.of("060.60001", "072.72011", "092.92001", "134.134004", "146.146007",
                "186.186001", "191.191001", "192.192001", "195.195001").stream()
                .map(id -> new RewardGrantJournal.Key(RewardGrantJournal.Source.WORLD_CHEST,
                        player.getUid(), "chest.3.133009" + id)).toList();
        return RewardGrantJournal.completedWithoutItem(keys, SEAL);
    }

    private static boolean rewardsAvailable() {
        var dust = GameData.getItemDataMap().get(105006);
        if (dust == null || dust.getItemType() != ItemType.ITEM_MATERIAL) return false;
        for (int slot = 1; slot < ITEMS.size(); slot++) {
            var item = GameData.getItemDataMap().get(ITEMS.get(slot).intValue());
            if (item == null || item.getItemType() != ItemType.ITEM_RELIQUARY
                    || item.getRankLevel() != 5 || item.getSetId() != (slot <= 5 ? 15043 : 15044)) return false;
        }
        for (int id : List.of(73190024, 70217045)) {
            var data = GameData.getGadgetDataMap().get(id);
            if (data == null || data.getType() != EntityType.Chest) return false;
        }
        return true;
    }

    static boolean unlock(Player player, SceneGroup group) {
        if (!complete(group) || !rewardsAvailable()) {
            player.dropMessage("The treasury rewards could not be loaded. Your seals have been kept.");
            return false;
        }
        var bag = player.getInventory();
        synchronized (bag) {
            if (open(player)) return true;
            int held = Math.min(2, bag.getItemCountById(SEAL));
            if (player.getLevel() < 45 || held < 2 && held + legacy(player) < 2) {
                player.dropMessage("Noblesse Secret Treasury requires Adventure Rank 45 and two Ancient Mondstadt Royal Seals.");
                return false;
            }
            if (held > 0 && !bag.removeItem(SEAL, held)) return false;
            player.getQuestGlobalVariables().put(OPEN, INDIVIDUAL);
            player.save();
            return true;
        }
    }

    public static Map<Integer, Integer> loot(EntityGadget chest, Player player) {
        if (chest.getScene().getId() == 3 && chest.getScene().getHost() == player) {
            if (chest.getGroupId() == GROUP) {
                int item = reward(chest.getConfigId(), chest.getGadgetId());
                int suite = suite(player);
                if (item != 0 && suite == 2) return Map.of(item, 1);
                if (item != 0 && suite == 3 && chest.getConfigId() == LEGACY_CACHE) {
                    var contents = new HashMap<Integer, Integer>();
                    ITEMS.forEach(id -> contents.put(id, 1));
                    return contents;
                }
            }
            if (chest.getGroupId() == 133009360 && chest.getConfigId() == 360001) return Map.of(141279, 1);
            if (chest.getGroupId() == 133009361 && chest.getConfigId() == 361001) return Map.of(141280, 1);
        }
        throw new IllegalStateException("Invalid Windrest reward");
    }
}
