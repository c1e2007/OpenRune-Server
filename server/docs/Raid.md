# Raid.FracturedArchive.js Spec

## Purpose
Handles raid-wide entry triggers at the Archive Door, passageway exit/abandon prompts, item protection on death during a raid, death event routing, transporter portal interactions, external spectator HUD leave clicks, and post-logout recovery.

- **Source File**: `server/plugins/minigames/tfa/Raid.FracturedArchive.js` (lines 1–211)

---

## Objects, Varbits & Attributes

### Objects (`loc`)
- `"Archive Door"`: Entrance from lobby into raid (`Raid.FracturedArchive.js:199`)
- `"Passageway"`: Exit doorway out of raid (`Raid.FracturedArchive.js:200`)
- `"Archive transporter"`: Portal from boss lobby into arena (`Raid.FracturedArchive.js:201`)
  - IDs: Object `63087` (standard boss transporter), `63134` (Dreadnoth's arena transporter) (`Raid.FracturedArchive.js:106`)

### Attributes
- `"fractured-archive:skip-entry-warning"` (`ATTR_SKIP_WARNING`): Boolean, saved when player selects "Yes, and don't ask again." (`Raid.FracturedArchive.js:18, 55, 196`)
- `"fractured-archive:logout"` (`Raid.ATTR_LOGOUT`): Saved `{ raid, fight }` state (`Raid.FracturedArchive.js:161, 197`)
- `"fractured-archive:deaths"` (`Raid.ATTR_DEATHS`): Integer lifetime raid death counter (`Raid.FracturedArchive.js:198`)

---

## Entry and Exit Conditions

### Archive Door Entry (`enterArchive`, `Raid.FracturedArchive.js:32-60`)
- Condition 1: Player must be in a party (`Parties.partyOf(player)`). If not: `"You need to be in a party to enter the Archive. Inspect the Grouping Board to form or join one."` (`Raid.FracturedArchive.js:36-39`).
- Condition 2: If raid has not started, player must be leader: `"Your leader, <leaderName>, must enter first."` (`Raid.FracturedArchive.js:40-43`).
- Condition 3: If raid is active, late joins are rejected if `!party.raid.canJoin()`: `"Your party has already started the challenge. You can't join them now."` (`Raid.FracturedArchive.js:22, 44-47`).
- Confirmation Dialog:
  - Text: `"You are about to enter the Fractured Archive which is not a safe area. In addition, be aware that the raid uses various flashing effects that may cause discomfort to some users. Are you sure you wish to enter?"` (`Raid.FracturedArchive.js:20`)
  - Options:
    1. `"Yes."` -> Calls `goIn(player)` (`Raid.FracturedArchive.js:53`)
    2. `"Yes, and don't ask again."` -> Sets `ATTR_SKIP_WARNING = true`, calls `goIn(player)` (`Raid.FracturedArchive.js:54-57`)
    3. `"No."` -> Closes dialogue (`Raid.FracturedArchive.js:58`)

### Passageway Exit / Abandon (`exitArchive`, `Raid.FracturedArchive.js:72-79`)
- Confirmation Dialog:
  - Text: `"You are about to <col=ad2800>abandon the raid</col>. If you do this, you <col=ad2800>will not</col> be able to return to your current run."` (`Raid.FracturedArchive.js:23`)
  - Prompt: `"Abandon the raid?"`
    - Option 1: `"Yes, abandon the raid."` -> Calls `raid.abandon(player)` (`Raid.FracturedArchive.js:76`)
    - Option 2: `"No, I want to stay."` -> Cancels (`Raid.FracturedArchive.js:77`)

---

## Deaths & Item Protection
- **`onShouldDropItemsOnDeath` (`keepItemsOnDeath`, `Raid.FracturedArchive.js:84-87`)**:
  - Sets `event.shouldDrop = false` while in active raid area (`raidIn(player)`). Items are retained with the dead player during the encounter and only lost if the entire party wipes.
- **`onPlayerDeath` (`dieInArchive`, `Raid.FracturedArchive.js:95-103`)**:
  - Sets `event.handled = true`, passes execution to `raid.onPlayerDied(player)`.

---

## Boss Transporter Mechanics (`useTransporter`, `Raid.FracturedArchive.js:111-124`)
- Interaction: `"Use"` or `"Quick-use"` on Archive transporter (`loc.63087` or `loc.63134`).
- Player is teleported to `room.def.transporter` arrival tile.
- If room is `STAGE.IDLE` and player `startsChallenge(raid, room, player)` (leader or first member present if leader is elsewhere):
  - Sets `room.starter = player` and invokes `room.start()` (`Raid.FracturedArchive.js:119-122`).

---

## Reconnection & Logout Recovery (`returnAfterLogout`, `Raid.FracturedArchive.js:160-176`)
- Reads persistent attribute `Raid.ATTR_LOGOUT` (`{ raid, fight }`).
- If raid is still active: Attempts `raid.rejoin(player)`.
- If raid has ended and `left.fight === true`:
  - Moves player to `Shared.TILE.WIPE_RETURN` (`{ x: 4130, y: 5560, z: 0 }`).
  - Calls `PlayerDeathTask.loseItemsAsDeath(player, TILE.WIPE_RETURN)` (items convert to gravestone as standard death).
  - Sends message: `"Your party could not be found. You failed to survive the Fractured Archive."` (`Raid.FracturedArchive.js:169-173`).
- If player is stranded anywhere in Archive squares (`Shared.inArchive`): Moves to `Shared.TILE.LEAVE` (`{ x: 4128, y: 5559, z: 0 }`) (`Raid.FracturedArchive.js:175`).

---

## Room Attack/Death Delegation (`Raid.FracturedArchive.js:180-192`)
- `onNpcHitModify`: Delegates to `npc.__tfaRoom.modifyHit(npc, hit)`.
- `onNpcBeforeDeath`: Delegates to `npc.__tfaRoom.holdsOn(npc)` (cancels death if true).
- `onNpcDeath`: Delegates to `npc.__tfaRoom.onNpcDeath(npc, event)`.

---

## Completeness
**Complete**: Full raid entry gating, abandon flow, death protection, transporter triggers, logout item reconciliation, and combat hooks implemented.
