# Fractured Archive: Ezekiel Specification

**Source File:** `server/plugins/minigames/tfa/Ezekiel.FracturedArchive.js`  
**Status:** Complete

---

## 1. Overview & Purpose
`EzekielRoom` implements the Section 1 West encounter of the Fractured Archive (`Ezekiel.FracturedArchive.js:3-42`). Ezekiel is a 3x3 knight of judgement. Key encounter dynamics:
- Operates on a 36-tick attack cycle alternating cleaves, long-distance magic attacks, star-pattern floor detonations, and flying animated broadswords.
- Players attack swords to charge their damage, steering/luring Ezekiel into their flight paths to deal heavy damage and stun/weaken him for 8 ticks.
- Below 33% health, Ezekiel retreats to the western wall, drops a sword barricade confining players to a 3x3 pen, and channels periodic 3-step lightning barrages where players must dodge between safe tiles using combat rolls.

---

## 2. Geometry & Spawns

All entities operate on plane `z = 0` (`Ezekiel.FracturedArchive.js:49-56`):
- **Ezekiel Spawn:** `x: 4062, y: 5537, z: 0`, size `3x3` (`Ezekiel.FracturedArchive.js:50`, `109`)
- **Arena Boundaries:** `minX: 4056, maxX: 4068, minY: 5528, maxY: 5540` (`Ezekiel.FracturedArchive.js:51`)
- **Finale Stage Coordinates:**
  - Boss Staging: `x: 4059, y: 5534, z: 0` (`Ezekiel.FracturedArchive.js:52`, `409`)
  - Barricade Outer Perimeter (`wall`): `minX: 4059, maxX: 4067, minY: 5531, maxY: 5539` (`Ezekiel.FracturedArchive.js:53`)
  - Player Enclosure Pen (`pen`): `minX: 4062, maxX: 4064, minY: 5534, maxY: 5536` (`3x3` open area) (`Ezekiel.FracturedArchive.js:55`)
  - Barricade Object: `loc.invisible_type8_blocking` placed on all non-pen tiles within the wall bounds (`Ezekiel.FracturedArchive.js:420-426`)

---

## 3. Identifiers

### 3.1 NPCs
| Identifier Symbol / Name | Cache ID / Key | Details / Citation |
|---|---|---|
| `Ezekiel` | `16652` (`"tfa_ezekiel" (ID: `16652`)`) | 3x3 main knight boss (`Ezekiel.FracturedArchive.js:8`, `109`) |
| `Animated Sword` | `16653` (`"tfa_ezekiel_sword" (ID: `16653`)`) | 3x3 flying broadsword (`Ezekiel.FracturedArchive.js:17`, `253`) |
| `Fence Sword` | `"tfa_ezekiel_sword_noop" (ID: `16654`)` | Barricade perimeter swords (7 spawns) (`Ezekiel.FracturedArchive.js:98`, `430`) |
| `Finale Sword` | `"tfa_ezekiel_finale_vfx" (ID: `16655`)` | 3 channel swords on boss footprint (`Ezekiel.FracturedArchive.js:100-104`, `439`) |
| `Death Sword` | `16656` (`"tfa_ezekiel_death_sword" (ID: `16656`)`) | Static sword relic placed upon death (`Ezekiel.FracturedArchive.js:34-35`, `546`) |

### 3.2 Game Objects
| Identifier Symbol / Name | Cache Key | Details / Citation |
|---|---|---|
| Finale Barrier | `invisible_type8_blocking` (ID: `26209`)| Prevents movement outside the 3x3 pen during finale (`Ezekiel.FracturedArchive.js:420-426`) |

