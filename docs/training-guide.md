# Training Guide on 7.2

## Source and credit

Weapon rankings and talent priorities are adapted with permission from the [Genshin Impact Helper Team guide](https://genshin-impact-helper-team.github.io/genshin-builds/en/). Copyright © 2026 Genshin Impact Helper Team contributors. See the [source revision and copyright notice](https://github.com/genshin-impact-helper-team/genshin-builds/blob/e83c849ee9321cb414b37cf683f5e255e200b8a7/LICENSE.md). This permission does not grant downstream redistribution rights.

The bundled file maps the default builds from 129 pages to 136 character and element combinations, including both Travelers. The guide field records each page and build. Tied weapons share a rank. The client labels rank groups as usage tiers. High is the first group, Mid the next two and Low the remainder. No player usage data is collected.

To customize the recommendations, place a JSON array in the configured data directory as `TrainingGuideProfiles.json` and restart the server. Use the bundled rows as a template. Match the character, element, depot and talent slots. List the desired skill IDs in priority order and group tied weapon IDs together. Unmatched characters retain their defaults. The server makes no network requests.

Training Guide opens with a batch of recommendations (23630 → 9239). The response carries the original selection, flags, reason and client sequence. It includes one answer per request in the same order, including party members and the selected character. Single requests use the same recommendation logic.

The client offers four plan slots. Adding a character (4228, field 12) or removing one (262, field 15) updates the player's saved goals and returns a full snapshot. Login also sends a snapshot. Each edit is scoped to the player's own roster. The server sends an empty list to a player without goals and does not select a character on their behalf.

The 7.2 plan list message (GKIJGHAKIDJ, 26325, field 12) and plan edit (OOLFLNOCFLI, 21520, field 9) share PJFKKPNELJI. The avatar ID, character level and skill IDs match the corresponding 7.1 fields. Weapon level and the list of talent levels are inferred from the remaining fields. Check these against a custom edit from the client.

The server raises the saved maximum World Level to at least the current difficulty at login and on World Level changes. It preserves the higher value when difficulty is reduced. Default goals use this maximum, equipment rarity and the character's recommended talents. These goals do not change equipment, difficulty or character levels.

The guide's ranked skills and the three upgradeable talent slots serve different purposes. The recommendation lists ranked skills first, then unranked skills. The plan pairs each talent ID with its target in normal attack, skill and burst order. When loading a partial plan, the server matches existing targets by skill ID and fills missing slots with their current base levels.

TrainingGuideTest replays the menu request with four party members and a selected character. TrainingPlansTest replays both toggles and checks the maximum World Level and plan serialization.

For a client check, open Training Guide from Paimon, Character and the Handbook. Select a character with remaining upgrades and set a target for which materials are missing. Verify the domain appears on a day it is open. Confirm the plan remains after relogging and clears on removal. Check a Traveler element switch, tied weapon suggestions and a character with only one recommended talent.
