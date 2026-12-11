package emu.grasscutter.data.excels.dungeon;

import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import emu.grasscutter.game.player.WeeklyBossClaimState;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import lombok.Getter;

@ResourceType(name = "DungeonRosterConfigData.json", optional = true)
public class DungeonRosterData extends GameResource {
    private static final DateTimeFormatter OPEN_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Getter private int id;
    private String openTimeStr;
    private int cycleTime;
    private RosterSlot[] rosterPool;
    private transient long openTime;
    private transient int[][] choices = new int[0][];

    private record RosterSlot(int[] dungeonList) {}

    @Override
    public void onLoad() {
        if (openTimeStr == null || cycleTime <= 0 || rosterPool == null) return;
        openTime =
                LocalDateTime.parse(openTimeStr, OPEN_TIME)
                        .atZone(WeeklyBossClaimState.SERVER_ZONE)
                        .toEpochSecond();
        choices =
                Arrays.stream(rosterPool)
                        .filter(slot ->
                                slot != null
                                        && slot.dungeonList() != null
                                        && slot.dungeonList().length > 0)
                        .map(RosterSlot::dungeonList)
                        .toArray(int[][]::new);
    }

    public int[] activeDungeons(Instant now) {
        if (choices.length == 0) return new int[0];
        long elapsed = Math.max(0, now.getEpochSecond() - openTime);
        return choices[(int) (elapsed / (60L * cycleTime) % choices.length)].clone();
    }
}