### 3.3 Animations (Sequences)
| Identifier Symbol / Key | Description / Citation |
|---|---|
| `npc_ezekiel_melee01` (ID: `14685`)| Cleave swing around Ezekiel (`Ezekiel.FracturedArchive.js:175`) |
| `npc_ezekiel_magic01` (ID: `14686`)| Magic cast when tank is out of range (`Ezekiel.FracturedArchive.js:167`) |
| `npc_ezekiel_special01` (ID: `14687`)| Boss roar/strike initiating special phase (`Ezekiel.FracturedArchive.js:213`) |
| `npc_ezekiel_idle_to_weaken01` (ID: `14691`)| Transition to stunned/weakened pose (`Ezekiel.FracturedArchive.js:383`) |
| `npc_ezekiel_weaken01` (ID: `14692`)| Weakened stance base animation loop (`Ezekiel.FracturedArchive.js:384-385`) |
| `npc_ezekiel_weaken_to_idle01` (ID: `14693`)| Recovery animation from weakened state (`Ezekiel.FracturedArchive.js:390`) |
| `npc_ezekiel_walk01` (ID: `14684`)| Walk animation towards finale staging point (`Ezekiel.FracturedArchive.js:410`) |
| `npc_ezekiel_finale01` (ID: `14694`)| Finale setup cast animation (`Ezekiel.FracturedArchive.js:414`) |
| `npc_ezekiel_finale_loop01` (ID: `14696`)| Finale channeling idle animation (`Ezekiel.FracturedArchive.js:416`) |
| `vfx_ezekiel_sword_fence_drop0{1..7}` | Drops fence swords around perimeter (`Ezekiel.FracturedArchive.js:432`) |
| `vfx_ezekiel_finale_sword_drop0{1,3,4}` | Drops 3 finale swords on footprint (`Ezekiel.FracturedArchive.js:441`) |
| `npc_ezekiel_finale_death01` (ID: `14697`)| Boss death animation in finale (`Ezekiel.FracturedArchive.js:541`) |
| `tfa_ezekiel_roll` (ID: `14705`)| Player combat roll dodging swords or barrage (`Ezekiel.FracturedArchive.js:365`) |
| `tfa_ezekiel_strafe` (ID: `14706`)| Player backwards strafe dodge (`Ezekiel.FracturedArchive.js:362`) |

### 3.4 Spot Animations & Graphics
| Key | Type | Description / Citation |
|---|---|---|
| `tfa_wave_dust` (ID: `4394`)| Graphic | Cleave attack dust ring on floor (`Ezekiel.FracturedArchive.js:177`) |
| `ezekiel_magic_attack_vfx01` (ID: `4167`)| Graphic | Magic burst on players (`Ezekiel.FracturedArchive.js:169`) |
| `ezekiel_special_crack_vfx01` (ID: `4169`)| Graphic (Slot 2) | Special activation ground crack (`Ezekiel.FracturedArchive.js:214`) |
| `vfx_ezekiel_star_explosion_spawn01` (ID: `4170`)| Graphic | Star explosion floor spawn marker (`Ezekiel.FracturedArchive.js:234-235`) |
| `vfx_ezekiel_star_explosion_marker01` (ID: `4171`)| Graphic | Star explosion charging marker (`Ezekiel.FracturedArchive.js:234-235`) |
| `vfx_ezekiel_star_explosion01` (ID: `4172`)| Graphic | Detonation burst on star tiles (`Ezekiel.FracturedArchive.js:234-235`) |
| `vfx_ezekiel_finale_cast_glow01` (ID: `4177`)| Graphic (Slot 1) | Finale aura glow (`Ezekiel.FracturedArchive.js:415`) |
| `vfx_ezekiel_finale_cast_glow_loop01` (ID: `4178`)| Graphic (Slot 5) | Persistent finale aura loop (`Ezekiel.FracturedArchive.js:417`) |
| `vfx_ezekiel_sword_telegraph0{1,3,4}` | Graphic | Lightning strike telegraph on finale swords (`Ezekiel.FracturedArchive.js:487`) |
| `vfx_ezekiel_finale_cast01` (ID: `4175`)| Graphic | Barrage initiation glow (`Ezekiel.FracturedArchive.js:480`) |
| `vfx_ezekiel_finale_impact_small01` (ID: `4198`)| Graphic | Lightning strike impact in 3x3 pen (`Ezekiel.FracturedArchive.js:497`) |
| `vfx_ezekiel_finale_impact_medium01` (ID: `4197`)| Graphic | Alternate lightning impact in pen (`Ezekiel.FracturedArchive.js:497`) |

