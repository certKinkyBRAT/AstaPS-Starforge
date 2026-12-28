package emu.grasscutter.game.world;

import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.scripts.data.SceneGroup;
import java.util.*;

/** TribalReputation.exploreAreaVec, Material.itemUse and the scene 3 Nyx barriers. */
public enum NatlanTreasury {
    ECHOES(43, 133504193, 120858),
    CANOPY(46, 133504194, 120912),
    SPRINGS(45, 133504195, 120914),
    NIGHT_WIND(48, 133509539, 121103),
    FLOWER_FEATHER(53, 133509538, 121105),
    PLENTY(51, 133515026, 121107);

    public final int area, group, fragment;
    static final int BARRIER = 73002107, ELIXIR = 70801125;
    private static final int[] ARTIFACTS = {
        23741, 23742, 23743, 23744, 23745, 23751, 23752, 23753, 23754, 23755
    };

    NatlanTreasury(int area, int group, int fragment) {
        this.area = area;
        this.group = group;
        this.fragment = fragment;
    }

    public int ring() {
        return fragment + 1;
    }

    static NatlanTreasury forGroup(int id) {
        for (var tribe : values()) if (tribe.group == id) return tribe;
        return null;
    }

    static NatlanTreasury forArea(int area) {
        for (var tribe : values()) if (tribe.area == area) return tribe;
        return null;
    }

    boolean open(Player host) {
        return host.getQuestGlobalVariables().getOrDefault(910600 + area, 0) == 1;
    }

    boolean unlock(Player host) {
        var bag = host.getInventory();
        synchronized (bag) {
            if (open(host)) return true;
            if (!bag.removeItem(ring(), 1)) return false;
            host.getQuestGlobalVariables().put(910600 + area, 1);
            host.save();
            return true;
        }
    }

    // Finite chest pool, including a territory with just three native candidates.
    // Guarantee progress and stop at one complete ring, even after spending it.
    public static int bonus(Player player, EntityGadget chest, String grade) {
        if (!"precious".equals(grade) && !"luxurious".equals(grade)) return 0;
        if (chest.getScene().getId() != 3 || !NatlanExploration.region(chest.getGroupId())) return 0;
        var pos = chest.getPosition();
        var tribe = forArea(WorldAreaIndex.forScene(3).level1AreaAt(pos.getX(), pos.getZ()));
        if (tribe == null || tribe.open(player)) return 0;
        var inventory = player.getInventory();
        return inventory.getItemCountById(tribe.ring()) == 0
                        && inventory.getItemCountById(tribe.fragment) < 3
                ? tribe.fragment : 0;
    }

    static boolean pickup(int id) {
        return id == ELIXIR || id == 70217045 || (id >= 70217030 && id <= 70217039);
    }

    // The Plenty pickups use one repeated prefab. Use stable config order for the ten slots.
    static int slot(SceneGroup group, int config) {
        return (int) group.gadgets.values().stream()
                .filter(g -> g.gadget_id == 70217045 && g.config_id < config).count();
    }

    public static Map<Integer, Integer> loot(EntityGadget chest, Player player) {
        var tribe = forGroup(chest.getGroupId());
        if (tribe == null || chest.getScene().getId() != 3 || !tribe.open(player))
            throw new IllegalStateException("Closed tribal treasury");
        return contents(tribe, chest.getGadgetId(), slot(chest.getMetaGadget().group, chest.getConfigId()));
    }

    static Map<Integer, Integer> contents(NatlanTreasury tribe, int id, int index) {
        if (tribe == CANOPY && id == 70211021) {
            // This export has the door only. A single cache replaces the absent pickup suite.
            var all = new LinkedHashMap<Integer, Integer>();
            for (int item : ARTIFACTS) all.put(item, 1);
            all.put(105005, 1);
            return all;
        }
        if (id == ELIXIR) return Map.of(105005, 1);
        int slot = id == 70217045 ? index : id - 70217030;
        if (slot < 0 || slot >= ARTIFACTS.length) throw new IllegalArgumentException("Treasury slot");
        return Map.of(ARTIFACTS[slot], 1);
    }
}
