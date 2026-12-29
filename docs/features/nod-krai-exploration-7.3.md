# Nod-Krai exploration in 7.3

This server fallback targets the world host in scene 3 with AstaPS-Resource at `0dbdecb`. The scene exports include placements and incomplete puzzle logic. The server leaves scripted, multi-suite, trial, NPC and region-trigger groups to their existing handlers. Seven group files missing from the block index are registered at load time.

## Playing the recovered groups

- Use a red or blue generator or magnetic flower, then interact with or hit the target. The server names the required charge on a mismatch. Equal poles push modules away. Opposite poles pull them in. Feed red charge to moles and their holes. Use the nearby worktop option on targets without a prompt.
- Interact with a spirit or pad for a launch. A spirit charge lasts 30 seconds and retains polarity. Face the desired destination and use the lane. Jump to cancel a ride. Adjacent lane nodes in the same group take priority. An isolated or stacked node gives a short forward arc.
- Collect light at a fruit, flower or ram. One charge supplies three uses on lamps, corruption, flowers and light targets. Face the direction of a deflection. Drones and ranged targets also accept hits from up to 55 m.
- Finish all marked modules, mirrors or recon parts. Mirrors turn before their statue activates. The robot counter requires the parts first and starts a ride towards a part in the direction faced. Reuse the counter to ride again. Complete linked generators to remove shields. Mixed sites require both the puzzle and every guard. A shrine takes one key (107031).
- A precious or luxurious indexed chest grants a local seal until the host holds three or opens that vault. Each vault requires three matching seals. Completed receipts for older qualifying chests without seals count toward the cost. A vault has one dust and ten individual artifact pickups. Area 71 uses the Hiisi Meeting Point because group 133607097 is absent.
- Use the Meeting Point to enable the corresponding waypoint and offering. The six mainland points use offering IDs 10–15. Scene 102 uses virtual points 14 and 55 for offerings 17 and 18. Use the Luna Treasure Compass from the bag or quick slot in areas 70–75. Local levels 1, 3 and 5 give one hint within 100 m, three within 250 m, or six within the area. Hints include coordinates and distance.

## Evidence and limits

The ability list follows the exploration groups in WorldAreaConfigData and AbilityGroup target order. The game client still controls visuals, prompts and native ability execution. The fallback uses config parity for magnetic faces, state changes and short movements for assembly, relays and mirrors, and server routes for traversal. It approximates spirit form, mech piloting, mini-bot navigation, rail alignment, glass filling, slashing, Bobik fields and hidden paths. The export lacks the full scripts, collision data and splines. Compass results use text and cover indexed chests and Lunoculi only.

The location index contains 354 ordinary chests and 192 Lunoculi. It includes 167 native oculi and 25 supplemental legacy coordinates. Two overlapping legacy pairs share a claim. The nearby legacy points 20 and 113 retain their separate positions and IDs. Older point claims use the existing shared file. New one-time progress uses the host's group state. Level 8 costs 192 cumulatively. Levels 9 and 10 need 230 and 270. The remaining placements are unavailable in this export. No free oculi are issued.

The 70 recovered normal chest markers have known group and config IDs, with inferred common grade and position beside an existing mechanism. One absent shrine chest uses the luxurious tier. Search and Mora pickups reuse northern tables. Vault pickup positions, set selection, guaranteed seal drops and some camp reinforcements are approximations. Unmatched markers without an objective, music pickups without reward mappings and quest-specific content remain outside this recovery.

## Server checks

Run `gradlew test jar -PexcludeTags=integration` with Java 21. The committed tests cover group selection, repeat preparation, overrides, mixed locks in both orders, standalone relays, polarity, vault slots, location identities, compass levels and ability lists.

An additional local resource simulation loaded 1,471 group files with isolated MongoDB group saves and a recording inventory. It invoked the server's handlers and used simulated player movement, interactions, deaths and consumption. It did not run a client or use a live player account.

| Check | Observed |
| --- | --- |
| Chest gates | 260 locks in 253 groups, 134 combat, 154 puzzle, 35 with both conditions |
| Progress | 410 guard spawns and death callbacks, 454 puzzle steps, 86 steps across 35 additional groups |
| Chest claims | 159 common, 118 exquisite, 60 precious and 17 luxurious. 354 grants and 66 vault pickups retried without duplicate delivery |
| Native rolls | 331 search points, 10 water searches and 133 Mora boxes yielded nonempty drops |
| Ride start and release | 426 jump pads, 96 spirit launches, 100 lane nodes, one lane entrance and five robot rides |
| Offerings | All 40 Meeting Point tier claims retried, one compass. A separate supplied inventory exercised statue levels 2–10, partial payments, rewards and a surplus oculus |

Compass searches returned results in all six mainland areas. The old receipt check excluded unrelated players, pending receipts and previous seal payouts.

Client checks still needed include ability and model changes, terrain, collision, combat AI, F prompts, map navigation, relog, co-op, real bag delivery and save migration. Recheck both orders of a mixed encounter, a partly collected vault and a partly solved relay after reconnecting.
