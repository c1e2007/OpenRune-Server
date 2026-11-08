# Fractured Archive: Ocellus Specification

**Source File:** `server/plugins/minigames/tfa/Ocellus.FracturedArchive.js`  
**Status:** Complete

---

## 1. Overview & Purpose
`OcellusRoom` implements the final climactic boss encounter of the Fractured Archive on Level 1 (`Ocellus.FracturedArchive.js:3-59`). The encounter proceeds through four intricate phases and a final stand:
1. **Phase 1 (The Hooded Figure):** Corner-to-corner pathing with Protect from Melee, energy tendrils charging his inner reservoir, chip damage interception, and center threshold expenditures.
2. **Phase 2 (The Cross & Portals):** 123-tick survival gauntlet across 4 quadrants divided by portal walls, matching safe orange line intersections, dodging purple floor eruptions, and using emergency escape portals.
3. **Phase 3 (Falling Arena):** Collapse of the central cross into stepping stones. Rotational combat in 4 quadrants with cog prayer puzzles, void vines, untether floor slams, and void flare adds, while quadrants collapse at 75%, 50%, and 25% HP.
4. **Final Stand (The Last Quadrant):** 60-tick loop alternating between Risen (Deflect Melee, near void, soul theft) and Grounded (Deflect Ranged, far void, soul theft) states with hybrid soul split strikes.
5. **Victory:** Spawns The Blade leading to the Vault.

---

## 2. Geometry & Spawns

All entities operate on Level 1 (`z = 1`) within the spatial box `minX: 4115, maxX: 4139, minY: 5661, maxY: 5685` (`Ocellus.FracturedArchive.js:66-79`, `1710-1715`):
- **Arena Center:** `x: 4127, y: 5673, z: 1` (`Ocellus.FracturedArchive.js:66`)
- **Boss Center Footprint (3x3):** `x: 4126, y: 5672, z: 1` (`Ocellus.FracturedArchive.js:68`)
- **Initial Figure Spawn:** `x: 4126, y: 5669, z: 1`, faces NORTH (`Ocellus.FracturedArchive.js:70`, `218`)
- **Entrance Gate:** `x: 4127, y: 5660, z: 1` (`Ocellus.FracturedArchive.js:72`, `249-250`)
- **Phase 1 Corners (Counter-Clockwise):**
  - Southeast: `[4132, 5666]`
  - Northeast: `[4132, 5678]`
  - Northwest: `[4120, 5678]`
  - Southwest: `[4120, 5666]` (`Ocellus.FracturedArchive.js:146`)
- **The 4 Censers (Corner Alters):**
  - Saradomin (Heal): `x: 4138, y: 5662` (SE) (`Ocellus.FracturedArchive.js:74`)
  - Armadylean (Ranged Max): `x: 4116, y: 5662` (SW) (`Ocellus.FracturedArchive.js:75`)
  - Zarosian (Special Attack): `x: 4116, y: 5684` (NW) (`Ocellus.FracturedArchive.js:76`)
  - Bandosian (Melee Max): `x: 4138, y: 5684` (NE) (`Ocellus.FracturedArchive.js:77`)

---

## 3. Identifiers

