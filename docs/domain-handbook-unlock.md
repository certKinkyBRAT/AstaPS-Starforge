# Domain handbook and discovery state (7.1)

AstaPS uses separate rules for the Adventurer Handbook, world-map discovery, and first-activation rewards.

- `DungeonEntryExcelConfigData.isShowInAdvHandbook` controls **listing** only. An absent flag means false.
- `DungeonEntryExcelConfigData.isDefaultOpen` describes the native entry's initial availability. It is not proof that the player discovered the point, and it does not grant teleport unlocks.
- `Player.unlockedScenePoints` records world-map discovery and can only change through normal unlock operations, quests, or explicit admin actions.
- `GetDailyDungeonEntryInfoRsp` reports `isQuickOpen` for discovered, available points. The 7.2 client displays Quick Challenge on an eligible locked Trounce row when the map-pin flag at tag 13 is clear. Solo players at Adventure Rank 40 or higher can challenge an eligible difficulty remotely before discovering its entrance. Dungeon `isPassed` reflects recorded dungeon completion.
- `DomainHandbookHelper` may synchronize known state to the client but never adds handbook entries to `unlockedScenePoints`.

Reward selection is server-owned in `rewards/transpoints.lcss`. A client activation request establishes eligibility for an independent pending reward (`pendingTransPointRewards`); `rewardedDungeonEntries` tracks successfully settled domain activations. Reward failures do not withdraw an already-unlocked point. See `docs/trans-point-rewards.md`.

## Existing player data

Older server revisions inserted handbook entries into the permanent `unlockedScenePoints` sets, often later saved by unrelated player actions. There is no provenance in those sets to distinguish these synthetic unlocks from genuine activations. This change stops new synthetic unlocks but **does not delete existing player discoveries**. Do not blindly clear old records; inspect specific accounts or verify the behavior with a fresh account.

The handbook includes undiscovered entries. Quick Challenge enters the arena without discovering its map point or awarding first-activation rewards.
