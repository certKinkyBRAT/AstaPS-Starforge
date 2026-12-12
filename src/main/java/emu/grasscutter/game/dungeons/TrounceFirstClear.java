package emu.grasscutter.game.dungeons;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.dungeon.DungeonEntryData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.PlayerProgress;
import emu.grasscutter.game.props.ActionReason;
import java.util.Arrays;

/** First-clear materials are independent of repeatable weekly boss flower drops. */
public final class TrounceFirstClear {
    public static final int LOCKED = 1, READY = 2, TAKEN = 3;

    private TrounceFirstClear() {}

    public static DungeonEntryData find(int sceneId, int pointId) {
        for (var entry : GameData.getDungeonEntryDataMap().values()) {
            if (entry.getSceneId() == sceneId && entry.getDungeonEntryId() == pointId
                    && entry.getFirstPassRewardId() > 0) return entry;
        }
        return null;
    }

    public static int status(PlayerProgress progress, DungeonEntryData entry) {
        if (progress == null || !TrounceQuickChallenge.isListedTrounceEntry(entry)
                || entry.getFirstPassRewardId() <= 0 || entry.getFirstPassDungeonIds() == null)
            return 0;
        if (progress.hasClaimedTrounceEntry(entry.getId())) return TAKEN;
        // Each of Azhdaha's rotations has its own highest tier.
        return Arrays.stream(entry.getFirstPassDungeonIds())
                .anyMatch(id -> id > 0 && progress.getCompletedDungeons().contains(id)) ? READY : LOCKED;
    }

    public static boolean claim(Player player, DungeonEntryData entry) {
        var progress = player.getPlayerProgress();
        synchronized (progress) {
            if (status(progress, entry) != READY) return false;
            var data = GameData.getRewardDataMap().get(entry.getFirstPassRewardId());
            if (data == null || data.getRewardItemList() == null || data.getRewardItemList().isEmpty())
                return false;
            if (data.getRewardItemList().stream().anyMatch(item -> item.getCount() <= 0
                    || !GameData.getItemDataMap().containsKey(item.getId()))) return false;
            var items = data.getRewardItemList().stream().map(GameItem::new).toList();
            if (!player.getInventory().addItems(items, ActionReason.BossDungeonFirstPassReward)
                    .allAccepted()) return false;
            progress.recordTrounceClaim(entry.getId());
            player.save();
            return true;
        }
    }
}