### 3.1 NPCs
| Identifier Symbol / Name | Cache ID / Key | Details / Citation |
|---|---|---|
| `Hooded Figure (Intro)` | `16671` (`"tfa_ocellus_intro" (ID: `16671`)`) | Pre-combat NPC (`Ocellus.FracturedArchive.js:9`, `218`) |
| `Ocellus (Unmet / Met)` | `16672` (unmet), `16673` (met) | Dialog variants (`Ocellus.FracturedArchive.js:9`, `1839`) |
| `Ocellus (Phase 1)` | `16674` (`"tfa_ocellus_p1" (ID: `16674`)`) | Phase 1 boss entity (`Ocellus.FracturedArchive.js:11`, `252`) |
| `Ocellus (Phase 2)` | `16675` (`"tfa_ocellus_p2" (ID: `16675`)`) | Phase 2 boss entity (`Ocellus.FracturedArchive.js:26`, `537`) |
| `The Blade Hitbox` | `16676` (`"tfa_ocellus_p2_sword_hitbox" (ID: `16676`)`) | Phase 2 damage sponge (100k HP) (`Ocellus.FracturedArchive.js:27`, `554`) |
| `Ocellus (Phase 3)` | `16677` (`"tfa_ocellus_p3" (ID: `16677`)`) | Phase 3 & Final Stand boss entity (`Ocellus.FracturedArchive.js:34`, `768`) |
| `Void Vine` | `"tfa_ocellus_p3_void_vine" (ID: `16681`)` | Entangling vine minion (45 HP) (`Ocellus.FracturedArchive.js:1024-1026`) |
| `Void Flare: Siphon` | `"tfa_ocellus_p3_bombportal_heal" (ID: `16679`)` | Healing flare add (44 HP) (`Ocellus.FracturedArchive.js:210`, `1116`) |
| `Void Flare: Augmenter` | `"tfa_ocellus_p3_bombportal_buff" (ID: `16680`)` | Buff flare add (44 HP) (`Ocellus.FracturedArchive.js:210`, `1116`) |
| `Void Flare: Rift` | `"tfa_ocellus_p3_bombportal_basic" (ID: `16678`)` | Damage detonation flare add (44 HP) (`Ocellus.FracturedArchive.js:210`, `1116`) |
| `The Blade (Vault Exit)` | `16683` (`"tfa_blade_npc_vault_entry" (ID: `16683`)`) | Victory portal to Vault (`Ocellus.FracturedArchive.js:53`, `1629`) |

### 3.2 Game Objects & Scenery
| Key / Name | Usage / Details | Citation |
|---|---|---|
| `tfa_wallkit_archive03_entrance02_closed` (ID: `62952`)| Closed entrance wall | `Ocellus.FracturedArchive.js:250` |
| `tfa_wallkit_archive03_center01_blockwalk` (ID: `62956`)| Central blocking object | `Ocellus.FracturedArchive.js:454`, `550` |
| `tfa_the_blade1_idle0` (ID: `62707`)/ `idle2` | Central blade object | `Ocellus.FracturedArchive.js:556`, `673` |
| `tfa_ocellus_quadrant_wall_inactive` (ID: `62684`)/ `active` | Portal wall objects (24 total) | `Ocellus.FracturedArchive.js:572`, `598` |
| `tfa_ocellus_quadrant_barrier_01` (ID: `63000`)/ `02` | Phase 3 quadrant perimeter barriers | `Ocellus.FracturedArchive.js:171-184`, `835` |
| `tfa_ocellus_platform_jump_*` | 3 stepping stones per arm (`CROSSINGS`) | `Ocellus.FracturedArchive.js:192-201`, `781` |
| `tfa_wallkit_archive03_slice_collapse_*` | Collapsing quadrant floor slices | `Ocellus.FracturedArchive.js:171-185`, `1211` |
| `tfa_ocellus_void_degen_*` | Void degen floor patches (bomb, aoe, insolence) | `Ocellus.FracturedArchive.js:864`, `958`, `1010` |
| `tfa_ocellus_artifact_*` / `*_inactive` | Censer alters (4 corner structures) | `Ocellus.FracturedArchive.js:74-77`, `219`, `1649` |

### 3.3 Music Tracks & Varbits
- **Music:** `893` ("Artifacts of Old" - Phase 1), `894` ("Ascension" - Phase 2 onwards) (`Ocellus.FracturedArchive.js:54`, `546`).
- **Varbit:** `tfa_ocellus_met` (persisted attribute `fractured-archive:ocellus-met`) (`Ocellus.FracturedArchive.js:1763-1773`).

---

## 4. Stats & Scaling

