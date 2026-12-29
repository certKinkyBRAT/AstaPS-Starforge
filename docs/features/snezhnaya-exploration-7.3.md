# Snezhnaya exploration in 7.3

## What the server handles

Scene 3 in Resource revision 0dbdecb contains 1,000 groups numbered 1337xxxxx. These are placement exports. The fallback skips groups with triggers, multiple suites or a time trial. Group variables, one-time pickups and completed camps belong to the host. Test these in a solo world first.

| Activity | Entry and completion | What still needs a client |
| --- | --- | --- |
| Cold and Kresnik | Break a mine, approach an energy source or activate a stove. Shelter suppresses drain. Portable heat can melt nearby puzzle ice. | Gauge, damage escalation from the existing ability, warmth radius and visual changes |
| Prime Ice | A cube must exist in the host's scene near the socket or chain. Approach the socket or interact with the winch. Invalid replacement builds preserve the old structure. | Construction preview, bridge collision, grapple and launch trajectories, plover and window puzzles |
| Railway | Use Grey Eyes to call the owned car, board and choose a route. Movement on that route updates passed stations. | Full ride and station stops, train interior, crafting, gun bench and commission terminal |
| Looming Shadows | Active entry or interrupted fight for parents 77658–77663 enables a console at the shared quest guide. Two broken scene defaults use the listed spawn points. Enter solo, defeat the fallback enemies and hit or interact with the target. The quest dispatcher handles completion and leaving. | Six actual transitions, TPS aiming, sliding, elemental reactions, quest settlement and payout. The core uses a substitute target and enemy rosters are approximate. |
| Guns and drawings | The existing TPS system supplies the starting rifle. Clear the five barriers in 133705006 for the four detector-linked drawings. Owned weapons synchronize matching unlocked accessories. | Unlock sources for additional guns and remaining drawings, weapon swaps, ammunition display and upgrades |
| Overworld | Visit Jack Frosts, dolls and Seelies, return spirits to courts, clear camp guards, solve the placed puzzles or spend the shrine key. For 133705113 approach the launcher and reach the reward in 30 seconds. | Some routes use proximity, with inferred grades and placement for missing chests. Snowball physics and ring traversal are unverified. No broken ice floor was placed in these groups. |
| Collectibles | Native Cryoculi use point 4023. Wingdrops use 4024 and 4025. Five Meeting Points use offerings 20–24. | Heights of 33 extra Cryoculi are estimates. The 140 known Cryoculi and 28 Wingdrops alone cannot cover all configured statue and analyzer tiers. |

## Local regression results

The Java 21 build, protocol regeneration and lint, and Gradle suite passed with 3,123 tests passing and nine skipped. The separate resource simulation used the matching scene Lua, a test host, simulated actions and an isolated MongoDB database.

- 51 camps with 159 guard defeat callbacks stayed locked through the penultimate guard and saved completion.
- 54 puzzle groups registered 125 objectives and exposed 59 reward objects, including four drawings. Two pairs share their reward. Three other spirit groups have no identified payout. Paired completion, the shrine key debit and successful search signals were simulated. Consumption and reload checks used group records.
- 188 ordinary chest rolls used the installed reward rules for city 8. They included 65 common, 66 exquisite, 47 precious and 10 luxurious rolls. All returned item 306. Rolls include locked objects and do not imply that every chest is accessible.
- Native loot rolls succeeded for 288 search points, two water searches and 75 Mora boxes. Gather objects resolved to 107035 for 107 native Cryoculi and 107036 for 28 Wingdrops.
- The probe left 27 objects locked in four groups. Group 133712069 waits for parent 77161 to finish. Group 133709095 lacks a confirmed trigger. Vaults 133709145 and 133713005 lack confirmed relic reward mappings. These need more source data or a captured playthrough.

No live character received rewards during validation. The simulation did not test co-op, a real client login or the full quest chain. It cannot verify original reward amounts or every missing encounter.
