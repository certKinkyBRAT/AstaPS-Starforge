package emu.grasscutter.game.battlepass;

import static emu.grasscutter.net.proto.BattlePassUnlockStatusOuterClass.BattlePassUnlockStatus.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.GameConstants;
import org.junit.jupiter.api.Test;

class BattlePassPurchaseTest {
    @Test
    void purchaseQuotesUseCurrentLevelRatherThanRequestedLevel() {
        assertEquals(
                new BattlePassManager.LevelPurchase(5, 5 * GameConstants.BATTLE_PASS_LEVEL_PRICE),
                BattlePassManager.quoteLevelPurchase(10, 5));
        assertEquals(
                new BattlePassManager.LevelPurchase(2, 2 * GameConstants.BATTLE_PASS_LEVEL_PRICE),
                BattlePassManager.quoteLevelPurchase(48, 10));
        assertEquals(
                new BattlePassManager.LevelPurchase(50, 50 * GameConstants.BATTLE_PASS_LEVEL_PRICE),
                BattlePassManager.quoteLevelPurchase(0, Integer.MAX_VALUE));
    }

    @Test
    void invalidAndMaximumLevelPurchasesAreRejected() {
        var zero = new BattlePassManager.LevelPurchase(0, 0);
        assertEquals(zero, BattlePassManager.quoteLevelPurchase(50, 5));
        assertEquals(zero, BattlePassManager.quoteLevelPurchase(51, 5));
        assertEquals(zero, BattlePassManager.quoteLevelPurchase(-1, 5));
        assertEquals(zero, BattlePassManager.quoteLevelPurchase(10, 0));
        assertEquals(zero, BattlePassManager.quoteLevelPurchase(10, -10));
    }

    @Test
    void hymnIsAlwaysActiveWithoutGrantingChorus() throws Exception {
        var bp = new BattlePassManager();
        assertTrue(bp.isPaid());
        assertFalse(bp.isChorus());
        for (long now : new long[]{1795982400L, 1795982400L + 30L * 86400, 1795982400L + 60L * 86400}) {
            var schedule = SafeBattlePassSchedule.build(bp, now);
            assertEquals(BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_PAID, schedule.getUnlockStatus());
            assertEquals(3, schedule.getPaidPlatformFlags());
            assertFalse(schedule.getIsExtraPaidRewardTaken());
            assertEquals(0, schedule.getLevel());
        }
        var beyond = emu.grasscutter.net.proto.BeyondBattlePassAllDataNotify
                ._BeyondBattlePassAllDataNotify.parseFrom(BeyondBattlePassWireEncoder.encodeAllDataNotify(bp));
        assertEquals(2, beyond.getCurSchedule().getUnlockStatusValue());
        assertFalse(beyond.getCurSchedule().getIsExtraPaidRewardTaken());
    }
}
