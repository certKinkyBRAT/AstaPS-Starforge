package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.tower.TowerSystem.ScheduleWindow;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.TowerBriefDataNotifyOuterClass.TowerBriefDataNotify;
import emu.grasscutter.utils.helpers.DateHelper;

public final class PacketTowerBriefDataNotify extends BasePacket {
    public PacketTowerBriefDataNotify(int scheduleId, ScheduleWindow window, boolean entranceCleared) {
        this(scheduleId, window, entranceCleared, 0, 0, 0);
    }

    public PacketTowerBriefDataNotify(
            int scheduleId, ScheduleWindow window, boolean entranceCleared,
            int lastFloor, int lastChamber, int stars) {
        super(PacketOpcodes.TowerBriefDataNotify);
        var data = TowerBriefDataNotify.newBuilder()
                .setTowerScheduleId(scheduleId)
                .setLastFloorIndex(lastFloor)
                .setLastLevelIndex(lastChamber)
                .setTotalStarNum(stars)
                .setIsFinishedEntranceFloor(entranceCleared)
                .setScheduleStartTime(DateHelper.getUnixTime(window.startTime()));
        if (emu.grasscutter.game.tower.TowerSystem.hasResetDeadline()) {
            data.setNextScheduleChangeTime(DateHelper.getUnixTime(window.endTime()));
        }
        setData(data.build());
    }
}
