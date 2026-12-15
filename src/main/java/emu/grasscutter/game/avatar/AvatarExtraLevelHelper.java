package emu.grasscutter.game.avatar;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AvatarExtraLevelNotifyOuterClass.AvatarExtraLevelNotify;
import emu.grasscutter.net.proto.AvatarInfoOuterClass.AvatarInfo;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.packet.send.PacketAvatarExtraLevelUpgradeRsp;
import emu.grasscutter.server.packet.send.PacketAvatarPropNotify;

/** Paid level increases after the last ordinary ascension. */
public final class AvatarExtraLevelHelper {
    private static final int FINAL_ASCENSION = 6;
    private static final int STELLA = 104300;

    private AvatarExtraLevelHelper() {}

    public static void applyAvatarInfoExtraLevel(AvatarInfo.Builder builder, Avatar avatar) {
        if (avatar.getPromoteLevel() < FINAL_ASCENSION) return;
        int level = avatar.getLevel();
        builder.setJMFFNNBEHGG(tier(level));
        builder.setLDHKKNPGIMH(level >= 95 ? 100 : level >= 90 ? 95 : 90);
    }

    private static int tier(int level) {
        return level >= 100 ? 2 : level >= 95 ? 1 : 0;
    }

    public static void handleRequest(Player player, long guid, int target) {
        var avatar = player.getAvatars().getAvatarByGuid(guid);
        if (avatar == null || avatar.isTrialAvatar() || avatar.getPlayer() != player) {
            player.sendPacket(new PacketAvatarExtraLevelUpgradeRsp(
                    guid, 0, 0, Retcode.RET_CAN_NOT_FIND_AVATAR_VALUE));
            return;
        }
        // Check the requested step and debit it under the same lock. A duplicate 95
        // request arriving after the first save must never buy the 100 step.
        synchronized (avatar) {
            int before = avatar.getLevel();
            var result = upgrade(player, avatar, target);
            Grasscutter.getLogger().info(
                    "AvatarExtraLevel avatar={} level={} requested={} result={} now={}",
                    avatar.getAvatarId(), before, target, result, avatar.getLevel());
            player.sendPacket(new PacketAvatarExtraLevelUpgradeRsp(
                    guid, before, avatar.getLevel(), result.getNumber()));
        }
    }

    /** The existing avatar extralevel command buys just the next step. */
    public static boolean upgradeAvatar(Player player, Avatar avatar) {
        if (player == null || avatar == null || avatar.getPlayer() != player || avatar.isTrialAvatar()) {
            return false;
        }
        synchronized (avatar) {
            return upgrade(player, avatar, avatar.getLevel() + 5) == Retcode.RET_SUCC;
        }
    }

    private static Retcode upgrade(Player player, Avatar avatar, int target) {
        int level = avatar.getLevel();
        if (avatar.getPromoteLevel() != FINAL_ASCENSION || avatar.getAvatarData() == null
                || (level != 90 && level != 95)) {
            return Retcode.RET_AVATAR_EXTRA_LEVEL_UPGRADE_LEVEL_NOT_MATCH;
        }
        var promotion = GameData.getAvatarPromoteData(
                avatar.getAvatarData().getAvatarPromoteId(), FINAL_ASCENSION);
        var step = GameData.getAvatarExtraLevelDataMap().get(level);
        if (promotion == null || promotion.getUnlockMaxLevel() != 90
                || step == null || step.getToLevel() != level + 5) {
            return Retcode.RET_FAIL;
        }
        int next = step.getToLevel();
        if (target != next && target != tier(next)) {
            return Retcode.RET_AVATAR_EXTRA_LEVEL_UPGRADE_LEVEL_NOT_MATCH;
        }
        var costs = step.getCostItems();
        if (costs == null || costs.size() != 1 || costs.getFirst() == null
                || costs.getFirst().getId() != STELLA || costs.getFirst().getCount() <= 0) {
            return Retcode.RET_FAIL;
        }
        if (!player.getInventory().payItems(costs)) {
            return Retcode.RET_ITEM_COUNT_NOT_ENOUGH;
        }

        avatar.setLevel(next);
        avatar.setExp(0);
        avatar.recalcStats(true);
        avatar.save();
        player.sendPacket(new PacketAvatarPropNotify(avatar));
        var notify = new BasePacket(PacketOpcodes.AvatarExtraLevelNotify);
        notify.setData(AvatarExtraLevelNotify.newBuilder()
                .setAvatarGuid(avatar.getGuid())
                .setExtraLevel(tier(next))
                .setEntityId(avatar.getEntityId()));
        player.sendPacket(notify);
        return Retcode.RET_SUCC;
    }
}
