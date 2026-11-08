# Fractured Archive: Xarth Specification

**Source File:** `server/plugins/minigames/tfa/Xarth.FracturedArchive.js`  
**Status:** Complete

---

## 1. Overview & Purpose
`XarthRoom` implements the Section 3 East encounter of the Fractured Archive (`Xarth.FracturedArchive.js:3-38`). Xarth is a stationary 3x3 fire demon anchored at the center-west of the arena.
- **Phase 1:** Runs three 31-tick cycles consisting of 5 magic fireballs, a targeted AoE detonation, and an expanding fire wave across a 90-degree wedge towards one of 3 rubble heaps. Players must hide behind the targeted rubble heap before it collapses. On the third cycle, the fire wave expands 360-degrees across the entire room.
- **Phase 2:** The arena catches fire. Xarth attacks with rapid ranged volleys and casts magic bolts at room perimeter tiles, raising walking burning Corpses that march inward to heal Xarth for double their remaining HP if absorbed.

---

## 2. Geometry & Spawns

All entities operate on plane `z = 0` (`Xarth.FracturedArchive.js:45-51`):
- **Xarth Boss Spawn:** `x: 4190, y: 5534, z: 0`, size `3x3`, faces `WEST` (Direction ID 3) (`Xarth.FracturedArchive.js:8`, `46`, `84`)
- **Arena Boundaries:** `minX: 4183, maxX: 4199, minY: 5527, maxY: 5543` (`Xarth.FracturedArchive.js:47`)
- **Rubble Heaps (2x2):**
  - South Heap (Index 0): `x: 4193, y: 5530` (`Xarth.FracturedArchive.js:48`, `77`)
  - East Heap (Index 1): `x: 4196, y: 5536` (`Xarth.FracturedArchive.js:48`, `77`)
  - North Heap (Index 2): `x: 4193, y: 5540` (`Xarth.FracturedArchive.js:48`, `77`)
- **Edge Corpse Piles (8 locations):**
  - `[4191, 5545]`, `[4201, 5535]`, `[4191, 5524]`, `[4181, 5535]`, `[4180, 5544]`, `[4200, 5544]`, `[4200, 5524]`, `[4180, 5524]` (`Xarth.FracturedArchive.js:50`)

---

## 3. Identifiers

### 3.1 NPCs
| Identifier Symbol / Name | Cache ID / Key | Details / Citation |
|---|---|---|
| `Xarth` | `16684` (`"tfa_xarth" (ID: `16684`)`) | 3x3 stationary demon boss (`Xarth.FracturedArchive.js:8`, `84`) |
| `Rubble Heap` | `"tfa_xarth_rubble_npc" (ID: `16685`)` | 2x2 rubble shelter (`Xarth.FracturedArchive.js:88`) |
| `Destroyed Rubble` | `"tfa_xarth_rubble_npc_destroyed" (ID: `16686`)` | Transient collapse entity (`Xarth.FracturedArchive.js:191`) |
| `Walking Corpse` | `16687` (`"tfa_xarth_corpse" (ID: `16687`)`) | Phase 2 minion (62 HP) (`Xarth.FracturedArchive.js:30`, `80`, `244`) |

### 3.2 Game Objects
| Identifier Symbol / Name | Cache Key | Details / Citation |
|---|---|---|
| Boss Footprint Blocker | `invisible_type8_blocking` (ID: `26209`)| Blocks movement into boss tiles (`Xarth.FracturedArchive.js:85-87`) |
| Collapsed Rubble Floor | `invisible_type8_nonblocking` (ID: `29733`)| Restores walkability on collapsed heap (`Xarth.FracturedArchive.js:197`) |
| Rubble Range Blocker | `invisible_type8_blockrange_size2` (ID: `50705`)| Placed on collapsed rubble (`Xarth.FracturedArchive.js:198`) |
| Burning Corpse Piles | `tfa_xarth01_corpse_pile_fire01..08` | Perimeter fire hazards (`Xarth.FracturedArchive.js:209`) |
| Arena Fire Patch | `tfa_xarth_arenafire` (ID: `62713`)| Floor fire hazard patch (`Xarth.FracturedArchive.js:289`) |