### 3.5 Sound Effects
| ID | Description / Citation |
|---|---|
| `12454` | Special attack crack sound (`Ezekiel.FracturedArchive.js:215`) |
| `12441` | Star explosion detonation sound (`Ezekiel.FracturedArchive.js:236`) |
| `12407` | Finale barricade drop / lightning blast impact sound (`Ezekiel.FracturedArchive.js:428`, `501`) |
| `12400` | Finale sword descent sound (`Ezekiel.FracturedArchive.js:446`) |
| `12416` | Finale barrage cast sound (`Ezekiel.FracturedArchive.js:481`) |
| `12413`, `12417`, `12423` | Telegraph lightning audio for finale swords 3, 1, 4 (`Ezekiel.FracturedArchive.js:101-103`, `488`) |

---

## 4. Stats & Scaling

### 4.1 Hitpoints Scaling (`HITPOINTS`)
Scaled by party size clamped to 2..5 (`Ezekiel.FracturedArchive.js:58`, `118`):
| Party Size | Boss Hitpoints | Citation |
|---|---|---|
| 2 Players | 3,000 | `Ezekiel.FracturedArchive.js:58` |
| 3 Players | 4,360 | `Ezekiel.FracturedArchive.js:58` |
| 4 Players | 5,610 | `Ezekiel.FracturedArchive.js:58` |
| 5 Players | 6,870 | `Ezekiel.FracturedArchive.js:58` |

### 4.2 Headbars & Charging
- **Sword Flight Timer Headbar:** ID `87`, fills from `60` down to `0` over `390` client cycles (13 ticks) (`Ezekiel.FracturedArchive.js:76`, `255`).
- **Sword Charge Headbar:** ID `42`, width `30`, cap `32` damage points (`Ezekiel.FracturedArchive.js:77`, `521`).
  - Player attacks on animated swords deal no damage; instead, hits increment `state.charge` and display hitsplat type `23` (`516-522`).

---

## 5. Timings, Mechanics & Damage Formulas

### 5.1 Timings (`TIME`)
| Parameter | Value | Details / Citation |
|---|---|---|
| `FIRST_SPECIAL` | 6 ticks | Delay before first cycle special initiates (`Ezekiel.FracturedArchive.js:61`, `123`) |
| `CYCLE` | 36 ticks | Total duration of main combat cycle (`Ezekiel.FracturedArchive.js:62`, `159`) |
| `MELEES` | `[7, 12, 26, 31]` ticks | Ticks within cycle when cleave/magic attacks occur (`Ezekiel.FracturedArchive.js:63`, `158`) |
| `FLY` | 14 ticks | Delay after swords spawn before they launch across arena (`Ezekiel.FracturedArchive.js:64`, `263`) |
| `STAGGER` | 1 tick | Delay between staggered sword launches (`Ezekiel.FracturedArchive.js:65`, `263`) |
| `SWORDS_GONE` | 2 ticks | Despawn delay after sword completes flight (`Ezekiel.FracturedArchive.js:66`, `290`) |
| `WEAKEN` | 8 ticks | Duration Ezekiel remains weakened if struck by sword (`Ezekiel.FracturedArchive.js:67`, `386`) |
| `FINALE_SETUP` | 3 ticks | Delay after moving to stage before fence and finale start (`Ezekiel.FracturedArchive.js:68`, `411`) |
| `FINALE_SWORDS` | 5 ticks | Delay before 3 finale swords drop on footprint (`Ezekiel.FracturedArchive.js:69`, `437`) |
| `FIRST_BARRAGE` | 9 ticks | Delay after finale setup before first barrage (`Ezekiel.FracturedArchive.js:70`, `450`) |
| `BARRAGE` | 11 ticks | Interval between successive finale barrages (`Ezekiel.FracturedArchive.js:71`, `453`) |
| `WON_AFTER_DEATH`| 10 ticks | Delay after 0 HP in finale before room completion (`Ezekiel.FracturedArchive.js:72`, `551`) |

