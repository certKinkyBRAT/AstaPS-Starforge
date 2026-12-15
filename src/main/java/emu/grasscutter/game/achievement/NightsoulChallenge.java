package emu.grasscutter.game.achievement;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.server.packet.send.PacketWatcherChangeNotify;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Natlan totems have three distinct combat objectives, each with a threshold of one. */
public enum NightsoulChallenge {
    ICHCAHUIPILLI(26260601, 82241),
    TLATZACUILOTL(25515101, 82238),
    ATLATL(26260401, 82247),
    CIHUACOATL(25515301, 82232),
    HE_NEVER_DIES(28022601, 82235),
    CHIMALLI(26260501, 82244),
    TUPAYO(26260701, 82266),
    POTAPO(26261001, 82263),
    DAWNSTAR(26240301, 82260),
    IRONBEARD(25516201, 82269),
    TUPU(26261201, 82291),
    REJI(25515601, 82288);

    static final int ALL_TOTEMS = 81578;
    private static final Map<Integer, NightsoulChallenge> BY_TIER = new HashMap<>();
    static {
        for (var trial : values()) {
            for (int id = trial.defeat; id <= trial.defeat + 2; id++) BY_TIER.put(id, trial);
        }
    }

    public final int monster;
    public final int defeat;

    NightsoulChallenge(int monster, int defeat) {
        this.monster = monster;
        this.defeat = defeat;
    }

    static boolean handles(int id) {
        return id == ALL_TOTEMS || BY_TIER.containsKey(id);
    }

    static boolean shouldWatch(Achievements achievements, int id) {
        if (id == ALL_TOTEMS) return false;
        var trial = BY_TIER.get(id);
        return trial == null || trial.next(achievements) == id;
    }

    public int next(Achievements achievements) {
        for (int id = defeat; id <= defeat + 2; id++) {
            if (!achievements.isFinished(id)) return id;
        }
        return 0;
    }

    // Finished and already claimed defeats both count. Reconcile older saves on login too.
    static void checkAll(Achievements achievements) {
        if (achievements.isFinished(ALL_TOTEMS)) return;
        for (var trial : values()) {
            if (!achievements.isFinished(trial.defeat)) return;
        }
        achievements.grant(ALL_TOTEMS);
    }

    public void complete(Player player, int id) {
        var achievements = player.getAchievements();
        synchronized (achievements) {
            if (id == 0 || id != next(achievements)) return;
            achievements.grant(id);
            if (!achievements.isFinished(id)) return;
            if (id == defeat) checkAll(achievements);
            Grasscutter.getLogger().info("Nightsoul achievement uid={} tier={} allTotems={}",
                    player.getUid(), id, achievements.isFinished(ALL_TOTEMS));
            int next = next(achievements);
            player.sendPacket(new PacketWatcherChangeNotify(
                    next == 0 ? List.of() : List.of(next), List.of(id)));
        }
    }
}
