# Sumeru quest verification on 7.3

The server changes target AstaPS-Resource revision 793625910. Rebuild with Java 21 and run
`./gradlew test jar -PskipHandbook=1 -PexcludeTags=integration`.
The SumeruStoryTest cases cover entry prerequisites, repaired links, shared encounter reports, preservation of existing actions and items, rename validation, Static Views, riddle chests, Dream Stone tags and Fate bonuses.

## Checks against exported game data

The local audit loaded 4,729 objectives from 617 parents using QuestData and MainQuestData. This broad selection includes helper records and unrelated events in the 73xxx range. The counts below overlap.

- All 34 reward-bearing parents in chapters 1301 through 1308, all 38 Sumeru reputation entries and all 202 reward-bearing world quests in the 73000–73499 range have a path to a parent finish in the dependency graph. The check starts from the first objective and assumes external events and cross-quest prerequisites can be satisfied. It cannot establish that a client will trigger them.
- Across the wider sample, 425 parent reward lists matched the exports. All 1,239 item rows, including step items and server Fate bonuses, had positive amounts. The 109 distinct items resolve in the material, weapon, artifact or furniture tables. The 38 reputation definitions also resolve. No payout rates changed.
- The local scene simulation loaded 110 configured group suites and checked three Dream Stone trigger sets. In 66 combat scenarios, 237 simulated defeats produced the expected completion signals. The harness used test entities, explicit group loading and mock stats. For 302408 it supplied the challenge success event after nine defeats. It did not exercise the live timer, client streaming, inventory writes or persistence.

The riddle chest sequence uses drops 1050217 through 1050220. Their item IDs are 101957 through 101960. The second and third chest reports must be processed before the next clue can appear.

## Client checks still needed

Use a test account to check the AR35 handoff, dialogue, relogging during fights, all three Dream Stones, Static Views with the Shriveled Seed, and the AR40 interlude including the rename request. Check inventory changes at parent completion and after a second login.

Caribert remains a known coverage gap. The resource revision lacks group 133302739 for the campfire and groups 220180007, 220180004 and 220180008 for water, combat and investigation in scene 20180. The server cannot establish those callbacks from the supplied scripts. Check 800905, 801010, 801012, 801014 and 801031 when the corresponding resources are available. Do not grant quest progress in place of the missing fights or interactions.
