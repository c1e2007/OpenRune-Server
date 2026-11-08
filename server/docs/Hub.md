# Fractured Archive: Hub & Nexus Specification

**Source File:** `server/plugins/minigames/tfa/Hub.FracturedArchive.js`  
**Referenced Data:** `server/plugins/minigames/data/fractured-archive.json` (`hub`)  
**Status:** Complete (with noted uncaptured room stubs for Moia and Dagon'hai)

---

## 1. Overview & Purpose
`HubRoom` manages the central chamber ("The Nexus") linking encounters in the Fractured Archive (`Hub.FracturedArchive.js:3-22`). It controls:
1. Dynamic section doors leading to each encounter wing.
2. The instanced Nexus chamber on level 2 created between bosses from template chunk `[x: 4096, y: 5568, plane: 2, 8x8 chunks]` (`Hub.FracturedArchive.js:91-113`).
3. Alliance support staff spawns and ambient overhead dialogue after each boss (`Hub.FracturedArchive.js:196-208`).
4. Return navigation via the Alliance Navigator NPC back to Nexus level 2 (`Hub.FracturedArchive.js:300-308`).
5. Entry into the final chamber (Ocellus) once 3 bosses have been defeated (`Hub.FracturedArchive.js:287-297`).

---

## 2. Geometry, Sections & Pathing

### 2.1 Door Geometry (`SIDES` & `SECTIONS`)
The Nexus spans three tiers of doors on the West (`x: 4113`) and East (`x: 4141`) walls (`Hub.FracturedArchive.js:31-37`):

| Section | Y Coord | West Wing (face: 3) | East Wing (face: 1) | Return Tile (beside door on lvl 2) |
|---|---|---|---|---|
| **Section 1** | `5584` | **Ezekiel** (`"EZEKIEL"`) | **Bork** (`"BORK"`) | West: `[4116, 5586, 2]`, East: `[4139, 5586, 2]` |
| **Section 2** | `5597` | *Unimplemented* (`null` - Moia) | **Dreadnoth** (`"DREADNOTH"`) | West: `[4116, 5599, 2]`, East: `[4139, 5599, 2]` |
| **Section 3** | `5610` | *Unimplemented* (`null` - Dagon'hai) | **Xarth** (`"XARTH"`) | West: `[4116, 5612, 2]`, East: `[4139, 5612, 2]` |

- **Archive Door to Ocellus:** `x: 4124, y: 5621, z: 2, face: 0` (`Hub.FracturedArchive.js:38`).
- **Template Chunks:** `x: 4096, y: 5568, plane: 2`, width/height: 8 chunks (`8x8`) copied to instance plane 0/1 (`Hub.FracturedArchive.js:91-111`).

---

## 3. Identifiers

### 3.1 NPCs
| Identifier Symbol / Name | Cache Key | Usage / Citation |
|---|---|---|
| `Alliance Navigator` | `"alliance_navigator" (ID: `16700`)` | Placed in completed boss chambers; interacts with "Follow" / "Quick-follow" (`Hub.FracturedArchive.js:300-308`, `315`) |
| `Eva Cashiens` | `"eva_cashien_sword" (ID: `16725`)` / `"eva_cashien" (ID: `16697`)` | Alliance commander in Nexus visits (`fractured-archive.json:hub.visits`, `Hub.FracturedArchive.js:198`) |
| `Armacus Selles` | `"armacus_selles" (ID: `16696`)` | Alliance commander (`fractured-archive.json:hub.visits`) |
| `Quartermaster` | `"tfa_midraid_supplies_npc" (ID: `16761`)` | Resupply shop NPC present in visit 2 (`fractured-archive.json:hub.visits`) |
| `Alliance Druids` | `"alliance_druid_1" (ID: `16716`)`, `"alliance_druid_2" (ID: `16717`)` | Alliance support staff (`fractured-archive.json:hub.visits`) |
| `Alliance Temple Knights` | `"alliance_temple_knight_1" (ID: `16714`)`, `"alliance_temple_knight_2" (ID: `16715`)` | Alliance support staff (`fractured-archive.json:hub.visits`) |
| `Alliance Guardians` | `"alliance_guardian_of_armadyl_2" (ID: `16719`)`, `_4`, `_6` | Alliance support staff (`fractured-archive.json:hub.visits`) |

### 3.2 Game Objects
| Identifier Symbol / Name | Cache Key | Usage / Citation |
|---|---|---|
| `SECTION_DOOR` | `Shared.id("loc", "SECTION_DOOR")` | Closed section door (`Hub.FracturedArchive.js:61`, `273`) |
| Section 1 Door West | `"tfa_nexus_section1_door_west_slightly" (ID: `63089`)` / `"_opened"` | Open state (`Hub.FracturedArchive.js:44-46`) |
| Section 1 Door East | `"tfa_nexus_section1_door_east_slightly" (ID: `63092`)` / `"_opened"` | Open state (`Hub.FracturedArchive.js:44-46`) |
| Section 2 Door West | `"tfa_nexus_section2_door_west_slightly" (ID: `63097`)` / `"_opened"` | Open state (`Hub.FracturedArchive.js:44-46`) |
| Section 2 Door East | `"tfa_nexus_section2_door_east_slightly" (ID: `63100`)` / `"_opened"` | Open state (`Hub.FracturedArchive.js:44-46`) |
| Section 3 Door West | `"tfa_nexus_section3_door_west_slightly" (ID: `63103`)` / `"_opened"` | Open state (`Hub.FracturedArchive.js:44-46`) |
| Section 3 Door East | `"tfa_nexus_section3_door_east_slightly" (ID: `63106`)` / `"_opened"` | Open state (`Hub.FracturedArchive.js:44-46`) |
| `OCELLUS_DOOR` | `Shared.id("loc", "OCELLUS_DOOR")` | Closed Archive Door (`Hub.FracturedArchive.js:195`) |
| `OCELLUS_DOOR_OPEN` | `Shared.id("loc", "OCELLUS_DOOR_OPEN")` | Open Archive Door when section >= 3 (`Hub.FracturedArchive.js:195`) |
| Wheelbarrow | `"tfa_loot_wheelbarrow" (ID: `63302`)` | Loot wheelbarrow at `[4130, 5608, 2, face: 0]` on visit 2 (`Hub.FracturedArchive.js:203-204`, `fractured-archive.json:hub.wheelbarrow`) |

---

## 4. Timings & Mechanics

| Parameter | Value | Description / Citation |
|---|---|---|
| `DOOR_OPENS` | 3 ticks | Delay after Guardian dies before slightly door swaps to slightly_opened (`Hub.FracturedArchive.js:40`, `80`) |
| `linesEvery` | 12 ticks | Ambient overhead chatter interval for Alliance staff (`fractured-archive.json:hub.linesEvery`, `Hub.FracturedArchive.js:205`) |
| Teleportation | Blocked | `canTeleport` returns false: "You can't teleport out of the Archive." (`Hub.FracturedArchive.js:137-139`) |
| Pets | Blocked | `allowSummonPet` returns false (`Hub.FracturedArchive.js:120`) |
| Logout handling | Tile redirect | Moves logging out player to `Shared.TILE.LEAVE` (`[3674, 3218, 0]`) (`Hub.FracturedArchive.js:126`) |

---

## 5. Interactions & Flow

### 5.1 Door Selection (`takeDoor`)
- Interactions: `Enter` (prompts confirmation: "Enter this chamber?" -> Yes/No) or `Quick-enter` (skips confirmation) (`Hub.FracturedArchive.js:239-265`, `278-284`).
- Conditions:
  - If door's section is not `raid.section + 1`, rejects: *"That way isn't open yet."* (`Hub.FracturedArchive.js:246-248`).
  - If party has already picked the opposite side for this section: *"Your party has already gone the other way."* (`Hub.FracturedArchive.js:250-253`).
  - Upon entry: locks `raid.path[section] = door.side` and calls `closeOtherSide(raid, door)`, replacing the other door with `loc.SECTION_DOOR` (`Hub.FracturedArchive.js:256-259`, `268-276`).
  - Moves player into the boss chamber (`raid.moveTo(player, bossKey)`) (`Hub.FracturedArchive.js:260`).

### 5.2 Returning to Hub (`followNavigator`)
- Interacting with `Alliance Navigator` ("Follow" or "Quick-follow"):
  - Checks if room is completed (`Hub.FracturedArchive.js:305`).
  - Moves player to `"HUB"` at `returnTile(section, side)` (`Hub.FracturedArchive.js:306`):
    - West side return: `[4116, y + 2, 2]`
    - East side return: `[4139, y + 2, 2]`

### 5.3 Archive Door to Ocellus (`enterOcellus`)
- Interacting with `Archive Door` at `y: 5621`:
  - If `raid.section < 3`: rejected with *"That way isn't open yet."* (`Hub.FracturedArchive.js:291-294`).
  - If `raid.section >= 3`: executes `raid.moveTo(player, "OCELLUS")` (`Hub.FracturedArchive.js:295`).

---

## 6. Unfinished / Stubbed Elements
1. **Section 2 West (Moia):** `SECTIONS[2].west` is set to `null` (`Hub.FracturedArchive.js:35`). The door remains locked/inaccessible because the boss fight was never captured in TSPS.
2. **Section 3 West (Dagon'hai):** `SECTIONS[3].west` is set to `null` (`Hub.FracturedArchive.js:36`). The door remains locked/inaccessible because the boss fight was never captured in TSPS.
