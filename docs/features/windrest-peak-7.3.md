# Windrest Peak in 7.3

Scene 3, Mondstadt area 77. Checked against AstaPS-Resource `0dbdecb1a`. The group exports consist of placements. The fallback applies to single suites without triggers or regions and preserves explicit drop metadata.

## Playtest route

- Enter Windrest Peak from the south. Check the Harpastum prompt, chain to another anchor, launch and leave the area. The server adds and removes the four team abilities from `DynamicAbility_V6_5_QuickMove_Team`. The client handles motion.
- In Dornman Port, shoot the five targets near (3021, 249, -188). The first hit starts a 45-second timer. Let it expire and check that the targets reset. Hit every target to open the reward. The balloon tree at (2962, 246, -248) has three targets.
- At the eleven trial tablets, choose Start and collect each visible particle. The replacement courses allow 45 seconds. For the Millhaven chest at (3463, 221, -220), use Anemo on the three outer monuments and then the middle one. Cross 25 markers in 100 seconds. Hit the center again after a timeout. The six practice targets near (3492, 230, -193) unlock the nearby common chest.
- At the three Seelie starts, clear the dig site (2898, 232, -646), cage (2995, 252, -712) and hot pot (3019, 220, -943). Use the dig and cage controls and approach the pot. Follow each Seelie to its own court. Routes use bends from 300900032, 300900034 and 300900036. The final return removes the water platform. Defeat both Ruin machines in group 133009146 to unlock two Exquisite and one Luxurious chest.
- Open two Precious or Luxurious chests. The server guarantees one Ancient Mondstadt Royal Seal per eligible chest up to two. At AR45, use the operator by the port search point (3122, 208, -197). Old completed receipts without seals count toward the requirement. The operator should disappear and reveal Dust of Enlightenment and two rows of five artifacts from five-star sets 15043 and 15044. Collect one artifact, relog and check that only the ten remaining pickups appear. Finish collecting and confirm that the site stays empty.
- Check the two Radiant Spincrystals at (3568, 231, -238) and (3084, 243, -108). Check the Watcher at (4200, 91, -258), including its blossom, claim and respawn. The boss already has an encounter and reward mapping.

## Reconstruction limits

The server bundles a [replacement treasury script](../../src/main/resources/lua/Scene/3/scene3_group133009016.lua) for missing group 133009016. An installed script or explicit override takes priority. WidgetTreasureKey 121601 and block 3009 identify gate 16001 and equipment slots 16003–16012. The original room coordinates are absent. The port location, pickup positions, assignment of Dust to 16002 and ordering of the two sets are reconstructed. No guard spawns were added to the treasury. The detector UI has no new handler.

The first suite contains the operator. The second contains individual one-time rewards. Worlds unlocked under the earlier combined-cache implementation use the third suite and retain their single claim under 16003. An already collected cache must stay empty. The player unlock flag selects the suite on reload even when the saved group still points to the gate.

Seal probability, trial paths and durations, the two standalone lock assignments, missing reward grades and the dig platform are reconstructed. The server uses Exquisite rewards for missing trial and target chests. Existing chest grades and regional reward tables remain in force. Search points use the Mondstadt general or water pool. The placement-only Mora boxes use drop 8100600.

The server tests can load the exported scripts by setting `WINDREST_RESOURCES` to the resource root and running `gradlew test --tests "*WindrestPeakTest"`. The persistence fixture captures serialized group writes in memory. In-game movement, terrain, water collision, UI prompts, inventory delivery and a real MongoDB relog still require a client playtest.

The [regional guide](https://www.icy-veins.com/genshin-impact/windrest-peak), [trial guide](https://www.icy-veins.com/genshin-impact/windrest-peak-time-trials) and [treasury description](https://specterscans.me/series/genshin-impact/wiki/noblesse-secret-treasury) informed the reconstruction.
