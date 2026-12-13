package emu.grasscutter.game.battlepass;

import emu.grasscutter.GameConstants;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.BattlePassRewardData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.BattlePassRewardTagOuterClass;
import emu.grasscutter.net.proto.BattlePassRewardTakeOptionOuterClass;
import emu.grasscutter.net.proto.BattlePassScheduleOuterClass;
import emu.grasscutter.net.proto.BattlePassUnlockStatusOuterClass;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public final class BattlePassCompatHelper {
    public static final int SCHEDULE_ID = 6700;
    public static final int DEFAULT_PLAN = 1;
    public static final int BEYOND_SCHEDULE_ID = 6700;
    public static final int PLAN_SEGMENT_COUNT = 5;
    public static final int BEYOND_LEVEL = 30;
    public static final boolean DISABLE_UI = false;
    public static final boolean DISPLAY_TEST = false;
    public static final int DISPLAY_TEST_ROUND = 2;
    public static final boolean RESET_TAKEN_FOR_UI_CLAIM = false;
    public static final boolean AUTO_CLAIM_ON_LOGIN = false;
    private static final int[] BEYOND_ALL_DATA_PROBES =
            new int[] {
                28050, 28051, 28052, 28053, 28054, 28055, 28056, 28057, 28059, 28060, 28061, 28062,
                28063, 28064, 28065, 28066, 28067, 28068, 28069, 28070, 28071, 28072, 28073, 28074,
                28075, 28076, 28077, 28078, 28079, 28080, 28510, 28511, 28512, 28513, 28514, 28515,
                28516, 28517, 28518, 28519, 28520, 28522, 28523, 28524, 28525, 28526, 28527, 28528,
                28529, 28530, 28531, 28532, 28600, 28601, 28602, 28603, 28604, 28605, 28610, 28611,
                28612, 28613, 28614, 28615, 27980, 27981, 27982, 27983, 27984, 27985, 27986, 27987,
                27988, 27989, 27990, 6260, 6270, 6280, 6288, 6289, 6290, 6292, 6294, 6295, 6296,
                6297, 6298, 6299, 6300, 7090, 7100, 7105, 7108, 7109, 7111, 7112, 7113, 7114, 7115,
                7116, 7117, 7118, 7119, 7120, 25690, 25691, 25692, 25693, 25694, 25695, 25696,
                25697, 25699, 25700, 25701, 25702
            };
    private static final int[] BEYOND_CUR_UPDATE_PROBES =
            new int[] {
                28081, 28082, 28083, 28084, 28085, 28533, 28534, 28535, 28536, 28537, 6301, 7121,
                7122, 7123, 25703, 25704
            };
    private static final ConcurrentHashMap<Integer, Boolean> CLAIMED_THIS_SESSION =
            new ConcurrentHashMap();
    private static final ConcurrentHashMap<Integer, Boolean> PROBED_THIS_SESSION =
            new ConcurrentHashMap();
    private static final ConcurrentHashMap<Integer, Boolean> CLEARED_TAKEN_ONCE =
            new ConcurrentHashMap();
    private static final int WEAPON_SELECTION_BOX = 116002;
    private static final int GUIDES_OF_A_JOURNEY = 116016;
    private static final int PHILOSOPHIES_OF_A_JOURNEY = 116017;
    private static final int TRAVELING_BOUNTIES = 116018;
    private static final int REWARD_MULTIPLIER = 3;

    private BattlePassCompatHelper() {}

    public static int getSelectedPlan(Player player) {
        return player == null || player.getBattlePassManager() == null
                ? DEFAULT_PLAN
                : player.getBattlePassManager().getSelectedPlan();
    }

    public static void setSelectedPlan(Player player, int plan) {
        if (player != null && player.getBattlePassManager() != null) {
            var pass = player.getBattlePassManager();
            pass.setSelectedPlan(plan, pass.isAutoUsePlan());
        }
    }

    public static int rewardDataKey(BattlePassManager manager, int level) {
        return manager.getSelectedPlan() * 100 + level;
    }

    static int scaledCount(int itemId, int baseCount) {
        return switch (itemId) {
            case WEAPON_SELECTION_BOX, TRAVELING_BOUNTIES, GUIDES_OF_A_JOURNEY,
                    PHILOSOPHIES_OF_A_JOURNEY -> baseCount;
            default -> Math.multiplyExact(baseCount, REWARD_MULTIPLIER);
        };
    }

    // Plans offer alternatives in the same slot. A plan change must neither lose
    // a receipt nor let a second variant count in place of a missing bonus box.
    private static boolean claimedSlot(
            BattlePassManager manager, int level, boolean paid, int slot) {
        for (int plan = 1; plan <= 4; plan++) {
            var data = GameData.getBattlePassRewardDataMap().get(plan * 100 + level);
            if (data == null) continue;
            var ids = paid ? data.getPaidRewardIdList() : data.getFreeRewardIdList();
            if (ids == null || slot >= ids.size()) continue;
            var id = ids.get(slot);
            if (id == null || id <= 0) continue;
            var receipt = manager.getTakenRewards().get(id);
            if (receipt != null && receipt.getRewardId() == id && receipt.getLevel() == level
                    && receipt.isPaid() == paid) return true;
        }
        return false;
    }

    private static boolean claimedTrack(
            BattlePassManager manager, int level, boolean paid, List<Integer> ids) {
        if (ids == null) return false;
        boolean hasReward = false;
        for (int slot = 0; slot < ids.size(); slot++) {
            var id = ids.get(slot);
            if (id == null || id <= 0) continue;
            hasReward = true;
            if (!claimedSlot(manager, level, paid, slot)) return false;
        }
        return hasReward;
    }

    static boolean allUnlockedRewardsClaimed(BattlePassManager manager) {
        if (manager.getLevel() != GameConstants.BATTLE_PASS_MAX_LEVEL) return false;
        boolean paid = manager.isPaid();
        for (int level = 1; level <= GameConstants.BATTLE_PASS_MAX_LEVEL; level++) {
            var row = GameData.getBattlePassRewardDataMap().get(rewardDataKey(manager, level));
            if (row == null || !claimedTrack(manager, level, false, row.getFreeRewardIdList())
                    || (paid && !claimedTrack(manager, level, true, row.getPaidRewardIdList()))) {
                return false;
            }
        }
        return true;
    }

    static BattlePassUnlockStatusOuterClass.BattlePassUnlockStatus rewardStatus(
            BattlePassManager manager, int level, int rewardId) {
        if (level > 0 && level <= manager.getLevel() && rewardId > 0) {
            // The compatibility packets accept the reward plans present in the 7.2 tables.
            for (int plan = 1; plan <= 4; plan++) {
                var data = GameData.getBattlePassRewardDataMap().get(plan * 100 + level);
                if (data == null) continue;
                if (data.getFreeRewardIdList() != null
                        && data.getFreeRewardIdList().contains(rewardId)
                        && !claimedSlot(manager, level, false, data.getFreeRewardIdList().indexOf(rewardId))) {
                    return BattlePassUnlockStatusOuterClass.BattlePassUnlockStatus
                            .BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_FREE;
                }
                if (manager.isPaid()
                        && data.getPaidRewardIdList() != null
                        && data.getPaidRewardIdList().contains(rewardId)
                        && !claimedSlot(manager, level, true, data.getPaidRewardIdList().indexOf(rewardId))) {
                    return BattlePassUnlockStatusOuterClass.BattlePassUnlockStatus
                            .BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_PAID;
                }
            }
        }
        return BattlePassUnlockStatusOuterClass.BattlePassUnlockStatus
                .BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_INVALID;
    }

    public static void clearSession(int n) {
        CLAIMED_THIS_SESSION.remove(n);
        PROBED_THIS_SESSION.remove(n);
    }

    public static void clearPlayerState(int uid) {
        clearSession(uid);
        CLEARED_TAKEN_ONCE.remove(uid);
    }

    public static void clearBeyondProbe(int n) {
        PROBED_THIS_SESSION.remove(n);
    }

    public static int beginTime() {
        return SafeBattlePassSchedule.beginTime(java.time.Instant.now().getEpochSecond());
    }

    public static int endTime() {
        return SafeBattlePassSchedule.endTime(java.time.Instant.now().getEpochSecond());
    }

    public static BattlePassScheduleOuterClass.BattlePassSchedule buildSchedule(
            BattlePassManager battlePassManager) {
        return SafeBattlePassSchedule.build(battlePassManager);
    }

    public static void prepareClaimState(BattlePassManager battlePassManager) {}

    public static void ensureClaimReady(BattlePassManager battlePassManager) {
        if (battlePassManager == null || battlePassManager.getPlayer() == null) {
            // empty if block
        }
    }

    public static void claimAllAvailableOnce(BattlePassManager battlePassManager) {
        int n;
        if (battlePassManager != null
                && battlePassManager.getPlayer() != null
                && !Boolean.TRUE.equals(
                        CLAIMED_THIS_SESSION.putIfAbsent(
                                n = battlePassManager.getPlayer().getUid(), Boolean.TRUE))) {
            BattlePassCompatHelper.ensureClaimReady(battlePassManager);
            ArrayList<BattlePassRewardTakeOptionOuterClass.BattlePassRewardTakeOption> arrayList =
                    new ArrayList<
                            BattlePassRewardTakeOptionOuterClass.BattlePassRewardTakeOption>();
            for (int i = 1; i <= battlePassManager.getLevel() && i <= 50; ++i) {
                BattlePassRewardData battlePassRewardData =
                        (BattlePassRewardData)
                                GameData.getBattlePassRewardDataMap()
                                        .get(
                                                BattlePassCompatHelper.rewardDataKey(
                                                        battlePassManager, i));
                if (battlePassRewardData == null) continue;
                BattlePassCompatHelper.addOptions(
                        arrayList,
                        battlePassManager,
                        i,
                        battlePassRewardData.getFreeRewardIdList(),
                        false);
                BattlePassCompatHelper.addOptions(
                        arrayList,
                        battlePassManager,
                        i,
                        battlePassRewardData.getPaidRewardIdList(),
                        true);
            }
            if (arrayList.isEmpty()) {
                Grasscutter.getLogger()
                        .info("BattlePass auto-claim uid={} nothing left", (Object) n);
            } else {
                Grasscutter.getLogger()
                        .info(
                                "BattlePass auto-claim uid={} options={}",
                                (Object) n,
                                (Object) arrayList.size());
                try {
                    battlePassManager.takeReward(arrayList);
                } catch (Exception exception) {
                    CLAIMED_THIS_SESSION.remove(n);
                    Grasscutter.getLogger()
                            .error("BattlePass auto-claim failed uid=" + n, (Throwable) exception);
                }
            }
        }
    }

    private static void addOptions(
            List<BattlePassRewardTakeOptionOuterClass.BattlePassRewardTakeOption> list,
            BattlePassManager battlePassManager,
            int n,
            List<Integer> list2,
            boolean bl) {
        if (list2 != null) {
            for (int n2 : list2) {
                if (n2 <= 0 || battlePassManager.getTakenRewards().containsKey(n2)) continue;
                list.add(
                        BattlePassRewardTakeOptionOuterClass.BattlePassRewardTakeOption.newBuilder()
                                .setOptionIdx(1)
                                .setTag(
                                        BattlePassRewardTagOuterClass.BattlePassRewardTag
                                                .newBuilder()
                                                .setLevel(n)
                                                .setRewardId(n2)
                                                .setUnlockStatus(
                                                        bl
                                                                ? BattlePassUnlockStatusOuterClass
                                                                        .BattlePassUnlockStatus
                                                                        .BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_PAID
                                                                : BattlePassUnlockStatusOuterClass
                                                                        .BattlePassUnlockStatus
                                                                        .BattlePassUnlockStatus_BATTLE_PASS_UNLOCK_FREE)
                                                .build())
                                .build());
            }
        }
    }

    public static void probeBeyondNoSchedule(Player player) {}

    public static void logBuilt(Player player, String string) {
        Grasscutter.getLogger()
                .info(
                        "BattlePassCompat {} uid={} uiDisabled={} displayTest={} r{} schedule={}",
                        new Object[] {
                            string, player != null ? player.getUid() : 0, false, false, 2, 6700
                        });
    }

    public static void logMissions(Player player, int n) {
        Grasscutter.getLogger()
                .info(
                        "BattlePass missions seeded uid={} count={}",
                        (Object) (player != null ? player.getUid() : 0),
                        (Object) n);
    }
}
