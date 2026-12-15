# Side quests on AstaPS 7.2

## Dadaupa Gorge

Clear the camp or trial that unlocks each monument. Apply Pyro, Electro or Cryo to the matching monument in any order. Each should remove one seal at the lake during the same session. Check the lake before logging out. The lake chest unlocks after the third seal. Progress belongs to the world host.

## Puzzle domains

Completing the last puzzle step releases the entrance for the host and visitors. Interact with the domain to activate it and collect its first activation reward. The handbook can show the map point before you solve the puzzle.

The server restores completed puzzles for Cecilia Garden, Hidden Palace of Zhou Formula, Taishan Mansion, Peak of Vindagnyr, Empty Boat of a Thousand Gates, Formation Estate, Moshiri Kara, Fragment of Childhood Dreams, Under the Umbrella’s Shade and Garden of Endless Pillars. At Cecilia Garden, use Anemo on the central monument after returning the four Seelies. At Fragment of Childhood Dreams, activate both targets.

Three desert entrances use local puzzles because the 7.2 pack lacks their unlock scripts.

| Domain | How to open it |
| --- | --- |
| City of the Deceased | Light all four underground torches with Pyro, then use the switch beside the door. |
| Fane of Panjvahe | Approach both Seelies and follow them to their courts. Move close again at each stop. |
| Somalata Inland Sea | Face the entrance and apply Dendro to the four monuments from left to right. A wrong step resets the sequence. The row uses estimated positions near the door. |

## Regional reputation

From Adventure Rank 25, the first five cities offer their introduction once the relevant story quest is complete. In Mondstadt, look for **Talk to Hertha** after completing the three temple dungeons and the closing conversation. Speak to her again if the follow-up conversation is available.

### Bounties

Accept a bounty and enter the yellow search circle to start the ten-minute countdown. Defeating the target ends tracking. Return to the city's reputation desk and select **Bounties → Claim Rewards** to receive the payout and reputation progress. A completed bounty waits for your claim across reconnects and weekly resets. Claim it before taking another.

Each successful claim refreshes all three offers in that city. You can choose the same difficulty again, including three five-star bounties in a week. Switching cities, abandoning a hunt, or reopening the menu keeps the current offers and the shared weekly count.

Reputation chat details are available on demand with `/rep`. For boards without a city menu, use `/rep collect` after defeating the target.

### Automatic introductions

The server checks completed story quests at login, when Adventure Rank rises and when the relevant story finishes. Already active or completed introductions keep their progress.

| Area | What starts the introduction |
| --- | --- |
| Mondstadt, Liyue, Inazuma, Sumeru, Fontaine | Reach AR25 and finish the corresponding story quest (309, 1016, 2007, 3013 or 4002). |
| Natlan | Reach AR28 and finish Pilgrimage of the Return of the Sacred Flame. The first Tribal Chronicle for each tribe becomes available. Masters of the Night-Wind also checks waypoint 1232 or its story flag. |
| Nod-Krai | Finish The Dark Side of Memory. The hidden Silvermoon Hall task checks the story flag and leads to Her Past. |
| Snezhnaya | Finish story quest 7009 for A Special Selection. Complete that guide and One Move Left to Make for A Letter From Zapolyarny Palace. |

Some opening steps are hidden. They may start a conversation or wait for a story event without creating a visible map marker. These introductions do not automatically complete later requests or grant rank rewards.

### Server commands

Type `/rep list` in server chat for ranks and points. Type `/rep` for current tasks, materials and weekly totals.

| Board ID | Region |
| --- | --- |
| 1 to 5 | Mondstadt, Liyue, Inazuma, Sumeru, Fontaine, in that order |
| 61 to 63 | Scions of the Canopy, People of the Springs, Children of Echoes |
| 64 to 66 | Masters of the Night-Wind, Flower-Feather Clan, Collective of Plenty |
| 6 | Natlan bonus rewards only, one for each tribe at rank 4 |
| 7 and 8 | Nod-Krai and Snezhnaya |

For a first run in Mondstadt, use the following commands. Substitute a board ID for the first number and a job slot from 1 to 3 for the second.

| Command | What to expect |
| --- | --- |
| `/rep request 1 1` | Shows the material and quantity for a delivery. |
| `/rep deliver` | Spends the requested materials and credits the selected board. |
| `/rep bounty 1 1` | Accepts a hunt. |
| `/rep travel` | Moves you to the target site in your own overworld. |
| `/rep collect` | Claims a completed bounty once. |
| `/rep claim 1 2` | Claims Mondstadt rank 2 once you reach it. The last number here is the rank. |

Each week allows three deliveries and three bounties shared across all boards. Each delivery slot pays once per board per week. The reset is Monday at 4 AM server time. You can hold up to three deliveries and one bounty at once. Use `/rep cancel ID SLOT` for a delivery or `/rep abandon` for an active bounty. If your inventory fills, make space and retry the claim.

The first five cities use 7.2 delivery quests. Native city menu handling is experimental because several 7.2 packet IDs are uncertain. Use chat for all boards, including Natlan tribal donations and the two northern boards. Hunts start at the final target without clue stages. The two northern boards use local jobs and award one stage per six completions. Snezhnaya stage 3 uses the preview items because its server reward row is absent. Two TCG card backs remain in inventory until the server supports their unlock action.

## Frostbearing Tree

Thaw the tree on Dragonspine. Check the Crimson Agate count before and after a loose pickup and an agate chest. Each adds one. On login, the server also checks completed chest receipts for missing agates and restores each missing one once.

The tree starts at level 1. Each upgrade costs 10 agates through level 12. The region has 50 loose agates and 30 in chests. At levels 8 through 11, this server awards one more agate per four Dragonspine overworld monster kills from the region's scripted groups. The limit is five per period, resetting Monday and Friday at 4 AM server time. This is a local substitute for Crimson Wish challenges.

| Tree level | Boosted reward |
| --- | --- |
| 1 and 2 | 10 Acquaint Fates each |
| 3 and 7 | 15 Hero's Wit each |
| 5 | 20 Acquaint Fates |
| 6 | 20 Intertwined Fates |
| 11 | 2 Crowns of Insight |

Check actual inventory changes when claiming. The client may still show its original preview values. Previously claimed tiers stay claimed.