### 3.3 Animations (Sequences)
| Identifier Symbol / Key | Description / Citation |
|---|---|
| `xarth_attack_magic_01` (ID: `14984`)| Magic fireball cast (`Xarth.FracturedArchive.js:126`, `240`) |
| `xarth_attack_aoe_01` (ID: `14992`)| Targeted AoE floor projectile launch (`Xarth.FracturedArchive.js:133`) |
| `xarth_attack_flame_blast_01` (ID: `14989`)| Flame blast telegraph before fire wave (`Xarth.FracturedArchive.js:151`) |
| `loc_xarth_rubble_collapse_01` (ID: `14997`)| Rubble collapse animation (`Xarth.FracturedArchive.js:193`) |
| `xarth_attack_ranged_01` (ID: `14985`)| Phase 2 ranged projectile attack (`Xarth.FracturedArchive.js:230`) |
| `xarth_corpse_absorbed_01` (ID: `15005`)| Corpse absorption animation upon reaching boss (`Xarth.FracturedArchive.js:267`) |
| `xarth_corpse_death_01` (ID: `15003`)| Corpse death animation when slain by players (`Xarth.FracturedArchive.js:318`) |
| `xarth_death_01` (ID: `14995`)| Xarth main death animation (`Xarth.FracturedArchive.js:335`) |

### 3.4 Spot Animations & Projectiles
| Key | Type | Description / Citation |
|---|---|---|
| `luc2_undead_demon_fireball_proj_big` (ID: `4034`)| Projectile (4034) | Magic fireball projectile (`Xarth.FracturedArchive.js:127`, `241`) |
| `vfx_xarth_aoe_projanim_01` (ID: `4378`)| Projectile (4378) | High-angle AoE mortar projectile (`Xarth.FracturedArchive.js:137`) |
| `gargboss_debris_shadow_90` (ID: `1446`)| Graphic | Shadow on floor under incoming AoE (`Xarth.FracturedArchive.js:138`) |
| `vfx_xarth_aoe_hitanim_01` (ID: `4379`)| Graphic | AoE blast impact on tile (`Xarth.FracturedArchive.js:139`) |
| `vfx_xarth_attack_flame_blast_01` (ID: `4380`)| Graphic (Slot 5) | Flame blast cast aura on boss (`Xarth.FracturedArchive.js:152`) |
| `vfx_vmq4_ennius_fire_explosion` (ID: `3310`)| Graphic | Full fire wave explosion tile graphic (`Xarth.FracturedArchive.js:171`) |
| `vfx_vmq4_ennius_fire_explosion_smaller` (ID: `4030`)| Graphic | Partial cover small explosion graphic (`Xarth.FracturedArchive.js:171`) |
| `vfx_xarth_rubble_collapse_01` (ID: `4382`)| Graphic | Dust and rubble collapse burst (`Xarth.FracturedArchive.js:194`) |
| `vfx_xarth_attack_ranged_spotanim_01` (ID: `4373`)| Graphic | Ranged attack muzzle flash (`Xarth.FracturedArchive.js:231`) |
| `vfx_xarth_attack_ranged_projectile_01` (ID: `4374`)| Projectile (4374) | Phase 2 ranged spike projectile (`Xarth.FracturedArchive.js:232`) |
| `vfx_xarth_corpse_walk_fire_01` (ID: `4383`)| Graphic | Fire trail graphic on living corpse (`Xarth.FracturedArchive.js:247`) |
| `vfx_xarth_corpse_absorbed_01` (ID: `4386`)| Graphic (Slot 2) | Energy burst when corpse is absorbed (`Xarth.FracturedArchive.js:268`) |
| `vfx_xarth_absorb_corpse_fire_01` (ID: `4387`)| Graphic | Boss heal aura graphic on absorb (`Xarth.FracturedArchive.js:269`) |
| `vfx_xarth_corpse_death_01` (ID: `4385`)| Graphic | Corpse death burst (`Xarth.FracturedArchive.js:319`) |
| `vfx_xarth_corpse_walk_doused_01` (ID: `4384`)| Graphic (Slot 2) | Doused smoke on defeated corpse (`Xarth.FracturedArchive.js:320`) |
| `vfx_xarth_death_01` (ID: `4381`)| Graphic | Main boss death fire explosion (`Xarth.FracturedArchive.js:336`) |

