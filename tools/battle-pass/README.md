# Battle Pass

Gnostic Hymn is always active for every player. No payment or login code
is needed for Hymn. Claim all free and Hymn rewards through level 50 to
start the next personal period. The new period includes Hymn automatically.
Existing reward claims stay in place until the pass refreshes.

There are no Windows price strips or Paimon shop entries. The native level
dialog still charges 2,000 Primogems per level even if the client shows 150.
Weekly EXP can exceed the limit shown by the client.

## Repeatable missions

Only these objectives reset immediately after a successful claim.

| Mission | Goal | ID |
| --- | ---: | ---: |
| Trounce Domains or Dominator of Wolves | 3 | 73020 |
| Ley Line deposits | 15 | 73009 |
| Domain challenges | 10 | 73008 |
| Boss opponents | 10 | 73003 |
| Imaginarium Theater | Finalize Act 8 | 40012 |
| Spiral Abyss | 12 stars | 40013 |

Theater and Abyss retain their period grouping. The reset works on finished
missions. This server still needs an Act 8 completion event to award progress
from Theater gameplay. All other weekly missions stay claimed until the
weekly reset, including across reconnects.

## Optional Chorus checkout

Open the server's HTTPS page at `/bp`. Send `/gnostic` in the in-game server
chat and enter the 10-character code on the page. A code expires after
three minutes or its first use. The tab stays linked to that game session
for ten minutes. Chorus costs 5,000 Primogems and requires confirmation.
Players can buy it once per period. Disconnect the tab or send `/gnostic` again to revoke access.
If the phone suspends the game and it disconnects, reconnect and link again.

The hybrid server packages the page from `src/main/resources/html/bp`.
Expose only GET for `/bp`, `/bp/pass.css` and `/bp/pass.js`, and POST for
`/bp/session` on the HTTPS proxy. For the POST route, forward to IPv4
loopback and overwrite `X-Asta-BP-Origin` with the site's fixed HTTPS origin
(scheme and host, no trailing slash). Keep the browser Origin header intact.
Do not log request headers or the chat code. The page keeps its link token
in memory only. It uses no game credentials, cookies, or console commands.
