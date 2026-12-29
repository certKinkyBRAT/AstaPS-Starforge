package emu.grasscutter.game.world;

import static emu.grasscutter.scripts.constants.ScriptGadgetState.ChestLocked;

import emu.grasscutter.data.GameData;
import emu.grasscutter.database.RewardGrantJournal;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.scripts.data.SceneGadget;
import emu.grasscutter.scripts.data.SceneGroup;
import java.util.List;
import java.util.Map;

/** WidgetTreasureKey and GadgetInteract 364/365. Only these two gates have a loot suite. */
public enum SnezhnayaVault {
    EAST(133713005, 5001, 59, 121659, 5002, 5003, 5004, 5005, 5006, 5008, 5009, 5010, 5011, 5012, 5013),
    WEST(133709145, 145013, 57, 121660, 145012, 145002, 145003, 145006, 145007, 145008,
            145004, 145005, 145009, 145010, 145011);

    static final int DOOR = 73190018, RELIC = 70217045, DUST = 73190024;
    static final String TYPE = "snez-vault";
    // Each cluster of five identical prefabs gives one full set, in stable slot order.
    private static final int[] ITEMS = {
        105006, 47513, 47523, 47533, 47543, 47553, 48513, 48523, 48533, 48543, 48553
    };

    final int group, gate, area, incense;
    private final int[] configs;

    SnezhnayaVault(int group, int gate, int area, int incense, int... configs) {
        this.group = group;
        this.gate = gate;
        this.area = area;
        this.incense = incense;
        this.configs = configs;
    }

    static SnezhnayaVault forGroup(int group) {
        for (var vault : values()) if (vault.group == group) return vault;
        return null;
    }

    int reward(int config, int gadget) {
        for (int i = 0; i < configs.length; i++)
            if (configs[i] == config && gadget == (i == 0 ? DUST : RELIC)) return ITEMS[i];
        return 0;
    }

    boolean prepare(SceneGroup data) {
        var door = data.gadgets.get(gate);
        if (data.id != group || door == null || door.gadget_id != DOOR
                || !data.suites.getFirst().gadgets.contains(gate)) return false;
        // Never take a key for a partial suite or overwrite an authored drop.
        for (int config : configs) {
            var g = data.gadgets.get(config);
            if (g == null || g.state != ChestLocked || reward(config, g.gadget_id) == 0
                    || !data.suites.getFirst().gadgets.contains(config)
                    || g.chest_drop_id > 0 || g.drop_id > 0 || g.boss_chest != null
                    || g.drop_tag != null && !g.drop_tag.isBlank()
                    || g.chestType != null && !TYPE.equals(g.chestType)) return false;
        }
        for (int config : configs) {
            var g = data.gadgets.get(config);
            g.rewardRegion = "snezhnaya";
            g.isOneoff = true;
            g.chestType = TYPE;
        }
        return true;
    }

    // The 7.3 precious and luxurious placements in areas 59 and 57. Players who
    // opened these before incense drops existed must not have to reset their world.
    private int missingPieces(Player host, int held) {
        if (held >= 3) return 0;
        var sources = this == EAST
                ? List.of("133709265.265001", "133709448.448002", "133712005.5008",
                        "133712007.7004", "133712010.10002", "133712126.126002",
                        "133713013.13002", "133726017.17017", "133726029.29001")
                : List.of("133706019.19001", "133708175.175002", "133709095.95001",
                        "133709095.95002", "133709098.98001", "133709099.99002",
                        "133709165.165001", "133709180.180033", "133709231.231001",
                        "133709260.260002", "133709260.260001", "133709260.260004",
                        "133709326.326002", "133710025.25001");
        var keys = sources.stream().map(id -> new RewardGrantJournal.Key(
                RewardGrantJournal.Source.WORLD_CHEST, host.getUid(), "chest.3." + id)).toList();
        return Math.max(0, 3 - held - (int) RewardGrantJournal.completedWithoutItem(keys, incense));
    }

    boolean spend(Player host, SceneGroup data, int config) {
        if (config != gate || data.id != group) return false;
        for (int slot : configs) {
            SceneGadget g = data.gadgets.get(slot);
            if (g == null || !TYPE.equals(g.chestType)
                    || !GameData.getItemDataMap().containsKey(reward(slot, g.gadget_id))) return false;
        }
        var bag = host.getInventory();
        synchronized (bag) {
            int held = Math.min(3, bag.getItemCountById(incense));
            if (host.getLevel() < 45 || missingPieces(host, held) > 0) {
                host.dropMessage("Requires Adventure Rank 45 and three matching Remnant Incense Guides.");
                return false;
            }
            return held == 0 || bag.removeItem(incense, held);
        }
    }

    // The export has no fragment drop weights. Add a guaranteed piece to qualifying
    // regional chests, stopping at the stack limit or a permanently opened gate.
    public static int bonus(Player player, EntityGadget chest, String grade) {
        if (!"precious".equals(grade) && !"luxurious".equals(grade)) return 0;
        var scene = chest.getScene();
        if (scene.getId() != 3 || !SnezhnayaExploration.region(chest.getGroupId())
                || scene.getHost() != player) return 0;
        var pos = chest.getPosition();
        int area = WorldAreaIndex.forScene(3).level1AreaAt(pos.getX(), pos.getZ());
        for (var vault : values()) {
            if (vault.area != area || player.getInventory().getItemCountById(vault.incense) >= 3
                    || !GameData.getItemDataMap().containsKey(vault.incense)) continue;
            var group = scene.getScriptManager().getCachedGroupInstanceById(vault.group);
            if (group == null || !group.getCachedVariables().containsKey("szDone")) return vault.incense;
        }
        return 0;
    }

    public static Map<Integer, Integer> loot(EntityGadget chest) {
        var vault = forGroup(chest.getGroupId());
        var scene = chest.getScene();
        var instance = scene.getScriptManager().getGroupInstanceById(chest.getGroupId());
        int item = vault == null ? 0 : vault.reward(chest.getConfigId(), chest.getGadgetId());
        if (scene.getId() != 3 || item == 0 || instance == null
                || !instance.getCachedVariables().containsKey("szDone")
                || instance.isScriptGadgetDestroyed(chest.getConfigId())
                || chest.getState() == ChestLocked) throw new IllegalStateException("Unavailable vault pickup");
        return Map.of(item, 1);
    }
}
