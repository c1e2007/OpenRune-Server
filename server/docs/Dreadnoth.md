# Fractured Archive: Dreadnoth the Jellied Specification

**Source File:** `server/plugins/minigames/tfa/Dreadnoth.FracturedArchive.js`  
**Status:** Complete

---

## 1. Overview & Purpose
`DreadnothRoom` implements the Section 2 East encounter of the Fractured Archive (`Dreadnoth.FracturedArchive.js:3-31`). Dreadnoth is a massive 5x5 jelly boss that crawls slowly across the arena pursuit of a player target. Throughout the fight:
- It launches volleys of acidic projectiles at health thresholds (85%, 65%, 45%), spawning minion jellies and leaving permanent hazardous damage tiles.
- Below 25% health, it transitions into Phase 2, leaping every 8 ticks onto players, crushing targets caught beneath its 5x5 footprint to heal itself, and spraying the room with projectiles.
- Upon reaching 0 HP, it ruptures into 7 small jellies; the room is won once all split jellies are eliminated.

---

## 2. Geometry & Spawns

All entities operate on plane `z = 0` (`Dreadnoth.FracturedArchive.js:38-43`):
- **Boss Spawn:** `x: 4189, y: 5661, z: 0`, size `5x5`, faces `WEST` (Direction ID 3) (`Dreadnoth.FracturedArchive.js:8`, `39`, `77`)
- **Arena Boundaries:** `minX: 4181, maxX: 4198, minY: 5656, maxY: 5670` (`Dreadnoth.FracturedArchive.js:40`, `397-402`)
- **Jump Western Clamp (`jumpMinX`):** `4184` (Boss jumps will not land west of this line) (`Dreadnoth.FracturedArchive.js:42`, `283`)
- **Movement Flag:** Both Dreadnoth and minion jellies have flag `movement:walk-through-entities` enabled, allowing them to stack and pass through other NPCs without collision blocks (`Dreadnoth.FracturedArchive.js:66`, `78`, `191`).

---

## 3. Identifiers

### 3.1 NPCs
| Identifier Symbol / Name | Cache ID / Key | Details / Citation |
|---|---|---|
| `Dreadnoth the Jellied` | `16665` (`"tfa_jelly_boss" (ID: `16665`)`) | 5x5 main boss entity (`Dreadnoth.FracturedArchive.js:8`, `77`) |
| `Jelly Minion` | `16666` (`"tfa_jelly_minion" (ID: `16666`)`) | Minion jelly (75 HP) and small split jelly (37 HP) (`Dreadnoth.FracturedArchive.js:15`, `69-70`, `188`) |

### 3.2 Game Objects
| Identifier Symbol / Name | Cache Key | Details / Citation |
|---|---|---|
| Acid Damage Tile | `tfa_jelly_boss_damage_tile` (ID: `62609`)| Persistent acid hazard on ground (`Dreadnoth.FracturedArchive.js:13`, `215`) |
| Inactive Floor Tile | `invisible_type8_nonblocking` (ID: `29733`)| Replaces damage tiles upon room completion (`Dreadnoth.FracturedArchive.js:379-380`) |

### 3.3 Animations (Sequences)
| Identifier Symbol / Key | Description / Citation |
|---|---|
| `dreadnoth_melee01` (ID: `14779`)| Melee strike on adjacent players (`Dreadnoth.FracturedArchive.js:147`) |
| `dreadnoth_jump01` (ID: `14777`)| Boss hop/windup telegraphing volley attack (`Dreadnoth.FracturedArchive.js:164`) |
| `jelly_spawn` (ID: `15162`)| Minion rising from acid pool (`Dreadnoth.FracturedArchive.js:193`) |
| `dreadnoth_jump02` (ID: `14780`)| Phase 2 body slam jump (`Dreadnoth.FracturedArchive.js:284`) |
| `jelly_death` (ID: `1587`)| Minion death animation (`Dreadnoth.FracturedArchive.js:345`) |
| `dreadnoth_death01` (ID: `14782`)| Main boss death/deflation animation (`Dreadnoth.FracturedArchive.js:358`) |
| `npc_jelly_jump_1` (ID: `14774`)| Small split jelly hop animation on rupture (`Dreadnoth.FracturedArchive.js:366`) |