### 4.1 Hitpoints Scaling
Scaled by party size clamped to 2..6 (`Ocellus.FracturedArchive.js:80-81`, `254`, `540`):
| Party Size | Phase 1 HP (`P1_HP`) | Phase 3 / Shared Pool (`P3_HP`) |
|---|---|---|
| 2 Players | 2,500 | 5,250 |
| 3 Players | 3,630 | 7,610 |
| 4 Players | 4,680 | 9,820 |
| 5 Players | 5,730 | 12,020 |
| 6 Players | 6,780 | 14,220 (calculated ratio) |

### 4.2 Headbars & Hitsplats
- **Phase 1 Bar:** Headbar ID `10`, width `100`; Hitsplat types `18` (self), `19` (others); Secondary charge bar `96` max (`EXTRA_MAX = 96`), colors `[5280, 21088, 28480]` (`Ocellus.FracturedArchive.js:87-90`, `253-260`).
- **Phase 3 Bar:** Headbar ID `19`, width `100`; tracks shared health pool (`Ocellus.FracturedArchive.js:87`, `280`, `769`).
- **Heal Hitsplat:** Type `6` (`Ocellus.FracturedArchive.js:88`).

---

## 5. Phase-by-Phase Mechanics & Timings

### 5.1 Phase 1: Tendrils & Central Expenditure
- **Movement:** Walks between 4 corners in counter-clockwise order (`SE -> NE -> NW -> SW`). Protect from Melee active while walking (`protectMelee(true)`: head icon 0, 100% melee immunity) (`Ocellus.FracturedArchive.js:303-305`, `512-514`, `1541-1544`).
- **Basic Attacks:** Every 5 ticks (`TIME.BASIC = 5`), fires fireball (ranged) or water ball (magic) (50/50) at all players (`DAMAGE.BASIC = 25`, 100% prayer block) (`Ocellus.FracturedArchive.js:415-425`).
- **Corner Tendrils:** Spawns 7 tendrils, 2 ticks apart (`TIME.CRACK_GAP = 2`), extending 8 tiles outward. 5 ticks later (`TIME.CRACK_FLOWS = 5`), green energy pulses inward:
  - If a player stands on crack: intercepts energy, prevents charge, and heals all chip damage taken since last intercept (`Ocellus.FracturedArchive.js:385-412`).
  - If unintercepted: increases Ocellus charge by `2` (`CHARGE_PER_TENDRIL = 2`) (`Ocellus.FracturedArchive.js:390`).
  - 6 ticks after last tendril: explodes 2-tile ring around footprint (`DAMAGE.EXPLODE = 35`) (`Ocellus.FracturedArchive.js:431-447`).
- **Center Thresholds:** At `66.6%` (2/3) and `25%` HP:
  - Teleports to center (`TIME.TELEPORT = 4`). Fires 2 tendrils on each of 4 sides clockwise with explosions (`Ocellus.FracturedArchive.js:451-470`).
  - Releases charge:
    - If `charge >= 12`: *"Embrace... annihilation..."* deals `80..90` unblockable true damage (`Ocellus.FracturedArchive.js:134`, `141`, `495-506`).
    - If `charge < 12`: *"Death... awaits..."* deals `17..18` damage (`Ocellus.FracturedArchive.js:134`, `495-506`).
- **Phase Transition:** At 1 HP, shouts *"You... will disappear..."*, teleports to center, and initiates 10-tick transformation into Phase 2 (`Ocellus.FracturedArchive.js:520-536`).

---

