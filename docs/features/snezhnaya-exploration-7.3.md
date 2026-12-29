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

## Four previously locked groups

| Group | How to unlock | Payout |
| --- | --- | --- |
| 133709095 | Return five paintings. Four replacement pickups are beside the gallery chests. The original is in group 133709446 at (8310, 488, 6216). Either group can finish first. | Two common, one precious and one luxurious chest |
| 133712069 | In solo quest mode, interact with the three objects at (8646, 301, 6465), (8626, 251, 6569) and (8599, 242, 6488). Follow the prompts for the next two rounds. Step 7716108, its saved flag or completed parent 77161 unlocks the chest. | One exquisite chest |
| 133709145 | At AR45 use three pieces of 121660 from precious or luxurious chests in area 57. | Five Scarlet Proof pieces, five Heart of the Furnace pieces and one Dust of Enlightenment |
| 133713005 | At AR45 use three pieces of 121659 from precious or luxurious chests in area 59. | The same eleven one-time pickups |

The five original chests keep their external loot rules. Vault costs come from GadgetInteract 364/365 and WidgetTreasureKey. Each pickup has a separate claim receipt. The two clusters of identical relic prefabs use stable slot assignments for five-star sets 15047 and 15048. Original pickup order and initial substat distribution are unknown.

The export lacks original puzzle scripts and incense drop weights. The server substitutes gallery placements and site interactions for missing operators. It adds one guaranteed matching piece to eligible chest loot until three are held or the vault opens. A completed qualifying chest receipt without incense counts toward the same player's gate cost without paying the chest again. The door-only group 133711025 has no loot suite and does not charge a key.

Reference checks include the [five paintings](https://gamewith.net/genshin-impact/article/show/77540), [vault loot and eligible chest grades](https://www.icy-veins.com/genshin-impact/snezhnaya-remnant-incense-guide), [artifact names](https://genshin-build.com/news/remnant-incense-guide-fellfrost-peak) and [set IDs](https://ghost.mwb.moe/en/genshin/reliquary_set?page=2&perPage=48).

## Local regression results

The Java 21 build, protocol regeneration and lint, and Gradle suite passed with 3,127 tests passing and nine skipped. The separate resource simulation used the matching scene Lua, a test host, simulated actions and an isolated MongoDB database.

- 51 camps with 159 guard defeat callbacks stayed locked through the penultimate guard and saved completion.
- 59 puzzle groups registered 132 objectives and exposed 86 reward objects, including four drawings. Two pairs share their reward. Three other spirit groups have no identified payout. Paired completion, the shrine key debit and successful search signals were simulated. Consumption and reload checks used group records.
- 188 ordinary chest rolls used the installed reward rules for city 8. They included 65 common, 66 exquisite, 47 precious and 10 luxurious rolls. All returned item 306. The five original chests in these four groups rolled 14 units of item 306 and 1,800 Primogems in total under the local overrides. Other configurations may differ.
- Native loot rolls succeeded for 288 search points, two water searches and 75 Mora boxes. Gather objects resolved to 107035 for 107 native Cryoculi and 107036 for 28 Wingdrops.
- All 27 objects in the four previously locked groups unlocked. Each claim was refused once for simulated capacity, retried successfully and replayed without a second payout using isolated MongoDB receipts. The probe checked artifact stats, rank and fragment rejection, old receipt eligibility, host isolation, all nine site signals and saved group reload. It used a test inventory and simulated quest progression.

No live character received rewards during validation. The simulation did not test co-op, a real client login or the full quest chain. It cannot verify original reward amounts or every missing encounter.
