# Natlan exploration in the 7.3 placement export

Use [Resource PR #13](https://github.com/certKinkyBRAT/AstaPS-Resource/pull/13) for the two missing challenge markers. The exported scene groups contain placements without the event scripts for these activities. Starforge supplies simplified host interactions for identified single-suite groups in scene 3. Native scripted groups and existing time trials retain control.

## How to play and verify

- **Warrior challenges**. Use the challenge marker beside the warrior. The server uses the exported duration and score thresholds for 22 courses. It estimates points from time remaining and awards at most three one-time chest tiers. Replay to improve the best tier. A traversal course requires moving 30 m away and returning within 5 m. In a combat course defeat the three summoned warriors and return. Timeout, death or leaving the 110 m area ends the attempt. The other 35 markers use a 60-second limit and a single prize. These are short replacement activities without the original gallery routes, NPC dialogue or scoring.
- **Monetoo**. Approach or interact with each spirit, then approach the mural. At the defended mural clear the warriors as well. The server moves spirits directly to the mural. Five groups have a chest ID in the level design data but no paired mural in Lua. The server places a nearby mural and uses the same Exquisite grade as other missing Monetoo chests. The original landing coordinates and grades are unknown.
- **Relays**. Hit or interact with the rotating pillar where present. Align it one quarter turn from its original position, launch the ball and approach the receiver. Rotating again resets the ball. The server moves it directly to the receiver without simulating projectile physics.
- **Camps and objectives**. Defeat every required guard. Other identified chest groups use Pyro hits, particles, or the matching Saurian at pits, water gates, breakable targets, graffiti and rock obstacles. Progress belongs to the world host.
- **Phlogiston**. Compare the player and mount meters before and after a particle. The mount fills first. Test rock breakage, Candlecap gathering, waypoint refill and Lava damage separately. Lava detection depends on the client's area modifiers. Verify the six wild and Spiritsconce forms, traversal physics, wind and water routes, and moving Nightsoul switches in a client.
- **Tablet of Tona**. Offer 30 Pyro Sigils per level. Verify that 29 fails without a charge, then claim the level reward twice. Only the first claim should succeed.
- **Treasuries**. In each tribe's area, eligible Precious and Luxurious chests guarantee a fragment until the inventory has three fragments or one ring. This server rule avoids exhausting the finite chest pool. Combine three matching fragments, then interact at the barrier. Opening spends one matching ring and ends that tribe's fragment grants. The Canopy export lacks pickups, so a single cache holds the ten artifact pieces and elixir. Other vaults use individual pickups.

## Additional locked chests

[The lock list](../src/main/resources/natlan-locks.json) covers 99 original chest configurations in 85 groups. The server keeps their IDs, placements and grades. The world host opens the chest normally after meeting the requirement. Reward amounts and random drops come from the server's existing chest rules.

| Groups | Requirement |
|---|---|
| 29 guarded camps | Defeat every listed guard. The 70 guards are already in the Lua rosters. Saurians and costumed mascots are excluded. |
| 4 Shrines of Depths | Interact with the gate while carrying a Natlan Shrine of Depths Key. A successful unlock spends one key. |
| 30 trails | Use the challenge marker, follow the hint in chat and return within 120 seconds. Move within 4 m of each target or hit it from within 50 m. |
| 15 traversal challenges | Use the marker, travel at least 30 m away and return within 60 seconds. |
| 7 battles | Use the marker, defeat three warriors and return within 60 seconds. In group 133521037 start another round for each successive chest. |

Look for the marker beside the chest, board, gate or cage. Return within 5 m. A failed attempt leaves the rewards locked and allows another start. The trials, battles and trails substitute for missing event scripts, including resort activities. They unlock exploration loot independently of the full quest and gallery sequences. They do not grant quest completion or gallery scores.

## Verification limits

The additional locks and five Monetoo groups were checked with the exported scene groups, an isolated MongoDB and a test player. The simulation invoked chest interactions, used the configured reward rolls, recorded the automatic inventory grants and ground drops, retried duplicate claims and reloaded group state. Key and inventory operations were simulated. Client prompts, terrain access, enemy AI and live account delivery still need a playthrough.
