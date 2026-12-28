package emu.grasscutter.game.quest;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AvatarRenameInfoNotifyOuterClass.AvatarRenameInfoNotify;
import emu.grasscutter.net.proto.AvatarRenameInfoOuterClass.AvatarRenameInfo;
import emu.grasscutter.net.proto.QuestRenameAvatarReqOuterClass.QuestRenameAvatarReq;
import emu.grasscutter.net.proto.QuestRenameAvatarRspOuterClass.QuestRenameAvatarRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

/** AvatarRenameExcelConfigData row 1. This name belongs to the player even without avatar 75. */
public final class WandererRename {
    public static final int STEP = 303202;
    private WandererRename() {}

    public static boolean active(GameQuest quest) {
        return quest != null && quest.getSubQuestId() == STEP
                && quest.getState() == QuestState.QUEST_STATE_UNFINISHED
                && !quest.getMainQuest().isFinished() && QuestManager.isQuestVisible(quest);
    }

    static Retcode validate(Player player, QuestRenameAvatarReq req) {
        if (req.getRenameId() != 1 || !active(player.getQuestManager().getQuestById(STEP)))
            return Retcode.RET_RENAME_INVALID_QUEST_STATE;
        String name = req.getAvatarName();
        if (name.isBlank()) return Retcode.RET_NICKNAME_IS_EMPTY;
        if (name.codePointCount(0, name.length()) > 14) return Retcode.RET_NICKNAME_TOO_LONG;
        if (!name.matches("[\\p{L}\\p{M}\\p{N}_-]+")) return Retcode.RET_NICKNAME_WORD_ILLEGAL;
        if (player.getWandererName() != null && !name.equals(player.getWandererName()))
            return Retcode.RET_RENAME_INVALID_QUEST_STATE;
        return Retcode.RET_SUCC;
    }

    public static void handle(Player player, QuestRenameAvatarReq req) {
        Retcode result = validate(player, req);
        boolean commit = result == Retcode.RET_SUCC && !req.getIsCheck();
        if (commit) {
            player.setWandererName(req.getAvatarName());
            player.save();
        }
        var response = new BasePacket(PacketOpcodes.QuestRenameAvatarRsp);
        response.setData(QuestRenameAvatarRsp.newBuilder().setRenameId(req.getRenameId())
                .setIsCheck(req.getIsCheck()).setRetcode(result.getNumber())
                .setAvatarName(result == Retcode.RET_SUCC ? req.getAvatarName() : ""));
        player.sendPacket(response);
        if (commit) {
            notifyName(player);
            player.getQuestManager().queueEvent(QuestContent.QUEST_CONTENT_AVATAR_RENAME_COMPLETE, 1);
        }
    }

    public static void notifyName(Player player) {
        String name = player.getWandererName();
        if (name == null || name.isBlank()) return;
        var packet = new BasePacket(PacketOpcodes.AvatarRenameInfoNotify);
        packet.setData(AvatarRenameInfoNotify.newBuilder().addAvatarRenameList(
                AvatarRenameInfo.newBuilder().setAvatarId(10000075).setAvatarName(name)));
        player.sendPacket(packet);
    }
}
