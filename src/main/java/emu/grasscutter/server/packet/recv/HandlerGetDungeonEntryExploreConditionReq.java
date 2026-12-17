package emu.grasscutter.server.packet.recv;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.dungeons.DungeonDiscovery;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.DungeonEntryBlockReasonOuterClass.DungeonEntryBlockReason;
import emu.grasscutter.net.proto.GetDungeonEntryExploreConditionReqOuterClass.GetDungeonEntryExploreConditionReq;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketDungeonEntryToBeExploreNotify;
import emu.grasscutter.server.packet.send.PacketGetDungeonEntryExploreConditionRsp;

@Opcodes(PacketOpcodes.GetDungeonEntryExploreConditionReq)
public class HandlerGetDungeonEntryExploreConditionReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = GetDungeonEntryExploreConditionReq.parseFrom(payload);

        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        var entry = GameData.getDungeonEntryDataMap().get(req.getDungeonEntryConfigId());
        var player = session.getPlayer();
        if (entry == null
                || entry.getSceneId() != req.getSceneId()
                || entry.getDungeonEntryId() != req.getPointId()
                || player.isScenePointForceLocked(req.getSceneId(), req.getPointId())
                || player.isScenePointHidden(req.getSceneId(), req.getPointId())) {
            session.send(
                    new PacketGetDungeonEntryExploreConditionRsp(
                            Retcode.RET_DUNGEON_ENTER_FAIL, null, 0).buildHeader(sequence));
            return;
        }

        var block = DungeonDiscovery.blockedBy(player, entry);
        var response = switch (block) {
            case LEVEL -> new PacketGetDungeonEntryExploreConditionRsp(
                    Retcode.RET_SUCC,
                    DungeonEntryBlockReason.DungeonEntryBlockReason_DUNGEON_ENTRY_REASON_LEVEL,
                    entry.getLevelCondition());
            case QUEST -> new PacketGetDungeonEntryExploreConditionRsp(
                    Retcode.RET_SUCC,
                    DungeonEntryBlockReason.DungeonEntryBlockReason_DUNGEON_ENTRY_REASON_QUEST,
                    entry.getQuestCondition());
            case NONE -> new PacketGetDungeonEntryExploreConditionRsp(Retcode.RET_SUCC, null, 0);
        };
        session.send(response.buildHeader(sequence));
        if (block == DungeonDiscovery.Block.NONE) {
            session.send(new PacketDungeonEntryToBeExploreNotify(
                    req.getPointId(), req.getSceneId(), req.getDungeonEntryConfigId()));
        }
    }
}
