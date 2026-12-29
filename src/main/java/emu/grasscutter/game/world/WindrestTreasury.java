package emu.grasscutter.game.world;

import emu.grasscutter.data.GameData;
import emu.grasscutter.database.RewardGrantJournal;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.scripts.data.SceneGroup;
import java.util.*;

/** WidgetTreasureKey 121601, GadgetInteract 341, and the block 3009 equipment slots. */
public final class WindrestTreasury {
    private WindrestTreasury() {}

    public static final int GROUP = 133009016;
    static final int SEAL = 121601, GATE = 16001, CACHE = 16003;
    private static final int OPEN = 910677;
    static final Position PORT = new Position(3122.336f, 208.459f, -198.633f);
    static final Map<Integer, Integer> CONTENTS = Map.ofEntries(
            Map.entry(105006, 1),
            Map.entry(43513, 1), Map.entry(43523, 1), Map.entry(43533, 1),
            Map.entry(43543, 1), Map.entry(43553, 1),
            Map.entry(44513, 1), Map.entry(44523, 1), Map.entry(44533, 1),
            Map.entry(44543, 1), Map.entry(44553, 1));

    // The export omits the room and all coordinates. Use the port search point as
    // a reachable anchor and deliver all ten slots plus Dust as one journaled chest.
    public static void register(Map<Integer, SceneGroup> groups) {
        if (groups.containsKey(GROUP) || !groups.containsKey(133009076)) return;
        var entry = SceneGroup.of(GROUP);
        entry.pos = PORT.clone();
        groups.put(GROUP, entry);
    }

    public static final String SCRIPT = """
            gadgets = {
              {config_id=16001, gadget_id=70350081, pos={x=3122.336,y=208.459,z=-197.133},
               rot={x=0,y=0,z=0}, state=0},
              {config_id=16003, gadget_id=70211032, pos={x=3123.836,y=208.459,z=-198.633},
               rot={x=0,y=0,z=0}, state=101}
            }
            init_config={suite=1,end_suite=0,rand_suite=false}
            suites={{monsters={},gadgets={16001,16003},regions={},triggers={},rand_weight=100}}
            """;

    static boolean open(Player player) {
        return player.getQuestGlobalVariables().getOrDefault(OPEN, 0) == 1;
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

    static boolean unlock(Player player, SceneGroup group) {
        if (group.id != GROUP || group.gadgets.get(CACHE) == null
                || !"windrest".equals(group.gadgets.get(CACHE).chestType)
                || !CONTENTS.keySet().stream().allMatch(GameData.getItemDataMap()::containsKey))
            return false;
        var bag = player.getInventory();
        synchronized (bag) {
            if (open(player)) return true;
            int held = Math.min(2, bag.getItemCountById(SEAL));
            if (player.getLevel() < 45 || held < 2 && held + legacy(player) < 2) {
                player.dropMessage("Noblesse Secret Treasury requires Adventure Rank 45 and two Ancient Mondstadt Royal Seals.");
                return false;
            }
            if (held > 0 && !bag.removeItem(SEAL, held)) return false;
            player.getQuestGlobalVariables().put(OPEN, 1);
            player.save();
            return true;
        }
    }

    public static Map<Integer, Integer> loot(EntityGadget chest, Player player) {
        if (chest.getScene().getId() == 3 && chest.getScene().getHost() == player) {
            if (chest.getGroupId() == GROUP && chest.getConfigId() == CACHE && open(player))
                return CONTENTS;
            if (chest.getGroupId() == 133009360 && chest.getConfigId() == 360001) return Map.of(141279, 1);
            if (chest.getGroupId() == 133009361 && chest.getConfigId() == 361001) return Map.of(141280, 1);
        }
        throw new IllegalStateException("Invalid Windrest reward");
    }
}
