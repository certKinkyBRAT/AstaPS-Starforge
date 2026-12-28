# Nod-Krai quest checks for 7.3

The audit used AstaPS-Resource revision `793625910`. The sample covers parents 6000–6038,
chapter 1609, the 16xxx and 76xxx ranges, and related quests 10003, 40214 and 40215.
This includes unnamed helpers. The 394 files compared with the resource repository matched.

## What the checks establish

- The sample contains 355 parents and 3,093 steps. Of the 332 parents with an exported
  ending, 325 have at least one path through the local quest dependencies. This includes
  all 176 parents with completion rewards. The model starts at the opening step, checks
  local prerequisites and assumes outside events and cross-quest requirements succeed.
  A reachable ending alone cannot establish that the client can play the quest.
- The 61 parents targeted by start or recovery rules have the expected quest-zero opening
  in the export. All 28 location entries have a scene 3 guide. The server retains rank,
  prerequisite and waypoint checks. It does not start the whole region at login.
- The 177 reward references agree between MainQuestExcel and BinOutput. All 619 item
  lines and 14 existing Intertwined Fate bonuses resolve to positive quantities.
  Both slots of 76196 are included in this count. The quest pays only the selected slot.
  The change preserves the existing Adventure EXP multipliers and payment receipts.
- The new fallback list covers 42 battles, 16 arrivals and nine interactions.
  Static groups can report the last hostile death. Temporary opponents give no extra
  loot. Some rosters are approximations, including the two automaton encounters in
  Searing. The access module uses a worktop and a same-scene transfer.
- The three Animal Research objectives require Linnea's special arrow capture action
  and the matching live species in the guide area. Killing an animal gives no credit.

## Remaining checks

Run `./gradlew test jar -PexcludeTags=integration -PskipHandbook=1` with Java 21.
The NodKraiQuestsTest fixtures use simulated players and scenes. They exercise quest
selection, fallback spawns, interaction retries and progression signals. They do not
run a client, persistent inventory or a complete chapter.

Seven unnamed helpers still lack a modeled route. The two branches of 16801 have
independent starts, 76188 has no finish condition, 76145 uses shop sell-out events,
and 76046 and 76215–76217 use missing refresh policies. The latter three may block
the Witch's Lodge follow-ups 76203–76205. There are 23 records without a parent
ending and 618 Lua steps outside the new fallback list. Some have existing handlers.

In a client, verify the AR28 story handoffs, the module ride, both automaton phases,
the tower dependency, Linnea's capture reports, and login recovery during a battle.
Check Aino, both Traveler variants on separate saves and the finale Fate bonus against
inventory before and after reconnecting. Confirm that repeated callbacks do not pay twice.