### 5.2 Phase 2: The Cross & The Blade (123 Ticks)
- **Duration:** Exactly 123 ticks (`TIME.PHASE_TWO = 123`) (`Ocellus.FracturedArchive.js:109`, `566`).
- **The Blade (16676):** Stands at center (100k HP). Players attack it; `43%` of damage dealt is deducted from the shared Phase 3 pool (`DAMAGE.BLADE_SHARE = 0.43`) (`Ocellus.FracturedArchive.js:138`, `1549-1552`).
- **Portal Gauntlet (42 Ticks per Quadrant):**
  - Quadrant cycles clockwise: `NW -> NE -> SE -> SW` (`Ocellus.FracturedArchive.js:168`, `606-617`).
  - 6 volleys spaced 5 ticks apart (`TIME.VOLLEYS = 6`, `TIME.VOLLEY = 5`).
  - Portals on adjacent arms turn purple and fire 2-tile wide beams across quadrant (`DAMAGE.PORTAL = [20, 25]`).
  - Exactly one portal per arm remains orange (`ORANGE` matrix); the 2x2 intersection of orange lanes is completely safe (`Ocellus.FracturedArchive.js:155-165`, `624-640`).
  - At tick 28: purple pools erupt on 10-12 random floor tiles (`DAMAGE.POOL = 25`) (`Ocellus.FracturedArchive.js:671-678`).
  - At tick 31: all portals turn purple.
  - At tick 33: orange escape portal spawns on floor (`vfx_ocellus_p2_safe_portal_spawn`). Stepping on it teleports player to mirrored location in next quadrant (`Ocellus.FracturedArchive.js:680-713`).
  - At tick 40: entire quadrant is wiped with instant kill true damage (`player.getHitpoints()`) (`Ocellus.FracturedArchive.js:697`).
- **Transition:** At tick 123, shouts *"This... is enough..."*, collapses arms of cross into stepping stones, transforms into Phase 3 (`Ocellus.FracturedArchive.js:717-795`).

---

### 5.3 Phase 3: Stepping Stones & Quadrant Rotations
- **Stepping Stones:** 4 crossings connecting quadrants, each with 3 stones (`CROSSINGS`). Players interact with "Gap" -> "Jump" (30 cycles) (`Ocellus.FracturedArchive.js:192-208`, `1417-1448`).
- **Attack Rotation:** `[Melee, Melee, Slash, Melee, Melee, Slash]` at ticks `0, 3, 6, 10, 13, 16` (`TIME.ROTATION`), followed by special at tick 20 (`Ocellus.FracturedArchive.js:121`, `871-880`):
  - **Melee:** `40` base damage (`DAMAGE.MELEE`), 100% blocked by pray melee (`Ocellus.FracturedArchive.js:136`, `905`). If tank is out of reach, casts magic void shot at all players (`25` damage) (`964-970`).
  - **Slash:** 3-tile deep wave in front of boss (`DAMAGE.SLASH = 35`) (`Ocellus.FracturedArchive.js:909-930`).
  - **Superior Slash (Insolence):** 3-tile wide wave extending 8 steps outward (`DAMAGE.SLASH = 35`), seeding 15-tick void degen patches (`Ocellus.FracturedArchive.js:933-962`).
- **Specials:**
  1. **The Cog:** Boss channels circle. Players must turn **OFF** all overhead prayers while circle forms; then toggle **Protect from Melee ON** when cog strikes (`974-999`). Repeated `quadrantIndex + 1` times. Fails deal `20..40` damage and disable prayer: *"The cog cuts through your prayers."*
  2. **The Void:** Shouts *"Await... the void..."*. Roots player in Void Vine (`tfa_ocellus_p3_void_vine` (ID: `16681`), 45 HP). If not destroyed in 15 ticks, deals `50` damage (`DAMAGE.VINE = 50`) (`1015-1043`).
  3. **Untether:** Shouts *"Untether..."*. Floats to corner, arena erupts 4 times (`DAMAGE.ERUPT = 40`). Slams down at tick 29 (`DAMAGE.SLAM = 45`); **only tiles within 1 tile of Ocellus are safe** (`1057-1090`).
- **Void Flares:** Adds spawn with 28-tick charging headbar 75 (44 HP) (`Ocellus.FracturedArchive.js:1106-1140`):
  - Siphon: heals boss 1% pool every 4 ticks (`1123-1130`).
  - Augmenter: empowers boss attacks for 30 cycles upon detonation (`1136`).
  - Rift: deals `15..30` damage to all players upon detonation (`1135`).