### 5.2 Damages & Combat Formulas (`DAMAGE`)
| Attack Type | Base Damage | Mechanics / Citation |
|---|---|---|
| **Cleave Attack** | `35` base | Melee. Strikes all tiles in ring around 3x3 footprint except the 3 tiles directly behind him (`188-206`). **70% damage reduction** if Protect from Melee is active (`prayerMultiplier: 0.3`) (`Ezekiel.FracturedArchive.js:74`, `182`). |
| **Magic Blast** | `25` base | Magic. Fired at all players if primary tank is out of melee range. **100% blocked** by Protect from Magic (`prayerMultiplier: 0`) (`Ezekiel.FracturedArchive.js:74`, `170`). |
| **Star Explosion** | `12..25` (`DAMAGE.STAR`) | Dealt to players standing on star detonation tiles at tick 3 (`Ezekiel.FracturedArchive.js:74`, `241`). |
| **Flying Sword** | `22..45` base | Hits players standing in 3-tile wide flight lane (`Ezekiel.FracturedArchive.js:74`, `285-288`). Damage scales upward based on charge: `damage * (1 + charge / 32)`. |
| **Sword Through Ezekiel**| `30` flat true | If a sword's flight lane passes through Ezekiel's 3x3 footprint, deals 30 damage to him and triggers `weaken()` for 8 ticks (`Ezekiel.FracturedArchive.js:74`, `299`, `379-391`). |
| **Sword Miss Heal** | `5%` max HP | If no swords hit Ezekiel during the wave, he heals 5% of maximum HP (`Ezekiel.FracturedArchive.js:74`, `396`). |
| **Finale Barrage** | `20..40` (`DAMAGE.BARRAGE`) | Unavoidable true damage dealt to any player standing on a struck tile in the 3x3 pen (`Ezekiel.FracturedArchive.js:74`, `507`). |

---

## 6. Sword Patterns & Dodge Mechanics

### 6.1 Sword Spawn Patterns (`PATTERNS`)
1. **"Divine consequence!":** Cross configuration: 1 vertical lane (North & South) and 1 horizontal lane (West & East) (`Ezekiel.FracturedArchive.js:88-92`).
2. **"Divine judgement!" (Staggered North):** 3 swords from the north wall at `x: 4059, 4062, 4065` launching staggered 1 tick apart from west to east (`Ezekiel.FracturedArchive.js:93`).
3. **"Divine judgement!" (Dual Lanes):** 2 vertical lanes at `x: 4060` and `x: 4064` firing from both North and South (`Ezekiel.FracturedArchive.js:94`).

### 6.2 Player Combat Roll / Strafe
- If a player clicks to move out of an incoming sword's lane within 2 ticks of launch, or moves between rows during a finale barrage, the engine executes a forced roll (`tfa_ezekiel_roll` (ID: `14705`), 30 cycles) or strafe (`tfa_ezekiel_strafe` (ID: `14706`), 30 cycles) (`Ezekiel.FracturedArchive.js:78-85`, `304-367`, `577-582`).
- Clicking mid-roll chains instantly into the next roll with zero tick delay (`320-330`).

---

## 7. Finale Phase (HP < 33%)
1. Initiated when Ezekiel drops below 1/3 max HP (`Ezekiel.FracturedArchive.js:133`, `401-411`).
2. Despawns all active animated swords and moves Ezekiel to staging coordinate `[4059, 5534, 0]`.
3. Pushes all players into the 3x3 pen (`4062..4064, 5534..5536`) and seals the perimeter with 7 fence swords and invisible blocker locs (`418-436`).
4. Spawns 3 finale swords on Ezekiel's footprint:
   - Sword 3 (`y: 5536`): telegraphs sound `12413`, protects North row (`5536`).
   - Sword 1 (`y: 5535`): telegraphs sound `12417`, protects Middle row (`5535`).
   - Sword 4 (`y: 5534`): telegraphs sound `12423`, protects South row (`5534`).
5. Executes 3-step lightning barrages every 11 ticks (`450-510`). Each step leaves 1 safe tile in the east column of the pen corresponding to the uncharged finale sword.
6. Upon death at 0 HP: plays `npc_ezekiel_finale_death01` (ID: `14697`), spawns death sword relic `16656`, and completes room after 10 ticks (`536-558`).

---

## 8. Unfinished / Stubbed Code
None. All geometric calculations (cleave exclusion, Manhattan star generation, lane intersections, dodge vectors) and finale barrage logic are complete.
