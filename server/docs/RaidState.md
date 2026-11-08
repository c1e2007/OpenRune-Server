# RaidState.FracturedArchive.js Spec

## Purpose
Core raid engine and base room abstraction for The Fractured Archive (Raids 4). Manages the private instanced region (`PrivateArea`), member and spectator state machines, the in-raid HUD overlay (`tfa_hud`, ID 974), party health slot tracking, boss health bars (primary and secondary/extra bars), death respawns, wipe handling, dynamic party scaling, and room transitions.

- **Source File**: `server/plugins/minigames/tfa/RaidState.FracturedArchive.js` (lines 1–1306)

---

## Room Definitions & Spatial Coordinates (`ROOMS`, `RaidState.FracturedArchive.js:1188-1257`)

| Room Key | Name | Music Track | Arrival Tile (`[x, y, z]`) | Spectator Tile (`[x, y, z]`) | Camera Target (`[x, y, z]`) | Transporter Tile / Navigator Tile | Section |
|---|---|---|---|---|---|---|---|
| `GUARDIAN` | Archive Guardian | `887` (`ARCHIVE_GUARDIAN`) | `[4127, 5571, 0]` | `[4097, 5569, 0]` | `[4127, 5599, 0]` | — | — |
| `HUB` | The Nexus | `147` (`IN_RAID`) | `[4127, 5590, 2]` | `[4097, 5569, 2]` | `[4127, 5599, 2]` | — | — |
| `BORK` | Bork | `888` | `[4173, 5599, 0]` | `[4161, 5569, 0]` | `[4191, 5599, 0]` | Transporter: `[4184, 5599, 0]`, Navigator: `[4184, 5599, 0]` | 1 |
| `EZEKIEL` | Ezekiel | `890` | `[4079, 5536, 0]` | `[4033, 5505, 0]` | `[4063, 5535, 0]` | Transporter: `[4067, 5535, 0]`, Navigator: `[4067, 5535, 0]` | 1 |
| `DREADNOTH` | Dreadnoth the Jellied | `895` | `[4174, 5664, 0]` | `[4161, 5633, 0]` | `[4191, 5663, 0]` | Transporter: `[4184, 5663, 0]`, Navigator: `[4184, 5663, 0]` | 2 |
| `XARTH` | Xarth | `896` | `[4175, 5535, 0]` | `[4161, 5505, 0]` | `[4191, 5535, 0]` | Transporter: `[4184, 5535, 0]`, Navigator: `[4184, 5535, 0]` | 3 |
| `OCELLUS` | Ocellus | `893` | `[4127, 5656, 1]` | `[4097, 5633, 1]` | `[4127, 5673, 1]` | — | — |
| `VAULT` | The Vault | `147` (`IN_RAID`) | `[4127, 5779, 2]` | `[4097, 5761, 2]` | `[4127, 5798, 2]` | — | — |