### 3.4 Spot Animations & Projectiles
| Key | Type | Description / Citation |
|---|---|---|
| `jelly_spawning_idle` (ID: `4210`)| Graphic | Floor marker played every tick before minion spawns (`Dreadnoth.FracturedArchive.js:101`) |
| `vfx_dreadnoth_ranged_proj01` (ID: `4211`)| Projectile | Volley projectile targeted at players (`Dreadnoth.FracturedArchive.js:173`, `298`) |
| `tob_bloat_blood_splat` (ID: `1576`)| Graphic | Acid/blood splatter when projectile impacts (`Dreadnoth.FracturedArchive.js:176`, `216`) |
| `tfa_boss_jelly_5x5_jump` (ID: `4209`)| Graphic | 5x5 shadow indicating jump landing zone (`Dreadnoth.FracturedArchive.js:285`) |
| `vfx_dreadnoth_ranged_proj02` (ID: `4212`)| Projectile | High-arc projectile creating new damage tile (`Dreadnoth.FracturedArchive.js:300`) |

### 3.5 Sound Effects
| ID | Description / Citation |
|---|---|
| `895` | Boss combat music (`Dreadnoth.FracturedArchive.js:9`) |
| `12361` | Volley spit launch sound (`Dreadnoth.FracturedArchive.js:167`) |
| `12387` | Acid damage tile placement sound (`Dreadnoth.FracturedArchive.js:217`) |
| `12362` | Phase 2 spit attack sound (`Dreadnoth.FracturedArchive.js:301`) |

---

## 4. Boss Stats & Health Scaling

### 4.1 Hitpoints Scaling (`HITPOINTS`)
Scaled by team size clamped to 2..5 (`Dreadnoth.FracturedArchive.js:8`, `44`, `91`):
| Party Size | Boss Hitpoints | Citation |
|---|---|---|
| 2 Players | 2,100 | `Dreadnoth.FracturedArchive.js:44` |
| 3 Players | 3,050 | `Dreadnoth.FracturedArchive.js:44` |
| 4 Players | 3,930 | `Dreadnoth.FracturedArchive.js:44` |
| 5 Players | 4,810 | `Dreadnoth.FracturedArchive.js:44` |

- **Health Bar:** ID `66`, width `90` (`Dreadnoth.FracturedArchive.js:72`, `80`).
- **Minion Hitpoints:** Standard minion `75` HP; death split minion `37` HP (`Dreadnoth.FracturedArchive.js:69-70`).

---

## 5. Timings, Waves & Damage Formulas

### 5.1 Timings (`TIME`)
| Parameter | Value | Details / Citation |
|---|---|---|
| `CRAWL` | 2 ticks | Movement interval: crawls 1 tile every 2 ticks toward target (`Dreadnoth.FracturedArchive.js:50`, `117`, `137`) |
| `MELEE` | 5 ticks | Attack interval for adjacent melee strikes (`Dreadnoth.FracturedArchive.js:51`, `146`) |
| `VOLLEY_GAP` | 6 ticks | Interval between successive volleys in a wave (`Dreadnoth.FracturedArchive.js:52`, `155`) |
| `JELLIES_AFTER` | 8 ticks | Delay after final volley of wave before minions rise (`Dreadnoth.FracturedArchive.js:53`, `156`) |
| `JELLY_GONE` | 3 ticks | Despawn delay after a minion dies (`Dreadnoth.FracturedArchive.js:54`, `347`) |
| `FIRST_JUMP` | 5 ticks | Delay after 25% phase transition before first jump (`Dreadnoth.FracturedArchive.js:55`, `262`) |
| `JUMP` | 8 ticks | Interval between Phase 2 jumps (`Dreadnoth.FracturedArchive.js:56`, `272`) |
| `JUMP_CYCLES` | 90 cycles (3 ticks) | Client duration of exactMove jump animation (`Dreadnoth.FracturedArchive.js:57`, `286`) |
| `JUMP_REACH` | 5 tiles | Maximum distance jumped per leap (`Dreadnoth.FracturedArchive.js:58`, `278-281`) |
| `PROJ02_TILE` | 6 ticks | Delay after Phase 2 secondary projectile before damage tile spawns (`Dreadnoth.FracturedArchive.js:59`, `302`) |
| `DEATH_SPLIT` | 3 ticks | Delay after 0 HP before 7 small jellies burst out (`Dreadnoth.FracturedArchive.js:60`, `362`) |
| `DEATH_GONE` | 4 ticks | Delay after 0 HP before boss corpse despawns (`Dreadnoth.FracturedArchive.js:61`, `370`) |
| `JELLY_ATTACK` | 4 ticks | Minion combat delay after spawning (`Dreadnoth.FracturedArchive.js:62`, `194`) |

