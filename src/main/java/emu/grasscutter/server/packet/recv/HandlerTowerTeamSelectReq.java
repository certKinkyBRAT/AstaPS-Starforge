package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.tower.TowerAbyssFix;
import emu.grasscutter.game.tower.TowerSystem;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TowerTeamSelectRspOuterClass.TowerTeamSelectRsp;
import emu.grasscutter.server.packet.send.PacketTowerAllDataRsp;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.TowerTeamOuterClass;
import emu.grasscutter.net.proto.TowerTeamSelectReqOuterClass.TowerTeamSelectReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketTowerTeamSelectRsp;

@Opcodes(PacketOpcodes.TowerTeamSelectReq)
public class HandlerTowerTeamSelectReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        TowerTeamSelectReq req = TowerTeamSelectReq.parseFrom(payload);

        var towerTeams =
                req.getTowerTeamListList().stream()
                        .map(TowerTeamOuterClass.TowerTeam::getAvatarGuidListList)
                        .toList();

        var player = session.getPlayer();
        var tower = player.getTowerManager();
        synchronized (tower) {
            if (TowerSystem.ordered() && (!tower.getRecordMap().containsKey(req.getFloorId())
                    || !TowerSystem.getScheduleFloors(tower.getCurrentSchedule()).contains(req.getFloorId()))) {
                var response = new BasePacket(PacketOpcodes.TowerTeamSelectRsp);
                response.setData(TowerTeamSelectRsp.newBuilder().setRetcode(Retcode.RET_TOWER_FLOOR_NOT_OPEN_VALUE));
                session.send(response);
                session.send(new PacketTowerAllDataRsp(player.getServer().getTowerSystem(), tower));
                return;
            }
            if (!TowerAbyssFix.isInTowerDungeon(player)) TowerAbyssFix.rememberEntry(player);
            tower.teamSelect(req.getFloorId(), towerTeams);
        }

        session.send(new PacketTowerTeamSelectRsp());
    }
}