- **Quadrant Collapses:** At `75%`, `50%`, and `25%` HP pool:
  - Shouts *"Obliteration..."* or *"Run... It matters not..."*. Barriers drop (`Ocellus.FracturedArchive.js:1145-1159`).
  - Players have 11 ticks to jump across stepping stones to next quadrant (`TIME.BARRIERS_DOWN_TO_END = 11`) (`1164`).
  - Quadrant crumbles into abyss (`1207-1224`); remaining players die instantly. Stepping stones crumble (`1184-1195`).

---

### 5.4 Final Stand: The 60-Tick Loop
Triggered in 4th quadrant (`quadrantIndex === 3`): *"End..."* (`Ocellus.FracturedArchive.js:842`, `1240-1247`).
- **Risen Half (Ticks 0..21):**
  - Prays **Deflect Melee** (head icon 15); reflects 100% melee damage back onto attacker (`1253`, `1556-1563`).
  - Tiles adjacent to boss are void degen (`DAMAGE.DEGEN = [6, 7]`).
  - At tick 3: steals 50% current HP from all players into soul fragments (`1316-1317`). Void bursts erupt under players 6 times every 2 ticks (`DAMAGE.BURST = [15, 16]`) (`1326-1335`). Boss takes **50% reduced damage** (`1325`, `1564-1567`).
  - Walking onto matured orb restores stolen HP (`1346-1355`).
- **Hybrid Strike (Tick 24 & Tick 52):**
  - Selects random combat style (Melee / Magic / Ranged). Casts blast: Protect from correct style reduces damage to `6..7`; wrong prayer takes `40..50` damage (`DAMAGE.HYBRID`).
  - Ocellus heals 20% of total damage dealt (Soul Split icon 11) (`1364-1385`).
- **Grounded Half (Ticks 31..50):**
  - Prays **Deflect Ranged** (head icon 16); reflects 100% ranged damage back onto attacker (`1268`, `1556-1563`).
  - Floor is void degen **except** tiles adjacent to boss (`1271`, `1360`).
  - Soul fragments and void bursts repeat (`1272`).
- **Tick 59:** Spawns 2..5 Rift flares (`1245`). Loop repeats at tick 60.

---

## 6. The Censers (One-Time Party Buffs)
Usable once during Phase 3 by interacting with alter (`Ocellus.FracturedArchive.js:74-77`, `1635-1664`):
1. **Saradomin Censer (SE):** Heals `50` HP and restores `50` Prayer to entire party.
2. **Zarosian Censer (NW):** Restores `50%` Special Attack energy to entire party.
3. **Armadylean Censer (SW):** Grants all players a guaranteed max hit on their next Ranged attack (`forceAccurate = true`, `forceMaxHit = true`) (`1813-1824`).
4. **Bandosian Censer (NE):** Grants all players a guaranteed max hit on their next Melee attack (`forceAccurate = true`, `forceMaxHit = true`) (`1813-1824`).

---

## 7. Victory & Exit
- At 0 HP: plays `npc_ocellus_phase3_death` (ID: `14872`), `vfx_ocellus_death` (ID: `4274`), and marks raid complete (`Ocellus.FracturedArchive.js:1604-1624`).
- Emits Combat Achievement monster kill event: `"Fractured Archive, The"` (`1626`).
- 14 ticks after death: spawns The Blade (`tfa_blade_npc_vault_entry` (ID: `16683`), 16683) at death tile (`1627-1630`).
- Interacting with The Blade ("Travel" or "Commune") moves player to `"VAULT"` (`1827-1832`).

---

## 8. Unfinished / Stubbed Code
None. All complex raycasting, mirror transformations, quadrant collapse sequences, stepping stone pathing, deflect prayer reflections, and multi-tier boss health pools are completely modeled.
