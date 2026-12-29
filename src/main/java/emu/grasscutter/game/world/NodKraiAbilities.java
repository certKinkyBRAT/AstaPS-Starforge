package emu.grasscutter.game.world;

import emu.grasscutter.GameConstants;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.AbilityControlBlockOuterClass.AbilityControlBlock;
import emu.grasscutter.net.proto.AbilityEmbryoOuterClass.AbilityEmbryo;
import emu.grasscutter.server.packet.send.PacketAbilityChangeNotify;
import emu.grasscutter.utils.Utils;
import java.util.*;

/** Exploration subset of WorldAreaConfigData and AbilityGroup.targetAbilities, in export order. */
public final class NodKraiAbilities {
    private NodKraiAbilities() {}
    private record Target(int profile, boolean team) {}
    private static final Map<Target, List<Integer>> GROUPS = new HashMap<>();
    private static final Map<Player, Integer> LAST = Collections.synchronizedMap(new WeakHashMap<>());

    static {
        for (var row : NodKraiLocations.rows("abilities")) {
            var key = new Target(Integer.parseInt(row[0]), row[1].equals("team"));
            GROUPS.computeIfAbsent(key, ignored -> new ArrayList<>()).add(Utils.abilityHash(row[2]));
        }
    }

    static int profile(int area) {
        return switch (area) {
            case 70, 71, 72 -> 70;
            case 73, 74, 75 -> 73;
            case 76 -> 76;
            default -> 0;
        };
    }

    private static int current(Player p) {
        var scene = p.getScene();
        if (scene == null || scene.getHost() != p) return 0;
        if (scene.getId() == 102) return 76;
        if (scene.getId() != 3 || p.getPosition().getZ() < 8000) return 0;
        var pos = p.getPosition();
        return profile(WorldAreaIndex.forScene(3).level1AreaAt(pos.getX(), pos.getZ()));
    }

    public static void append(Player p, AbilityControlBlock.Builder block, boolean team) {
        int profile = current(p);
        if (profile != 0) append(profile, block, team);
    }

    static void append(int profile, AbilityControlBlock.Builder block, boolean team) {
        for (int hash : GROUPS.getOrDefault(new Target(profile, team), List.of())) {
            if (block.getAbilityEmbryoListList().stream().anyMatch(e -> e.getAbilityNameHash() == hash)) continue;
            block.addAbilityEmbryoList(AbilityEmbryo.newBuilder()
                    .setAbilityId(block.getAbilityEmbryoListCount() + 1)
                    .setAbilityNameHash(hash).setAbilityOverrideNameHash(GameConstants.DEFAULT_ABILITY_NAME));
        }
    }

    static void refresh(Player p) {
        if (p.getSession() == null) return;
        int next = current(p);
        int previous = LAST.getOrDefault(p, 0);
        if (previous == next) return;
        LAST.put(p, next);
        var team = p.getTeamManager();
        for (var avatar : team.getActiveTeam())
            if (avatar != null) p.sendPacket(new PacketAbilityChangeNotify(avatar));
        if (team.getEntity() != null)
            p.sendPacket(new PacketAbilityChangeNotify(team.getEntity().getId(), team.getAbilityControlBlock()));
    }
}