### 3.5 Sound Effects
| ID | Description / Citation |
|---|---|
| `896` | Encounter music (`Xarth.FracturedArchive.js:9`) |
| `9221`, `9335`, `9215` | AoE launch sounds (`Xarth.FracturedArchive.js:134`) |
| `9224`, `9210`, `9215`, `9259` | Flame blast charge sounds (`Xarth.FracturedArchive.js:153`) |
| `9240` | Individual player incoming fire warning sound (`Xarth.FracturedArchive.js:155`) |
| `10579` | Fire wave explosion roll sound (`Xarth.FracturedArchive.js:175`) |

---

## 4. Boss Stats & Health Scaling

### 4.1 Hitpoints Scaling (`HITPOINTS`)
Scaled by team size clamped to 2..5 (`Xarth.FracturedArchive.js:8`, `52`, `98`):
| Party Size | Boss Hitpoints | Citation |
|---|---|---|
| 2 Players | 2,600 | `Xarth.FracturedArchive.js:52` |
| 3 Players | 3,770 | `Xarth.FracturedArchive.js:52` |
| 4 Players | 4,860 | `Xarth.FracturedArchive.js:52` |
| 5 Players | 5,950 | `Xarth.FracturedArchive.js:52` |

- **Corpse Hitpoints:** `62` HP (`Xarth.FracturedArchive.js:80`, `246`).

---

## 5. Timings, Mechanics & Damage Formulas

### 5.1 Timings (`TIME`)
| Parameter | Value | Details / Citation |
|---|---|---|
| `CYCLE_ONE` | 31 ticks | Duration of Phase 1 cycle (`Xarth.FracturedArchive.js:55`, `119`) |
| `MAGIC_GAP` | 4 ticks | Interval between Phase 1 magic attacks (`Xarth.FracturedArchive.js:56`, `115`) |
| `MAGICS` | 5 attacks | Number of magic attacks per cycle (`Xarth.FracturedArchive.js:57`, `115`) |
| `AOE_TO_BLAST` | 3 ticks | Delay from AoE cast to flame blast cast (`Xarth.FracturedArchive.js:58`, `118`) |
| `BLAST_WAVE` | 3 ticks | Delay from flame blast to rolling fire wave (`Xarth.FracturedArchive.js:59`, `158`) |
| `CYCLE_TWO` | 21 ticks | Duration of Phase 2 repeating cycle (`Xarth.FracturedArchive.js:60`, `223`) |
| `FIRST_RANGED` | `[7, 11]` ticks | Ticks after Phase 2 begins when initial ranged attacks fire (`Xarth.FracturedArchive.js:62`, `210`) |
| `FIRST_CYCLE` | 15 ticks | Delay after Phase 2 begins before first Phase 2 cycle runs (`Xarth.FracturedArchive.js:63`, `211`) |
| `MAGIC_PAIR` | 2 ticks | Interval between corpse summoning magic casts (`Xarth.FracturedArchive.js:64`, `218`) |
| `RANGED_FROM` | 5 ticks | Starting tick of ranged attack barrage in Phase 2 cycle (`Xarth.FracturedArchive.js:65`, `219`) |
| `RANGED_GAP` | 4 ticks | Interval between 4 ranged attacks in Phase 2 cycle (`Xarth.FracturedArchive.js:66`, `219`) |
| `FIRES_AT` | 12 ticks | Tick within Phase 2 cycle when 3 new arena fires spawn (`Xarth.FracturedArchive.js:67`, `220`) |
| `CORPSE_RISES` | 3 ticks | Delay after summoning fireball before corpse spawns (`Xarth.FracturedArchive.js:68`, `242`) |
| `CORPSE_GONE` | 4 ticks | Despawn delay after corpse is killed (`Xarth.FracturedArchive.js:69`, `322`) |
| `HEAP_GONE` | 3 ticks | Despawn delay after rubble collapse animation (`Xarth.FracturedArchive.js:70`, `195`) |
| `DEATH` | 6 ticks | Delay from 0 HP to entity despawn and room completion (`Xarth.FracturedArchive.js:71`, `342`) |

