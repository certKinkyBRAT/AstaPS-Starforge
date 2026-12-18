package emu.grasscutter.data.excels;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.data.*;
import emu.grasscutter.game.battlepass.SafeBattlePassSchedule;
import emu.grasscutter.game.props.*;
import emu.grasscutter.net.proto.BattlePassMissionOuterClass.BattlePassMission.MissionStatus;
import java.util.*;
import java.util.stream.Collectors;
import lombok.Getter;

@ResourceType(name = {"BattlePassMissionExcelConfigData.json"})
@Getter
public class BattlePassMissionData extends GameResource {
    @Getter private int id;

    private int addPoint;
    private int rewardId;
    private int scheduleId;
    private int progress;
    private TriggerConfig triggerConfig;
    private BattlePassMissionRefreshType refreshType;

    private transient Set<Integer> mainParams;

    public WatcherTriggerType getTriggerType() {
        return triggerConfig == null
                ? WatcherTriggerType.TRIGGER_NONE
                : triggerConfig.getTriggerType();
    }

    public boolean isCycleRefresh() {
        return getRefreshType() == null
                || getRefreshType()
                        == BattlePassMissionRefreshType.BATTLE_PASS_MISSION_REFRESH_DAILY
                || getRefreshType()
                        == BattlePassMissionRefreshType
                                .BATTLE_PASS_MISSION_REFRESH_CYCLE_CROSS_SCHEDULE;
    }

    public boolean isWeekly() {
        return refreshType == BattlePassMissionRefreshType.BATTLE_PASS_MISSION_REFRESH_CYCLE_CROSS_SCHEDULE
                || refreshType == BattlePassMissionRefreshType.BATTLE_PASS_MISSION_REFRESH_CYCLE;
    }

    /** Repeat only these objectives, without changing their tab or weekly EXP accounting. */
    public boolean repeatsAfterClaim() {
        if (refreshType == BattlePassMissionRefreshType.BATTLE_PASS_MISSION_REFRESH_SCHEDULE
                && scheduleId == SafeBattlePassSchedule.SCHEDULE_ID) {
            // The 12-star Abyss objective changes ID between schedules (40013 -> 40413).
            return id == 40012 // Act 8
                    || (progress == 12 && getTriggerType() == WatcherTriggerType.TRIGGER_TOWER_STARS_NUM);
        }
        return switch (id) {
            // Bosses, domains, Ley Lines and Trounce Domains.
            case 73003, 73008, 73009, 73020 -> isWeekly();
            default -> false;
        };
    }

    public boolean isValidRefreshType() {
        // Skip realm currency, furnishing, traveling salesman and weekly TCG challenges
        // in the login list, event index, updates and claim validation.
        if (id == 73017 || id == 73018 || id == 73019 || id == 73021) return false;
        return isCycleRefresh() || getScheduleId() == SafeBattlePassSchedule.SCHEDULE_ID;
    }

    @Override
    public void onLoad() {
        if (triggerConfig != null && triggerConfig.isResinConsumption()) {
            this.mainParams = Set.of(106);
        } else if (triggerConfig != null
                && triggerConfig.paramList != null
                && triggerConfig.paramList.length > 0) {
            var params = getTriggerConfig().getParamList()[0];
            if ((params != null) && !params.isEmpty()) {
                this.mainParams =
                        Arrays.stream(params.split("[:;,]"))
                                .filter(s -> s.matches("\\d+"))
                                .map(Integer::parseInt)
                                .collect(Collectors.toSet());
            }
        }
    }

    public emu.grasscutter.net.proto.BattlePassMissionOuterClass.BattlePassMission toProto() {
        var protoBuilder =
                emu.grasscutter.net.proto.BattlePassMissionOuterClass.BattlePassMission
                        .newBuilder();

        protoBuilder
                .setMissionId(getId())
                .setTotalProgress(this.getProgress())
                .setRewardBattlePassPoint(this.getAddPoint())
                .setMissionStatus(MissionStatus.MissionStatus_MISSION_UNFINISHED)
                .setMissionType(
                        this.getRefreshType() == null ? 0 : this.getRefreshType().getValue());

        return protoBuilder.build();
    }

    @Getter
    public static class TriggerConfig {
        @SerializedName("triggerType")
        private String triggerName;

        private String[] paramList;

        public WatcherTriggerType getTriggerType() {
            if ("TRIGGER_ANY_RANK_LEVEL_RELIQUARY_UPGRADE_LEVEL".equals(triggerName)) {
                return WatcherTriggerType.TRIGGER_ANY_RELIQUARY_UPGRADE;
            }
            if ("TRIGGER_TOWER_STARS_NUM_CROSS_BP_SCHEDULE".equals(triggerName)) {
                return WatcherTriggerType.TRIGGER_TOWER_STARS_NUM;
            }
            // The authored resin watcher subscribes to the server's original-resin spending event.
            return isResinConsumption()
                    ? WatcherTriggerType.TRIGGER_COST_MATERIAL
                    : WatcherTriggerType.getTypeByName(triggerName);
        }

        private boolean isResinConsumption() {
            return "TRIGGER_CONSUME_RESIN".equals(triggerName);
        }
    }
}
