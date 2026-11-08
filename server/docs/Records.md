# Records.FracturedArchive.js Spec

## Purpose
Governs player raid history and statistics tracking, the Alliance Records interface (`tfa_stats`, ID 979), the secret Living Records reward room, the Archive Key drop, Strange Door unlocking, and claiming the 5 tiers of Living Record cape rewards.

- **Source File**: `server/plugins/minigames/tfa/Records.FracturedArchive.js` (lines 1–335)

---

## Objects, Items, Varbits & Parameters

### Items (`obj`)
- `tfa_records_room_key` ("Archive key"): Key dropped by Archive Guardian to unlock Strange door (`Records.FracturedArchive.js:80`)
- `LIVING_RECORD_TIER_1_` through `LIVING_RECORD_TIER_5_`: Living Record capes (`Records.FracturedArchive.js:23-25`)

### Objects (`loc`)
- `"Strange door"`: Locked barrier leading into the Records room (`Records.FracturedArchive.js:314`)
- `"Records room"`: Portal/door object to enter records room (`Records.FracturedArchive.js:315`)
- `"Exit"` (`ObjectIdentifiers.EXIT_38`): Exit doorway inside Records room (`Records.FracturedArchive.js:175, 316`)
- `LIVING_RECORD_OBJECTS`: `"Living Record (tier 1)"` to `"Living Record (tier 5)"` (`Records.FracturedArchive.js:26-28, 317-321`)
- `"Alliance records"`: Grouping scoreboard in lobby (`Records.FracturedArchive.js:323`)

### Varbits (`varbit`)
- `tfa_records_room_unlocked`: `1` once the strange door is permanently opened (`Records.FracturedArchive.js:122`)
- `tfa_cape_claim_t1_visible` to `tfa_cape_claim_t5_visible`: Controls visibility of each cape pedestal (`Records.FracturedArchive.js:30, 125`)

### Cache Parameters
- `CLAIM_REQUIREMENT_PARAM = 2722`: Integer parameter on cape items storing required raid completions:
  - Tier 1: `100` completions (`Records.FracturedArchive.js:83-87`)
  - Tier 2: `500` completions (`Records.FracturedArchive.js:83-87`)
  - Tier 3: `1000` completions (`Records.FracturedArchive.js:83-87`)
  - Tier 4: `1500` completions (`Records.FracturedArchive.js:83-87`)
  - Tier 5: `2000` completions (`Records.FracturedArchive.js:83-87`)

---

## Coordinates & Placements
- **Records Room Entrance Tile**: `ROOM_ARRIVAL = { x: 4108, y: 5573 }` (Plane `1` if entered from plane 0, or plane `3` if entered from plane 2) (`Records.FracturedArchive.js:41, 166-167`)
- **Records Room Exit Tile**: `ROOM_DEPARTURE = { x: 4124, y: 5573 }` (Plane `0` or `2`) (`Records.FracturedArchive.js:42, 176-177`)

---

## Mechanics & State Transitions

### Archive Key Acquisition & Strange Door Unlock
1. **Drop Condition (`onRoomComplete`, `Records.FracturedArchive.js:182-195`)**:
   - Boss killed: `"GUARDIAN"` (`Records.FracturedArchive.js:183`).
   - Player must have $\ge 100$ overall completions (`completionsOf(player) >= 100`) (`Records.FracturedArchive.js:184, 188`).
   - Player must not already have the door unlocked (`!recordsUnlocked(player)`) and must not already own `tfa_records_room_key` in inventory, equipment, or bank (`Records.FracturedArchive.js:188`).
   - Drops `tfa_records_room_key` on the ground at Guardian's death tile and sends message: `"A small object falls out of the defeated Archive Guardian."` (`Records.FracturedArchive.js:37, 191-194`).
2. **Key Usage (`useKeyOnDoor`, `Records.FracturedArchive.js:142-152`)**:
   - Using Archive key on Strange door consumes 1 key (`deleteNumber(key, 1)`).
   - Sets persistent attribute `"fractured-archive:records-room-unlocked"` = `true` (`Records.FracturedArchive.js:20, 147`).
   - Sets varbit `tfa_records_room_unlocked` = `1` (`Records.FracturedArchive.js:122`).
   - Shows dialogue: `"As you insert the key into the door, the vines on the key shift and intertwine with the lock itself. You hear a click as the door unlocks."` (`Records.FracturedArchive.js:39, 149`).
3. **Entrance Restriction (`enterRecordsRoom`, `Records.FracturedArchive.js:159-169`)**:
   - Blocked if the Archive Guardian is actively engaged: `"The door has sealed itself while the Archive Guardian is active."` (`Records.FracturedArchive.js:38, 162-164`).

### Living Record Cape Pedestals
- **Inspecting (`inspectRecord`, `Records.FracturedArchive.js:216-222`)**: Shows 2 dialogue boxes:
  1. `"These ancient capes were awarded to the archivists of this place. Today they are used to honour those who defend them."` (`Records.FracturedArchive.js:33`)
  2. `"While many archivists travelled the world, some remained behind in the Archive. This cape was given to recognise their work."` (`Records.FracturedArchive.js:34`)
  3. `"<required> completions required."` (`Records.FracturedArchive.js:220`)
- **Claiming (`claimRecord`, `Records.FracturedArchive.js:198-214`)**:
  - Requires completions $\ge$ tier requirement (`Records.FracturedArchive.js:203`).
  - Allowed only if player does not currently own the cape in inventory, equipment, or bank (`Records.FracturedArchive.js:203`).
  - Requires at least 1 free inventory slot (`Records.FracturedArchive.js:204-207`).
  - Adds cape item to inventory and credits collection log (`Records.FracturedArchive.js:208-211`).

---

## Alliance Records Statistics Interface (`tfa_stats`, 979)

### Scripts & Sentinels
- `STATS_OPEN_SCRIPT = 10102`: Called on interface open (`Records.FracturedArchive.js:47, 251`).
- `STATS_SCRIPT = 10125`: Sends individual table row (`Records.FracturedArchive.js:45, 265, 269`).
  - Arguments: `(categoryDbRow, rowDbRow, partySize, BLANK, 0, personalValue, BLANK, BLANK, BLANK)`
- `STATS_DONE_SCRIPT = 10124`: Finalizes table draw (`Records.FracturedArchive.js:46, 271`).
- Sentinel `BLANK = -2147483648`: Represents an unpopulated/blank numeric cell (`Records.FracturedArchive.js:44`).

### Categories & Rows
- Categories (`CATEGORIES`, `Records.FracturedArchive.js:50-60`): `overall`, `GUARDIAN`, `BORK`, `DAGONHAI`, `EZEKIEL`, `MOIA`, `OCELLUS`, `DREADNOTH`, `XARTH`.
- Overall Rows (`OVERALL_ROWS`, `Records.FracturedArchive.js:71`): `attempts`, `completions`, `deaths`, `wipes`, `failures`, `time`.
- Boss Rows (`BOSS_ROWS`, `Records.FracturedArchive.js:72`): `attempts`, `completions`, `practice`, `deaths`, `time`.
- `time` row is populated across all party sizes `1..8` (`Shared.MAX_PARTY_SIZE = 8`) (`Records.FracturedArchive.js:264-266`).

---

## Completeness
**Complete**: Full records database, key drop logic, door locks, cape claim requirements, and client script serialization implemented.
