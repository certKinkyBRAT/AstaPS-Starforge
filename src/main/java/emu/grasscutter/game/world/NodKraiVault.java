package emu.grasscutter.game.world;

import emu.grasscutter.data.GameData;
import emu.grasscutter.database.RewardGrantJournal;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.scripts.data.SceneGroup;
import java.util.*;

import static emu.grasscutter.scripts.constants.ScriptGadgetState.ChestLocked;

/** WidgetTreasureKey and GadgetInteract 305-307, 331-333. */
public enum NodKraiVault {
    AREA70(70, 121284, 133602032, 73072020, 32001),
    // 133607097 has LevelDesign slots but no group or coordinates. Use the Hiisi Meeting Point.
    AREA71(71, 121285, 133608022, 73072021, 97001),
    AREA72(72, 121283, 133606084, 73072019, 84001),
    AREA73(73, 121450, 133611516, 73070146, 516001),
    AREA74(74, 121451, 133611133, 73070147, 133002),
    AREA75(75, 121452, 133611132, 73070148, 132002);

    final int area, seal, group, gate, config;
    static final int RELIC = 70217045, DUST = 73065008;

    NodKraiVault(int area, int seal, int group, int gate, int config) {
        this.area = area;
        this.seal = seal;
        this.group = group;
        this.gate = gate;
        this.config = config;
    }

    private static final NodKraiVault[] VAULTS = values();

    static NodKraiVault at(int group) {
        for (var v : VAULTS) if (v.group == group) return v;
        return null;
    }

    boolean open(Player p) {
        return p.getQuestGlobalVariables().getOrDefault(910700 + area, 0) == 1;
    }

    public static int bonus(Player p, EntityGadget chest, String grade) {
        if (chest.getScene().getId() != 3 || !NodKraiExploration.placed(chest)
                || !("precious".equals(grade) || "luxurious".equals(grade))) return 0;
        var loc = NodKraiLocations.site(chest.getGroupId(), chest.getConfigId());
        if (loc == null || loc.gadget() != chest.getGadgetId()) return 0;
        for (var vault : VAULTS)
            if (vault.area == loc.area() && !vault.open(p) && GameData.getItemDataMap().containsKey(vault.seal)
                    && p.getInventory().getItemCountById(vault.seal) < 3) return vault.seal;
        return 0;
    }

    // Credit only completed receipts for the same host's precious or luxurious chests.
    private long priorClaims(Player p) {
        var keys = NodKraiLocations.SITES.stream().filter(s -> s.area() == area && switch (s.gadget()) {
            case 70211021, 70211022, 70211031, 70211032, 70211121, 70211122,
                    70211131, 70211132, 70211150, 70211151 -> true;
            default -> false;
        }).map(s -> new RewardGrantJournal.Key(RewardGrantJournal.Source.WORLD_CHEST,
                p.getUid(), "chest.3." + s.group() + "." + s.config())).toList();
        return RewardGrantJournal.completedWithoutItem(keys, seal);
    }

    boolean unlock(Player p, SceneGroup data) {
        synchronized (p.getInventory()) {
            if (open(p)) return true;
            if (!ready(data)) return false;
            for (int i = -1; i < 10; i++) {
                int slot = i < 0 ? dustSlot() : firstSlot() + i;
                var cache = data.gadgets.get(slot);
                if (!"nod-vault".equals(cache.chestType)
                        || !GameData.getItemDataMap().containsKey(item(slot, cache.gadget_id))) return false;
            }
            int held = Math.min(3, p.getInventory().getItemCountById(seal));
            if (held < 3 && held + priorClaims(p) < 3
                    || held > 0 && !p.getInventory().removeItem(seal, held)) {
                p.dropMessage("This vault requires three local Evermoon Seals.");
                return false;
            }
            p.getQuestGlobalVariables().put(910700 + area, 1);
            p.save();
            return true;
        }
    }

    int dustSlot() { return config + 1; }
    int firstSlot() { return config / 1000 * 1000 + (area >= 74 ? 4 : 3); }

    boolean ready(SceneGroup data) {
        for (int i = -1; i < 10; i++) {
            int key = i < 0 ? dustSlot() : firstSlot() + i;
            var meta = data.gadgets.get(key);
            if (meta == null || meta.gadget_id != (i < 0 ? DUST : RELIC)
                    || meta.drop_id > 0 || meta.chest_drop_id > 0 || meta.boss_chest != null
                    || meta.drop_tag != null && !meta.drop_tag.isBlank()
                    || meta.chestType != null && !"nod-vault".equals(meta.chestType)
                    || !data.suites.getFirst().gadgets.contains(key)) return false;
        }
        return true;
    }

    void prepare(SceneGroup data) {
        if (this == AREA71 && !data.gadgets.containsKey(config)) {
            var point = data.gadgets.get(22001);
            if (point == null || point.gadget_id != 73065006) return;
            NatlanExploration.add(data, config, gate, point.pos.clone().addX(5));
        }
        var door = data.gadgets.get(config);
        if (door == null || door.gadget_id != gate) return;
        // Fill only missing slots, in two rows adjacent to the existing cache or door.
        var origin = data.gadgets.getOrDefault(dustSlot(), door).pos;
        for (int i = -1; i < 10; i++) {
            int key = i < 0 ? dustSlot() : firstSlot() + i;
            if (data.gadgets.containsKey(key)) continue;
            var pos = origin.clone().addX(i < 0 ? 2 : 1.5f * (i % 5 - 2)).addZ(i < 0 ? 1 : 3 + i / 5 * 2);
            NatlanExploration.add(data, key, i < 0 ? DUST : RELIC, pos);
        }
        if (!ready(data)) return;
        for (int i = -1; i < 10; i++) {
            var g = data.gadgets.get(i < 0 ? dustSlot() : firstSlot() + i);
            g.chestType = "nod-vault";
            g.state = ChestLocked;
            g.isOneoff = true;
        }
    }

    int item(int slot, int id) {
        if (slot == dustSlot() && id == DUST) return 105006;
        int n = slot - firstSlot();
        if (id != RELIC || n < 0 || n >= 10) throw new IllegalArgumentException("Unknown vault slot");
        return (area <= 72 ? 23781 : 23801) + n / 5 * 10 + n % 5;
    }

    public static Map<Integer, Integer> loot(EntityGadget chest, Player p) {
        var vault = at(chest.getGroupId());
        if (vault == null || !NodKraiExploration.placed(chest) || !vault.open(p)
                || chest.getState() == ChestLocked || chest.getScene().getHost() != p)
            throw new IllegalStateException("Closed Evermoon vault");
        return Map.of(vault.item(chest.getConfigId(), chest.getGadgetId()), 1);
    }
}
