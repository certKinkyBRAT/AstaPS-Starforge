# AstaPS 7.3 deployment

Use this server with [Resource PR 11](https://github.com/certKinkyBRAT/AstaPS-Resource/pull/11). Back up the server configuration and any customized resources before replacing files. Keep the existing player database.

## Rewards and rotation

1. Install the server and matching resources together. Older grant logic can double the new commission materials. Each of four tasks gives 3,000 Primogems and one Dust of Enlightenment. Claim the extra 3,000 Primogems and one Sanctifying Elixir at Katheryne.
2. Compare the external `rewards/blossoms.lcss` with the [packaged rules](../../src/main/resources/rewards/blossoms.lcss). Copy the packaged file to that override for the tested payouts. A single roll gives 600 Adventure EXP. At World Level 9, Wealth gives 75 Primogems and Revelation gives six Mystic Enhancement Ore.
3. Use [tower.json](tower.json) as the value of `server.game.gameOptions.tower` to enable the tested rotation. An empty ordered list retains legacy behavior. Floors 9 and 10 count for 18 stars and give no rewards. The first playable chamber is 11-1. The order runs from schedule 99 through 126, then repeats. A 36-star clear or a 24-hour timeout advances one schedule per player. A running chamber may finish before rollover. Claim partial progress before expiry.
4. The [calendar](../../src/main/resources/html/highlights/rotations.json) pairs each schedule with its historical version. Some waves, positions and quantities were reconstructed. The server uses the matching floor pairs and custom levels and HP.

## Version Highlights

The deployed 7.3 server uses `-Dastaps.legacy72Packets=true` for the Abyss party preset button. The compatibility handler only registers when the native request and response are missing and both legacy numbers are unassigned.

The server serves `/highlights`. Set the JVM property `astaps.publicDispatchHost` to the public hostname for an HTTPS link. To expose the journal through the existing Caddy deployment, import [highlights.caddy](highlights.caddy) inside the site block before its fallback handler. Only the five journal paths and the trailing-slash redirect are needed. Keep the console private. Relaunch the game to refresh the region response. Run `/abyss` and enter the temporary code on the calendar to display your rotation.

## Windows LAN changes

The optional helper targets the existing AstaPS Windows deployment on a 192.168.1.0/24 LAN. It assumes Windows PowerShell 5.1, HTTP 8088, UDP 22101, the local OpenCommand plugin, and the existing server and two-minute recovery tasks. The helper uses the router identity check already in the recovery script.

- Copy [AstaPS-Lan.ps1](AstaPS-Lan.ps1) next to the existing startup and recovery scripts. Apply [recovery.patch](recovery.patch) in that directory after checking it with `git apply --check`. Skip this step if the scripts already invoke the helper.
- Startup checks both advertised addresses before Java reads the configuration. Recovery leaves an active session alone. When a change is needed, it requests a graceful stop only after checking both listeners, the server process and an empty player list. The existing task starts the server again. The previous config is backed up as `config.json.before-auto-lan`.
- Run [Test-Lan.ps1](Test-Lan.ps1) for isolated checks with simulated players, processes and network changes. This test uses temporary configuration files and leaves the live server alone.