### 5.2 Damages & Combat Calculations (`DAMAGE`)
| Source | Damage Amount | Mechanics / Citation |
|---|---|---|
| **Magic Fireball** | `30` base | **100% blocked** by Protect from Magic (`prayerMultiplier: 0`) (`Xarth.FracturedArchive.js:73`, `128`). |
| **AoE Mortar** | `17..35` (`DAMAGE.AOE`) | Hits player tile 4 ticks after launch (`Xarth.FracturedArchive.js:73`, `140`, `305`). |
| **Fire Wave** | `22..45` (`DAMAGE.WAVE`) | Hits all tiles in wave unless sheltered behind rubble (`Xarth.FracturedArchive.js:73`, `176`, `305`). |
| **Ranged Attack** | `25` base | **100% blocked** by Protect from Ranged (`prayerMultiplier: 0`) (`Xarth.FracturedArchive.js:73`, `233`). |
| **Arena Fire Burn** | `6` per tick | Dealt every single tick standing on an arena fire patch (`Xarth.FracturedArchive.js:73`, `298`). |
| **Corpse Lifesteal**| **2x Remaining HP** | When corpse reaches within 1 tile of Xarth, absorbed and heals Xarth for double its current HP (`Xarth.FracturedArchive.js:270`). |

---

## 6. Shelter & Fire Wave Mechanics

### 6.1 Collapse Sequence & Line-of-Sight Shelter (`shelter`)
- Rubble collapse order: South or North (50% random) -> East -> Remaining South/North (`Xarth.FracturedArchive.js:89-90`).
- During each wave, tiles are tested for line-of-sight obstruction from Xarth's center `[bx + 1, by + 1]` through the 2x2 heap (`387-400`):
  - **Full Cover:** Tile is directly on the heap OR the heap completely blocks projectile line-of-sight from Xarth's center tile. **Zero damage.**
  - **Partial Cover:** Line-of-sight from center is clear, but line-of-sight from Xarth's nearest footprint tile is blocked. Plays smaller graphic `vfx_vmq4_ennius_fire_explosion_smaller` (ID: `4030`), **zero damage.**
  - **Unsheltered:** Full line-of-sight from Xarth. Full explosion graphic and deals `22..45` damage (`171-176`).

### 6.2 Phase 2 Ground Fires
- Ground fires spawn at distances `1..7` tiles away based on weighted frequency distribution (`Xarth.FracturedArchive.js:75`, `282-292`):
  - Distance 1: 4% weight; Distance 2: 15% weight; Distance 3: 31% weight; Distance 4: 28% weight; Distance 5: 21% weight; Distance 6: 6% weight; Distance 7: 2% weight.
- Fires deal 6 damage per tick on contact and persist until room completion (`294-300`).

---

## 7. Unfinished / Stubbed Code
None. All projectile line-of-sight Bresenham rays, 90-degree wedge calculations, corpse pathing/healing algorithms, and fire distribution tables are fully coded.
