package emu.grasscutter.game.battlepass;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.BattlePassMissionData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.*;
import emu.grasscutter.server.event.player.PlayerFinishBattlePassMission;
import emu.grasscutter.server.game.*;
import emu.grasscutter.server.packet.send.PacketBattlePassMissionUpdateNotify;
import emu.grasscutter.server.packet.send.PacketBeyondBattlePassMissionUpdateNotify;
import java.util.*;

public class BattlePassSystem extends BaseGameSystem {
    // GameServer is constructed before ResourceLoader.loadAll(). Index the definitions
    // on first use, and never retain an empty index during early startup.
    private volatile Map<WatcherTriggerType, List<BattlePassMissionData>> cachedTriggers;

    public BattlePassSystem(GameServer server) {
        super(server);
    }

    private Map<WatcherTriggerType, List<BattlePassMissionData>> getTriggers() {
        var index = cachedTriggers;
        if (index != null) return index;
        index = new EnumMap<>(WatcherTriggerType.class);
        for (var data : GameData.getBattlePassMissionDataMap().values()) {
            var trigger = data.getTriggerType();
            if (data.isValidRefreshType() && trigger != WatcherTriggerType.TRIGGER_NONE) {
                index.computeIfAbsent(trigger, ignored -> new ArrayList<>()).add(data);
            }
        }
        if (!index.isEmpty()) cachedTriggers = index;
        return index;
    }

    public void triggerMission(Player player, WatcherTriggerType triggerType) {
        triggerMission(player, triggerType, 0, 1);
    }

    public void triggerMission(
            Player player, WatcherTriggerType triggerType, int param, int progress) {
        if (progress <= 0 || player == null || player.getBattlePassManager() == null) return;
        List<BattlePassMissionData> triggerList = getTriggers().get(triggerType);

        if (triggerList == null || triggerList.isEmpty()) return;

        var pass = player.getBattlePassManager();
        var updated = new ArrayList<BattlePassMission>();
        for (BattlePassMissionData data : triggerList) {
            // Skip params check if param == 0
            if (param != 0
                    && (data.getMainParams() == null || !data.getMainParams().contains(param))) {
                continue;
            }

            // Get mission from player, if it doesnt exist, then we make one
            BattlePassMission mission = pass.loadMissionById(data.getId());

            boolean finished;
            synchronized (mission) {
                if (mission.isFinished()) continue;
                mission.addProgress(progress, data.getProgress());
                finished = mission.getProgress() >= data.getProgress();
                if (finished) mission.setStatus(BattlePassMissionStatus.MISSION_STATUS_FINISHED);
            }
            if (finished) new PlayerFinishBattlePassMission(player, mission).call();

            updated.add(mission);
        }
        if (updated.isEmpty()) return;

        pass.save();
        player.sendPacket(new PacketBattlePassMissionUpdateNotify(updated));
        try {
            player.sendPacket(new PacketBeyondBattlePassMissionUpdateNotify(updated));
        } catch (RuntimeException ignored) {
            // Beyond is optional. The normal BP notification is authoritative.
        }
    }
}
