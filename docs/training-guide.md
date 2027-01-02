# Training Guide on 7.3

## Source and credit

Earlier weapon rankings and talent priorities were adapted with permission from the [Genshin Impact Helper Team guide](https://genshin-impact-helper-team.github.io/genshin-builds/en/). Copyright © 2026 Genshin Impact Helper Team contributors. See the [source revision and copyright notice](https://github.com/genshin-impact-helper-team/genshin-builds/blob/e83c849ee9321cb414b37cf683f5e255e200b8a7/LICENSE.md). This permission does not grant downstream redistribution rights.

The current profiles use [Genshin Build](https://genshin-build.com/builds) version 7.3. Each guide field links to the character page used for the weapon order, talent priorities, artifact sets and stat choices. The 131 pages cover 138 profiles including both Travelers. Tsaritsa maps to Anastasya. The client labels the first weapon High, the next two Mid and the rest Low. These ranks do not measure player usage. Sucrose has no talent priority on the site, so she uses depot order. Mona accepts any goblet, so Fast Equip defaults to Hydro.

Fast Equip and artifact advice share the first three distinct set choices where available. The linked weapon banner features the first five-star listed for the character. Zhongli and Mona have no listed five-star, so their banners retain Vortex Vanquisher and Skyward Atlas. It uses the first five compatible four-stars in guide order, filling gaps from same-type builds with similar stat priorities and selected alternatives from the weapon catalog. These extra choices are local recommendations.

To customize the recommendations, place a JSON array in the configured data directory as `TrainingGuideProfiles.json` and restart the server. Use the bundled rows as a template. Match the character, element, depot and talent slots. List the desired skill IDs in priority order and group tied weapon IDs together. Unmatched characters retain their defaults. The server makes no network requests.

Training Guide opens with a batch of recommendations (1182 → 9093). The response carries the original selection, source page, option flag, reason and client sequence. It includes one answer per request in the same order, including party members and the selected character. Single requests use the same recommendation logic.

The client offers four bookmark slots. Adding a character (23884, field 12) or removing one (5373, field 14) updates the player's saved goals and returns a full snapshot. Repeated clicks refresh the list without resetting targets. Login also sends a snapshot. Each edit is scoped to the player's own roster. The server sends an empty list to a player without goals.

The 7.3 plan list (7441, field 15) and edit (4539, field 1) share AvatarTrainingPlan. The plan contains weapon level (1), character level (2), talent levels (7), character ID (8) and talent IDs (9). The editor sends ordered levels without IDs. The server reconstructs the IDs from the character's active talent slots before validating and saving. The stored goal format is unchanged.

The server raises the saved maximum World Level to at least the current difficulty at login and on World Level changes. It preserves the higher value when difficulty is reduced. Default goals use this maximum, equipment rarity and the character's recommended talents. These goals do not change equipment, difficulty or character levels.

The guide's ranked skills and the three upgradeable talent slots serve different purposes. The recommendation lists ranked skills first, then unranked skills. The plan pairs each talent ID with its target in normal attack, skill and burst order. When loading a partial plan, the server matches existing targets by skill ID and fills missing slots with their current base levels.

TrainingGuideTest replays a 7.3 menu request and checks the batch fields. TrainingPlansTest routes bookmark clicks and edits through the packet handlers and checks the snapshot bytes, the four-slot limit and the maximum World Level. Characters without ranked profiles use their normal attack, skill and burst from the active skill depot.

The Handbook lists every weapon ascension and talent book stage offered at each entrance every day. The recommended difficulty still depends on Adventure Rank. Each stage keeps its own reward preview and drops.

For a client check, open Training Guide from Paimon, Character and the Handbook. Choose goals that require a weapon material and a talent book missing from inventory and normally scheduled for another weekday. Verify both domains appear and lead to the correct entrances. Confirm the plan remains after relogging and clears on removal. Check a Traveler element switch, tied weapon suggestions and a character with only one recommended talent.
