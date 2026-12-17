package emu.grasscutter.game.battlepass;

import emu.grasscutter.net.proto.BattlePassCycleOuterClass.BattlePassCycle;
import emu.grasscutter.net.proto.BattlePassProductOuterClass.BattlePassProduct;
import emu.grasscutter.net.proto.BattlePassRewardPlanOption._BattlePassRewardPlanOption;
import emu.grasscutter.net.proto.BattlePassScheduleOuterClass.BattlePassSchedule;
import emu.grasscutter.net.proto.BattlePassUnlockStatusOuterClass.BattlePassUnlockStatus;
import emu.grasscutter.utils.GameDay;

import java.time.Instant;
import java.time.OffsetDateTime;

/** Builds the compatibility schedule with generated protobuf classes only. */
public final class SafeBattlePassSchedule {
    public static final int SCHEDULE_ID = 7300;
    private static final int WEEK = 7 * 86400;
    private static final int PERIOD = 30 * 86400;
    // Keep the shared pass start used by existing purchases (2026-11-30 04:00 UTC+8).
    private static final long ANCHOR = 1795982400L;

    static int beginTime(long now) {
        return beginTime(now, 0);
    }

    static int beginTime(long now, int personalStart) {
        long anchor = personalStart == 0 ? ANCHOR : personalStart;
        if (personalStart > 0 && now < anchor) return personalStart;
        return (int) (now - Math.floorMod(now - anchor, PERIOD));
    }

    static int endTime(long now) {
        return endForStart(beginTime(now));
    }

    static int endForStart(int begin) {
        return begin + PERIOD - 1;
    }

    private SafeBattlePassSchedule() {}

    public static BattlePassSchedule build(BattlePassManager battlePassManager) {
        return build(battlePassManager, Instant.now().getEpochSecond());
    }

    static BattlePassSchedule build(BattlePassManager battlePassManager, long now) {
        int level = battlePassManager != null ? battlePassManager.getLevel() : 0;
        int point = battlePassManager != null ? battlePassManager.getPoint() : 0;
        int cyclePoints = battlePassManager != null ? battlePassManager.getCyclePoints() : 0;
        boolean paid = battlePassManager != null && battlePassManager.isPaid();
        int plan =
                battlePassManager == null
                        ? BattlePassCompatHelper.DEFAULT_PLAN
                        : battlePassManager.getSelectedPlan();

        int begin = battlePassManager == null ? beginTime(now) : battlePassManager.periodAt(now);
        int end = endForStart(begin);
        int cycleStart = Math.max(begin, (int) GameDay.weeklyResetTime(now));
        int cycleEnd = Math.min(end, (int) GameDay.nextWeeklyResetTime(now) - 1);
        // Thirty days span five or six game weeks, including partial weeks at either end.
        int cycle = 1 + (int) ((cycleStart - GameDay.weeklyResetTime(begin)) / WEEK);

        BattlePassProduct product =
                BattlePassProduct.newBuilder()
                        // Legacy 6.x fields retained for clients that still read them.
                        .setNormalProductId("201")
                        .setExtraProductId("202")
                        .setUpgradeProductId("203")
                        .build();

        BattlePassSchedule.Builder builder =
                BattlePassSchedule.newBuilder()
                        .setProductInfo(product)
                        .setIsViewed(true)
                        .setIsExtraPaidRewardTaken(paid && battlePassManager.isChorus())
                        .setUnlockStatus(
                                paid
                                        ? BattlePassUnlockStatus
                                                .BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_PAID
                                        : BattlePassUnlockStatus
                                                .BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_FREE)
                        .setEndTime(end)
                        .setCurCycle(
                                BattlePassCycle.newBuilder()
                                        .setBeginTime(cycleStart)
                                        .setEndTime(cycleEnd)
                                        .setCycleIdx(cycle)
                                        .build())
                        .setScheduleId(SCHEDULE_ID)
                        .setBeginTime(begin)
                        .setLevel(level)
                        .setPaidPlatformFlags(paid ? 3 : 0)
                        .setCurCyclePoints(cyclePoints)
                        .setPoint(point);

        for (int i = 1; i <= BattlePassCompatHelper.PLAN_SEGMENT_COUNT; i++) {
            builder.addRewardPlanOptionList(
                    _BattlePassRewardPlanOption.newBuilder()
                            .setBattlePassPlan(plan)
                            .setTierId(i)
                            .setIsPlanLocked(false)
                            .build());
        }

        if (battlePassManager != null && battlePassManager.getTakenRewards() != null) {
            for (BattlePassReward reward : battlePassManager.getTakenRewards().values()) {
                if (reward == null || !paid && reward.isPaid()) continue;
                builder.addRewardTakenList(reward.toProto());
            }
        }
        return builder.build();
    }
}
