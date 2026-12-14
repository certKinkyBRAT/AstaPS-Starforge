package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.tower.TowerLevelRecord;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.TowerFloorRecordChangeNotifyOuterClass.TowerFloorRecordChangeNotify;
import emu.grasscutter.net.proto.TowerFloorRecordOuterClass.TowerFloorRecord;

public class PacketTowerFloorRecordChangeNotify extends BasePacket {

    public PacketTowerFloorRecordChangeNotify(
            int floorId, int stars, boolean canEnterScheduleFloor) {
        this(floorId, stars, canEnterScheduleFloor, null);
    }

    public PacketTowerFloorRecordChangeNotify(
            int floorId, int stars, boolean canEnterScheduleFloor, TowerLevelRecord floorRecord) {
        super(PacketOpcodes.TowerFloorRecordChangeNotify);

        // Match the menu snapshot, including clears with no satisfied star conditions.
        var floor = floorRecord == null
                ? TowerFloorRecord.newBuilder().setFloorId(floorId).build()
                : PacketTowerAllDataRsp.toFloorProto(floorRecord);

        TowerFloorRecordChangeNotify proto =
                TowerFloorRecordChangeNotify.newBuilder()
                        .addTowerFloorRecordList(floor)
                        .setIsFinishedEntranceFloor(canEnterScheduleFloor)
                        .build();

        this.setData(proto);
    }
}