*(Note: The spectator parking tiles for boss rooms follow the formula: `mx * 64 + 1, my * 64 + 1, z`, e.g., local tile 1,1 of the room's map square; `RaidState.FracturedArchive.js:1179-1181`).*

---

## Delay Constants & Timings
- `ENTER_MOVE_DELAY = 3` ticks: Delay between entering door and arriving in room (`RaidState.FracturedArchive.js:36`)
- `ENTER_FADE_IN_DELAY = 5` ticks: Delay before fade in clears (`RaidState.FracturedArchive.js:37`)
- `ENTER_HUD_DELAY = 7` ticks: Delay before HUD overlay opens (`RaidState.FracturedArchive.js:38`)
- `ROOM_MOVE_DELAY = 4` ticks: Delay when transitioning between rooms (`RaidState.FracturedArchive.js:44`)
- `ROOM_HUD_DELAY = 2` ticks: Delay after room transition before HUD opens (`RaidState.FracturedArchive.js:45`)
- `NAVIGATOR_DELAY = 3` ticks: Delay after boss falls before Navigator spawns (`RaidState.FracturedArchive.js:47`)
- `WIPE_DELAY = 2` ticks: Delay after last player dies before wipe starts (`RaidState.FracturedArchive.js:39`)
- `WIPE_MOVE_DELAY = 3` ticks: Delay before teleporting party to lobby on wipe (`RaidState.FracturedArchive.js:40`)
- `LEAVE_MOVE_DELAY = 3` ticks: Delay when abandoning or exiting through vault rift (`RaidState.FracturedArchive.js:41`)
- `WATCH_VIEW_DISTANCE = 64`: Forced client render distance for spectators (`RaidState.FracturedArchive.js:1157`)

---

## HUD & Client Protocol Specifications

### HUD Interface & Scripts
- Interface: `Shared.id("iface", "HUD")` (`tfa_hud`, ID 974) placed on `OVERLAY_ATMOSPHERE` component (`RaidState.FracturedArchive.js:800`)
- Script `10042` (`HUD_NAMES`): Transmits names of up to 8 party roster members (`RaidState.FracturedArchive.js:803`)
- Script `10036` (`HUD_TIMER`): Arguments `(ticks, isRunningFlag)`:
  - `(0, 1)`: Prior to first challenge (`RaidState.FracturedArchive.js:821, 828`)
  - `(ticks, 0)`: While challenge is running (`RaidState.FracturedArchive.js:821, 828`)
  - `(ticks, 1)`: Once raid is fully completed (`RaidState.FracturedArchive.js:821, 828`)

### Varbits & Slot Health Formula
- `tfa_client_partyslot`: Sets viewer's own slot (1-based index, or 0 for external watcher) (`RaidState.FracturedArchive.js:801`)
- Member Status Mapping (`SLOT`, `Shared.FracturedArchive.js:237`, `RaidState.FracturedArchive.js:840-848`):
  - `SLOT.EMPTY = 0`: Vacant roster slot
  - `SLOT.AWAY = 31`: Player not in current room or transitioning
  - `SLOT.DEAD = 30`: Player dead / spectating
  - `1..27`: Health ratio scale (27 levels):
    $$\text{Status} = 1 + \operatorname{round}\left(26 \times \frac{\text{Current HP}}{\text{Max HP}}\right)$$
- Slot Varbits: `tfa_client_p0` through `tfa_client_p7` (`Shared.ids().varbit.SLOTS`) (`RaidState.FracturedArchive.js:857-865`)

### Boss Health Bars
- **Primary Bar**: Emits `"boss-hud:show"` with `{ player, npcId, current, maximum, colours }` (`RaidState.FracturedArchive.js:359`)
- **Extra Bar** (e.g. Smorks, Ocellus charging): Emits `"boss-hud:extra"` with `{ player, current, maximum, colours }` (`RaidState.FracturedArchive.js:373`)
- **Hide Bar**: Emits `"boss-hud:hide"` (`RaidState.FracturedArchive.js:379`)

---

## Room Base Class (`Room`, `RaidState.FracturedArchive.js:146-434`)
- **Scaling Formula (`scaled(table, size)`)**:
  - Minimum scaled size: `2` (`Room.size = Math.max(2, raid.partySize())`, `RaidState.FracturedArchive.js:156, 183, 192, 500`).
  - If party size exceeds captured table maximum, scales linearly by the step between the last two sizes:
    $$\text{Value} = \text{table}[\text{last}] + (\text{table}[\text{last}] - \text{table}[\text{secondLast}]) \times (\text{size} - \text{last})$$
    Source: `RaidState.FracturedArchive.js:197-198`.
- **NPC Spawning (`spawn`)**:
  - Applies `__skipDefaultRespawn = true`, flags `combat:no-retaliate`, `interaction:keep`, `combat:no-regen` for scripted NPCs (`RaidState.FracturedArchive.js:255-264`).
  - Supports client opacity fade-in over cycles (`fadeIn`) via `npc.fade(0, { from: 255, endCycles: fadeIn })` (`RaidState.FracturedArchive.js:268`).
- **Combat Style Simulation (`styledHit`, `strike`)**:
  - Instantiates `PendingHit` with `CombatMethod` matching style (`melee`, `ranged`, `magic`) (`RaidState.FracturedArchive.js:401-409, 1289-1301`).
  - Protection prayer scales damage by `prayerMultiplier` (default 0, i.e. 100% block) (`RaidState.FracturedArchive.js:406`).

---

## Spectating Mechanics & Inventory Mirroring

### Dead Players
- Placed on spectator tile: `room.worldLoc(room.def.spectate ?? TILE.SPECTATE)` (`RaidState.FracturedArchive.js:916`).
- Set `untargetable(true)`, movement blocked, combat reset (`RaidState.FracturedArchive.js:918-920`).
- Sets varbit `tfa_client_spectate_mode = 1`, `tfa_client_spectate_slot = 0` (`RaidState.FracturedArchive.js:922-923`).
- Closes side tabs: `SIDE_INVENTORY` and `SIDE_COMBAT` (`RaidState.FracturedArchive.js:924-925`).

### External Watchers (from Strategy Board)
- Added via `addWatcher(player)` (`RaidState.FracturedArchive.js:622-650`).
- Parked at coordinate `mx * 64 + 62, my * 64 + 1, z` of room's square (`RaidState.FracturedArchive.js:654`).
- Sets varbit `tfa_client_spectate_mode = 2` (`RaidState.FracturedArchive.js:636`).
- Broadcasts count to all viewers via varbit `tfa_client_num_external_spectators` (`RaidState.FracturedArchive.js:705`).

### Clicking HUD Slots to Spectate (`spectateSlot`, `RaidState.FracturedArchive.js:930-953`)
- `slot === -1`: Views whole room via `room.def.camera` target coordinate (`RaidState.FracturedArchive.js:936, 1168`).
- `slot >= 0`: Locks camera onto player target via `sendCameraTarget({ player: target.getIndex() })` (`RaidState.FracturedArchive.js:1167`).
- Opens `tfa_spectate_hud_inv` (ID 978) on `SIDE_INVENTORY` (`RaidState.FracturedArchive.js:949`).
- Runs client script `158` (`INVOTHER_INIT_SCRIPT`) targeting component `tfa_spectate_hud_inv:items` with inventory key `INVENTORY_INV + OTHER_INVENTORY` = `93 + 32768 = 32861` (`RaidState.FracturedArchive.js:951, 962`).

---

## Completeness
**Complete**: Full raid state container, room lifecycle, boss HUD dispatching, spectator tracking, timer calculations, and wipe cleanup routines implemented.
