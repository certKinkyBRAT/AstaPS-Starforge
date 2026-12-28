package emu.grasscutter.game.quest;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.MiscRenameData._MiscRenameData;
import emu.grasscutter.net.proto.MiscRenameDataNotify._MiscRenameDataNotify;
import emu.grasscutter.net.proto.MiscRenameInfo._MiscRenameInfo;

/** Initial naming only. Item-based renames are a separate transaction. */
public final class SaurianName {
    public static final int ID = 2;
    public static final int STEP = 7500007;

    private SaurianName() {}

    public static boolean choose(Player player, int id, String name, boolean checkOnly) {
        if (id != ID || !QuestManager.isQuestingActive() || name == null || name.isBlank()
                || name.codePointCount(0, name.length()) > 14
                || name.codePoints().anyMatch(c -> Character.isISOControl(c) || c == '<' || c == '>'))
            return false;
        synchronized (player) {
            var step = player.getQuestManager().getQuestById(STEP);
            if (step == null || step.getState() != QuestState.QUEST_STATE_UNFINISHED
                    || step.getMainQuest().isFinished() || player.getSaurianName() != null) return false;
            if (!checkOnly) {
                player.setSaurianName(name);
                player.save();
            }
        }
        return true;
    }

    public static void sync(Player player) {
        if (player.getSaurianName() == null) return;
        var packet = new BasePacket(PacketOpcodes._MiscRenameDataNotify);
        packet.setData(_MiscRenameDataNotify.newBuilder().setMiscRenameData(
                _MiscRenameData.newBuilder().addMiscRenameInfoList(
                        _MiscRenameInfo.newBuilder().setRenameId(ID).setName(player.getSaurianName()))));
        player.sendPacket(packet);
    }
}
