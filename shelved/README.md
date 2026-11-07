# Shelved content

These modules are saved but **not built or loaded** (Gradle only picks up modules under `api/`,
`content/`, `engine/` and `server/`).

| Module | Restore to | What it is |
|---|---|---|
| `tombs-of-amascut` | `content/raids/tombs-of-amascut` | ToA lobby, party entry, Nexus, Akkha fight (puzzle rooms skipped) |
| `sailing` | `content/skills/sailing` | Boats: gangplank boarding, helm, Sailing side panel, movement physics |

To bring one back, move its folder to the "Restore to" path and restart the server.

Engine pieces they rely on were left in place (they do nothing on their own):

- `api/registry/.../worldentity/WorldEntityRegistry.kt` (boat registry)
- `api/repo/.../region/RegionRepository.kt` (`addWorldEntity` / `unregisterWorldEntity`)
- `api/net/.../RspCycle.kt` (boat rebuild packet, map around boats), `SetHeadingHandler.kt`
- `api/game-process/.../PlayerBuildAreaProcessor.kt`, `PlayerRegionProcessor.kt`,
  `PlayerZoneUpdateProcessor.kt` (map follows a boat; zones past the map edge skipped)
- `api/player/.../events/PlayerSetHeadingEvent.kt`
- `.data/raw-cache/server/varn.toml` (Akkha varns)

Live fight recordings used for Akkha: `C:\Users\cjeas\.runelite\bde-fightrec\`.
