package emu.grasscutter.game.player;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.net.proto.AbilityScalarValueEntryOuterClass.AbilityScalarValueEntry;
import emu.grasscutter.net.proto.AbilityStringOuterClass.AbilityString;
import emu.grasscutter.server.packet.send.PacketAvatarSkillInfoNotify;
import emu.grasscutter.utils.Utils;
import it.unimi.dsi.fastutil.ints.Int2IntArrayMap;

/** The client owns absorption. Mirror its selection without sending a stale zero back. */
public final class DiveSkills {
    static final String AVATAR = "_ABILITY_WhiteBox_Dive";
    static final String TEAM = "_ABILITY_WhiteBox_Dive_Team";

    private DiveSkills() {}

    public static boolean isSelection(String key) {
        return AVATAR.equals(key) || TEAM.equals(key);
    }

    static boolean matches(AbilityString key, String name) {
        return name.equals(key.getStr()) || (key.hasHash() && key.getHash() == Utils.abilityHash(name));
    }

    // ConfigAbility_Activity_Absorb_Shoot, ActivityAbility_Absorb_SwitchSkills.
    static int skill(int selection) {
        return switch (selection) {
            case 1 -> 20059;
            case 2 -> 20050;
            case 3 -> 20062;
            case 4 -> 20060;
            case 5 -> 20063;
            default -> 0;
        };
    }

    static PacketAvatarSkillInfoNotify skillInfo(long guid) {
        var charges = new Int2IntArrayMap();
        charges.put(20046, 1);
        for (int i = 1; i <= 5; i++) charges.put(skill(i), i == 2 ? 2 : 1);
        charges.put(20061, 1); // Jellyfish detonation.
        return new PacketAvatarSkillInfoNotify(guid, charges);
    }

    public static boolean observe(Player player, GameEntity entity, AbilityScalarValueEntry entry,
            boolean clear) {
        if (entity == null || !DiveAbilityHelper.isAttached(player)) return false;
        var party = player.getTeamManager();
        boolean team = entity == party.getEntity();
        if (!matches(entry.getKey(), team ? TEAM : AVATAR)) return false;
        var current = party.getCurrentAvatarEntity();
        if (current == null || (!team && entity != current)) return false;
        float value = clear ? 0 : entry.getFloatValue();
        if (value != (int) value || value < 0 || value > 5) return false;
        var key = team ? TEAM : AVATAR;
        var previous = entity.getGlobalAbilityValues().put(key, value);
        if (value > 0 && (previous == null || previous != value)) {
            player.sendPacket(skillInfo(current.getAvatar().getGuid()));
            Grasscutter.getLogger().info("Fontaine absorption uid={} skill={} source={}",
                    player.getUid(), skill((int) value), team ? "team" : "avatar");
        }
        return true;
    }

    public static int selected(EntityAvatar avatar) {
        var player = avatar.getPlayer();
        var team = player.getTeamManager();
        if (!DiveAbilityHelper.isAttached(player) || team.getCurrentAvatarEntity() != avatar) return 0;
        var choice = avatar.getGlobalAbilityValues().get(AVATAR);
        if (choice == null && team.getEntity() != null)
            choice = team.getEntity().getGlobalAbilityValues().get(TEAM);
        return choice == null ? 0 : choice.intValue();
    }

    static void clearSelection(Player player) {
        var team = player.getTeamManager();
        if (team.getEntity() != null) team.getEntity().getGlobalAbilityValues().remove(TEAM);
        for (var avatar : team.getActiveTeam()) {
            if (avatar != null) avatar.getGlobalAbilityValues().remove(AVATAR);
        }
        // Server-created absorption followers have no automatic KillSelf on surfacing.
        var scene = player.getScene();
        if (scene != null) {
            scene.getEntities().values().stream()
                    .filter(e -> e instanceof EntityGadget g && g.getGadgetId() == 40034001
                            && g.getOwner() instanceof EntityAvatar a && a.getPlayer() == player)
                    .toList().forEach(scene::removeEntity);
        }
    }
}