### 5.2 Waves (`WAVES`)
Triggered when Dreadnoth HP crosses percentage thresholds (`Dreadnoth.FracturedArchive.js:46`, `114`):
- **Wave 1 at 85% HP:** 1 Volley.
- **Wave 2 at 65% HP:** 2 Volleys (spaced 6 ticks apart).
- **Wave 3 at 45% HP:** 3 Volleys (spaced 6 ticks apart).
- Each volley spawns 3 projectiles per player (delays: 10, 12, 14; client durations: 90, 120, 150 cycles) (`67`, `169-173`). Maximum concurrent alive minions capped at 12 (`68`, `158`).

### 5.3 Damages & Combat Calculations (`DAMAGE`)
| Source | Damage Amount | Mechanics / Citation |
|---|---|---|
| **Melee Swipe** | `35` base | **100% blocked** by Protect from Melee (`prayerMultiplier: 0`) (`Dreadnoth.FracturedArchive.js:64`, `148`). |
| **Spit Splash** | `10..20` (`DAMAGE.SPIT`) | Dealt to players standing on landing tile when projectile hits (`Dreadnoth.FracturedArchive.js:64`, `178`, `231`). |
| **Damage Tile Burn** | `8` flat | Dealt every single tick standing on an acid damage tile (`Dreadnoth.FracturedArchive.js:64`, `224`). |
| **Jump Slam** | `20..40` (`DAMAGE.SLAM`) | Dealt to all players within the 5x5 landing footprint (`Dreadnoth.FracturedArchive.js:64`, `319`). |
| **Slam Lifesteal** | **100% of damage dealt** | Dreadnoth heals for the exact amount of damage inflicted by the slam (`Dreadnoth.FracturedArchive.js:321-323`), displaying green heal hitsplat (type 6) (`73`, `310`). |
| **Minion Damage** | Cache standard | Minions use engine combat, pathing directly to nearest player (`Dreadnoth.FracturedArchive.js:200-207`). Upon minion death, leaves an acid damage tile (`346`). |

---

## 6. Phasing, Leaping & Victory

### 6.1 Phase 2: Leaping Enrage (HP <= 25%)
1. Boss overhead chat: `*glub glub*` (`Dreadnoth.FracturedArchive.js:261`).
2. Stops crawling; initiates jump loop every 8 ticks (`271-290`):
   - Computes target vector. If distance > 5 tiles, snaps to nearest 8-direction octant at distance 5 (`278-282`).
   - Places 5x5 shadow graphic `tfa_boss_jelly_5x5_jump` (ID: `4209`)on landing center (`285`).
   - Executes 90-cycle leap (`286`).
   - On landing: deals Slam damage (`20..40`), heals Dreadnoth, adds 1-3 damage tiles under footprint, fires ranged attack at all players, and launches secondary projectile that seeds a new damage tile 6 ticks later (`288-304`).

### 6.2 Defeat & Split
1. At 0 HP: plays `dreadnoth_death01` (ID: `14782`), removes boss bar (`Dreadnoth.FracturedArchive.js:357-360`).
2. 3 ticks later: ruptures into 7 small jellies (37 HP each) scattered within 5x5 area (`362-368`).
3. 4 ticks later: boss corpse despawns (`370`).
4. Room completes once all 7 split jellies are killed (`104`, `368`).
5. On room completion: all persistent acid damage tiles are replaced with nonblocking tiles (`379-382`).

---

## 7. Unfinished / Stubbed Code
None. All movement vectors, lifesteal mechanics, wave triggers, and split minion spawning are fully implemented.
