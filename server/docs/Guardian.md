# Fractured Archive: Guardian Specification

**Source File:** `server/plugins/minigames/tfa/Guardian.FracturedArchive.js`  
**Referenced Data:** `server/plugins/minigames/data/fractured-archive.json` (`hub.postGuardian`)  
**Status:** Complete

---

## 1. Overview & Purpose
`GuardianRoom` implements Encounter 1 of the Fractured Archive raid (`Guardian.FracturedArchive.js:146`). Players encounter an Inert Guardian at the center of the Archive ground floor. Touching it triggers its awakening sequence, initiating a multi-phase boss encounter with flying phases (shielded), battery overload mechanics, falling mushroom hazards, grounded DPS windows with vine tentacles, and an enraged phase.

---

## 2. Room Layout & Coordinates

All coordinates are on plane `z = 0` within the Archive area bounds defined in `Shared.SPATIAL.ARCHIVE` (`Guardian.FracturedArchive.js:44`):
- **Boss Spawn (Center):** `x: 4125, y: 5597, z: 0`, size `5x5` (`Guardian.FracturedArchive.js:64-70`)
- **Exit Portal:** `x: 4127, y: 5615, z: 0`, face `2`, type `10` (`Guardian.FracturedArchive.js:58-62`, `702`)
- **Batteries (2 active positions):**
  - West: `x: 4118, y: 5598, z: 0` (`Guardian.FracturedArchive.js:72-76`)
  - East: `x: 4133, y: 5598, z: 0` (`Guardian.FracturedArchive.js:72-76`)
- **Mushroom Hazards (9 positions):**
  - `[4118, 5589]`, `[4133, 5589]`, `[4118, 5606]`, `[4133, 5606]`, `[4125, 5611]`, `[4119, 5597]`, `[4132, 5597]`, `[4122, 5603]`, `[4129, 5603]` (`Guardian.FracturedArchive.js:46-56`)
- **Post-Guardian Alliance Entry:**
  - Armacus: `x: 4125, y: 5576, z: 0` running to `runTo: [4127, 5600]` (`fractured-archive.json:hub.postGuardian`, `Guardian.FracturedArchive.js:650-663`)
  - Guardians of Armadyl (4 spawns): `[4123, 5575]`, `[4127, 5575]`, `[4124, 5573]`, `[4126, 5573]`

---

## 3. Identifiers

### 3.1 NPCs
| Identifier Symbol | Name / Cache Key | Usage / Citation |
|---|---|---|
| `npc.GUARDIAN_INERT` | `"npc_archive_guardian_inert"` / `"<col=00ffff>Inert Guardian</col>"` | Dormant boss before encounter start (`Guardian.FracturedArchive.js:148`, `729`) |
| `npc.GUARDIAN_FLYING` | `"npc_archive_guardian_flying"` | Flying boss phase (shield active) (`Guardian.FracturedArchive.js:199`) |
| `npc.GUARDIAN_GROUNDED`| `"npc_archive_guardian_grounded"` | Grounded vulnerable boss (`Guardian.FracturedArchive.js:430`) |
| `npc.GUARDIAN` | `"npc_archive_guardian"` | Base transform for takeoff (`Guardian.FracturedArchive.js:469`) |
| `npc.GUARDIAN_DEAD` | `"npc_archive_guardian_dead"` | Dead boss model upon defeat (`Guardian.FracturedArchive.js:630`) |
| `npc.BATTERY_DORMANT` | `"npc_archive_battery_dormant"` | Inactive battery during dormance (`Guardian.FracturedArchive.js:154`) |
| `npc.BATTERY_ACTIVE` | `"npc_archive_battery_active"` | Active battery absorbing beam (`Guardian.FracturedArchive.js:204`, `569`) |
| `npc.BATTERY_DESTROYED`| `"npc_archive_battery_destroyed"` | Broken battery after absorbing beam (`Guardian.FracturedArchive.js:585`) |
| `npc.TENTACLE` | `"npc_archive_tentacle"` | Vine hazard during grounded phase (`Guardian.FracturedArchive.js:482`) |

### 3.2 Game Objects
| Identifier Symbol | Name / Cache Key | Usage / Citation |
|---|---|---|
| `loc.EXIT` | `"loc_archive_exit"` | Exit door (`Guardian.FracturedArchive.js:59`, `702`) |
| `loc.MUSHROOM` | `"loc_archive_mushroom"` | Sprouting mushroom obstacle (`Guardian.FracturedArchive.js:55`, `151`) |
| `loc.MUSHROOM_EXPLODED`| `"loc_archive_mushroom_exploded"` | Exploded mushroom state (`Guardian.FracturedArchive.js:319`) |

### 3.3 Animations (Sequences)
| Identifier Symbol | Name / Cache Key | Usage / Citation |
|---|---|---|
| `seq.GUARDIAN_WAKE` | `"npc_archive_guardian_wake"` | Wakeup animation on touch (`Guardian.FracturedArchive.js:198`) |
| `seq.GUARDIAN_FLY` | `"npc_archive_guardian_fly"` | Idle flying animation (`Guardian.FracturedArchive.js:217`) |
| `seq.GUARDIAN_MAGIC_FLY` | `"npc_archive_guardian_magic_attack01"` | Magic attack while flying (`Guardian.FracturedArchive.js:262`) |
| `seq.GUARDIAN_RANGE_FLY` | `"npc_archive_guardian_range_attack01" (ID: `14751`)` | Ranged attack while flying (`Guardian.FracturedArchive.js:263`) |
| `seq.GUARDIAN_SPECIAL_FLY` | `"npc_archive_guardian_special_attack01" (ID: `14753`)` | Spores/mushroom special attack (`Guardian.FracturedArchive.js:302`) |
| `seq.GUARDIAN_MELEE` | `"npc_archive_guardian_melee_attack01" (ID: `14752`)` | Melee swipe while grounded (`Guardian.FracturedArchive.js:343`) |
| `seq.GUARDIAN_RANGE_GROUND` | `"npc_archive_guardian_ground_range_attack01"` | Ranged attack while grounded (`Guardian.FracturedArchive.js:351`) |
| `seq.GUARDIAN_MAGIC_GROUND` | `"npc_archive_guardian_ground_magic_attack01"` | Magic attack while grounded (`Guardian.FracturedArchive.js:359`) |
| `seq.GUARDIAN_SWOOP` | `"npc_archive_guardian_swoop"` | Swoop down animation (`Guardian.FracturedArchive.js:416`) |
| `seq.GUARDIAN_LANDING` | `"npc_archive_guardian_landing"` | Landing animation into grounded form (`Guardian.FracturedArchive.js:429`) |
| `seq.GUARDIAN_TAKE_OFF` | `"npc_archive_guardian_take_off"` | Takeoff animation into flying form (`Guardian.FracturedArchive.js:471`) |
| `seq.GUARDIAN_ENRAGED` | `"npc_archive_guardian_enraged"` | Roar/focus animation before beam (`Guardian.FracturedArchive.js:556`) |
| `seq.GUARDIAN_SWOOSH` | `"npc_archive_guardian_swoosh"` | Ground dive movement animation (`Guardian.FracturedArchive.js:546`) |
| `seq.GUARDIAN_DEATH` | `"npc_archive_guardian_death01" (ID: `14749`)` | Boss death animation (`Guardian.FracturedArchive.js:625`) |
| `seq.BATTERY_DESPAWN` | `"npc_archive_battery_despawn"` | Battery overload breakdown (`Guardian.FracturedArchive.js:582`) |
| `seq.TENTACLE_SPAWN` | `"npc_archive_tentacle_spawn"` | Vine raising from floor (`Guardian.FracturedArchive.js:486`) |
| `seq.TENTACLE_ATTACK` | `"npc_archive_tentacle_attack"` | Vine lashing target (`Guardian.FracturedArchive.js:492`) |
| `seq.TENTACLE_DESPAWN` | `"npc_archive_tentacle_despawn"`| Vine submerging (`Guardian.FracturedArchive.js:501`) |

### 3.4 Spot Animations (Graphics)
| Identifier Symbol | Name / Cache Key | Usage / Citation |
|---|---|---|
| `spotanim.WAKE` | `"spotanim_archive_guardian_wake"` | Wakeup graphic (`Guardian.FracturedArchive.js:198`) |
| `spotanim.SPECIAL` | `"spotanim_archive_guardian_special"` | Spore cloud graphic on boss (`Guardian.FracturedArchive.js:303`) |
| `spotanim.MUSHROOM_POISON` | `"spotanim_archive_mushroom_poison"` | Poison burst at mushroom tile (`Guardian.FracturedArchive.js:317`) |
| `spotanim.SWOOP` | `"spotanim_archive_guardian_swoop"` | Swoop graphic on descent (`Guardian.FracturedArchive.js:417`) |
| `spotanim.LANDING` | `"spotanim_archive_guardian_landing"` | Impact dust graphic on landing (`Guardian.FracturedArchive.js:431`) |
| `spotanim.TAKE_OFF` | `"spotanim_archive_guardian_take_off"` | Takeoff graphic (`Guardian.FracturedArchive.js:472`) |
| `spotanim.TENTACLE_INTRO` | `"spotanim_archive_tentacle_intro"` | Vine spawn graphic (`Guardian.FracturedArchive.js:487`) |
| `spotanim.ENRAGED` | `"spotanim_archive_guardian_enraged"` | Gfx in slot 2 during enrage gaze (`Guardian.FracturedArchive.js:557`) |
| `spotanim.DEATH` | `"spotanim_archive_guardian_death"` | Death gfx in slot 2 (height 200) (`Guardian.FracturedArchive.js:626`) |

### 3.5 Projectiles
| Identifier Symbol | Name / Cache Key | Usage / Citation |
|---|---|---|
| `projectile.MAGIC` | `"projectile_archive_guardian_magic"` | Flying magic orb projectile (`Guardian.FracturedArchive.js:265`) |
| `projectile.RANGE` | `"projectile_archive_guardian_range"` | Flying ranged projectile (`Guardian.FracturedArchive.js:266`) |
| `projectile.MAGIC_GROUND` | `"projectile_archive_guardian_ground_magic"` | Ground magic projectile (`Guardian.FracturedArchive.js:353`) |
| `projectile.RANGE_GROUND` | `"projectile_archive_guardian_ground_range"` | Ground ranged projectile (`Guardian.FracturedArchive.js:361`) |

### 3.6 Sound Effects
| Sound Name | ID | Usage / Citation |
|---|---|---|
| `SOUND.WAKE` | `8820` | Guardian awakening sound (`Guardian.FracturedArchive.js:19`, `197`) |
| `SOUND.ATTACK_MAGIC` | `8822` | Flying magic attack sound (`Guardian.FracturedArchive.js:20`, `271`) |
| `SOUND.ATTACK_RANGE` | `8823` | Flying ranged attack sound (`Guardian.FracturedArchive.js:21`, `272`) |
| `SOUND.ATTACK_MELEE` | `8821` | Ground melee attack sound (`Guardian.FracturedArchive.js:22`, `344`) |
| `SOUND.SPECIAL` | `8824` | Spore special attack sound (`Guardian.FracturedArchive.js:23`, `305`) |
| `SOUND.SWOOP` | `8825` | Swoop flight sound (`Guardian.FracturedArchive.js:24`, `418`) |
| `SOUND.LAND` | `8826` | Impact landing sound (`Guardian.FracturedArchive.js:25`, `432`) |
| `SOUND.TENTACLE` | `8827` | Tentacle summon sound (`Guardian.FracturedArchive.js:26`, `488`) |
| `SOUND.BATTERY_EXPLODE`| `8828` | Battery overload explosion sound (`Guardian.FracturedArchive.js:27`, `588`) |
| `SOUND.MUSHROOM_EXPLODE`| `8829` | Mushroom poison blast sound (`Guardian.FracturedArchive.js:28`, `316`) |

---

## 4. Health & Shield Scaling

Scaled by party size using `Shared.scaled(table, size)` with minimum team size clamped to 2 (`Guardian.FracturedArchive.js:189-191`):

### 4.1 Shield Capacity (`SHIELD.table`)
| Party Size | Base Shield HP | Citation |
|---|---|---|
| 2 players | 250 | `Guardian.FracturedArchive.js:79` |
| 3 players | 375 | `Guardian.FracturedArchive.js:80` |
| 4 players | 500 | `Guardian.FracturedArchive.js:81` |
| 5 players | 625 | `Guardian.FracturedArchive.js:82` |

### 4.2 Boss Health Capacity (`HEALTH.table`)
| Party Size | Base HP | Citation |
|---|---|---|
| 2 players | 750 | `Guardian.FracturedArchive.js:86` |
| 3 players | 1,125 | `Guardian.FracturedArchive.js:87` |
| 4 players | 1,500 | `Guardian.FracturedArchive.js:88` |
| 5 players | 1,875 | `Guardian.FracturedArchive.js:89` |

- Battery Hitpoints: Scaled to `100 * Math.max(2, teamSize)` (`Guardian.FracturedArchive.js:205`).

---

## 5. Timing Delays & Mechanics (`TIME`)

| Parameter | Ticks / Value | Description / Citation |
|---|---|---|
| `TIME.WAKE` | 4 | Delay after touching Inert Guardian before flight starts (`Guardian.FracturedArchive.js:93`, `196`) |
| `TIME.WAKE_FLY` | 3 | Delay after wake anim before setting flying state (`Guardian.FracturedArchive.js:94`, `209`) |
| `TIME.ATTACK` | 4 | Regular auto-attack interval (flying & grounded) (`Guardian.FracturedArchive.js:95`, `256`) |
| `TIME.FIRST_SPECIAL` | 7 | Ticks after takeoff to first mushroom spore special (`Guardian.FracturedArchive.js:96`, `222`) |
| `TIME.SPECIAL_EVERY` | 13 | Interval between spore specials in flying phase (`Guardian.FracturedArchive.js:97`, `228`) |
| `TIME.MUSHROOM_EXPLODE` | 3 | Delay between boss special anim and mushroom detonations (`Guardian.FracturedArchive.js:98`, `308`) |
| `TIME.SWOOP` | 7 | Delay after shield breaks before swoop descent (`Guardian.FracturedArchive.js:99`, `414`) |
| `TIME.LAND` | 2 | Delay after swoop before landing impact (`Guardian.FracturedArchive.js:100`, `424`) |
| `TIME.FIRST_WINDOW` | 17 | Duration of first grounded DPS window (teams < 5) (`Guardian.FracturedArchive.js:101`, `447`) |
| `TIME.FIRST_WINDOW_FIVE`| 21 | Duration of first grounded window for teams of 5 (`Guardian.FracturedArchive.js:102`, `447`) |
| `TIME.WINDOW_GROWTH` | 8 | Extra ticks added to grounded window on subsequent landings (`Guardian.FracturedArchive.js:103`, `448`) |
| `TIME.TAKE_OFF_AFTER_THIRD`| 3 | Ticks after boss HP drops past a 1/3 threshold before takeoff (`Guardian.FracturedArchive.js:104`, `519`) |
| `TIME.VINES_FROM` | 4 | Earliest tick of grounded phase to spawn tentacles (`Guardian.FracturedArchive.js:105`, `450`) |
| `TIME.VINE_EVERY` | 12 | Interval between vine waves (`Guardian.FracturedArchive.js:106`, `450`) |
| `TIME.VINE_ATTACKS` | `[4, 7, 10]` | Ticks after vine spawn when attacks hit (`Guardian.FracturedArchive.js:107`, `489`) |
| `TIME.VINE_DESPAWN` | 12 | Ticks after spawn when vine performs despawn anim (`Guardian.FracturedArchive.js:108`, `501`) |
| `TIME.VINE_GONE` | 13 | Ticks after spawn when vine despawns completely (`Guardian.FracturedArchive.js:109`, `502`) |
| `TIME.ENRAGE_CYCLE` | 13 | Interval between enraged attacks (`Guardian.FracturedArchive.js:110`, `532`) |
| `TIME.DIVE_AFTER_SPECIAL`| 3 | Swoosh dive delay after enrage special on final landing (`Guardian.FracturedArchive.js:111`, `534`) |
| `TIME.FOCUS_AFTER_SPECIAL`| 5 | Focus gaze delay after enrage special (`Guardian.FracturedArchive.js:112`, `535`) |
| `TIME.BEAM_AFTER_FOCUS`| 5 | Beam strike delay after focus gaze (`Guardian.FracturedArchive.js:113`, `559`) |
| `TIME.BATTERY_DESTROYED`| 3 | Transform battery to destroyed after beam hits (`Guardian.FracturedArchive.js:114`, `584`) |
| `TIME.BATTERY_DAMAGE` | 5 | Shield/HP damage tick applied to Guardian from battery explosion (`Guardian.FracturedArchive.js:115`, `597`) |
| `TIME.DEATH` | 7 | Boss transform to dead model and room completion (`Guardian.FracturedArchive.js:116`, `629`) |
| `TIME.HUD_FADE` | 11 | Boss HUD bar fadeout tick (`Guardian.FracturedArchive.js:117`, `634`) |
| `TIME.HUD_GONE` | 15 | Boss HUD hide tick (`Guardian.FracturedArchive.js:118`, `637`) |
| `SWOOP_CYCLES` | 120 | Client cycles (2 ticks) for exactMove swoosh (`Guardian.FracturedArchive.js:42`, `547`) |
| `CAMERA_SHAKE_TICKS` | 4 | Camera shake duration during battery explosion (`Guardian.FracturedArchive.js:37`, `591`) |

---

## 6. Combat & Damage Formulas (`DAMAGE`)

| Type | Value / Formula | Citation |
|---|---|---|
| Auto Attack Base | `0..20` (Magic/Ranged) (`Shared.random(0, DAMAGE.ATTACK)`) | `Guardian.FracturedArchive.js:130`, `277` |
| Auto Attack Prayed | `40%` (`0.4`) (`DAMAGE.ATTACK_PRAYED`) | `Guardian.FracturedArchive.js:131`, `278` |
| Ground Melee Base | `0..25` (`DAMAGE.MELEE`) | `Guardian.FracturedArchive.js:132`, `346` |
| Ground Melee Prayed | `40%` (`DAMAGE.MELEE_PRAYED`) | `Guardian.FracturedArchive.js:133`, `347` |
| Mushroom Poison Blast | `20` unprayed, `50%` if protected magic (`DAMAGE.MUSHROOM_PRAYED`) | `Guardian.FracturedArchive.js:134-135`, `323` |
| Mushroom Distance Falloff | Full damage within 1 tile, halved within 2 tiles (`322`) | `Guardian.FracturedArchive.js:322` |
| Vine Lashing Base | `0..18` (`DAMAGE.VINE`) | `Guardian.FracturedArchive.js:136`, `497` |
| Vine Lashing Prayed | `40%` if protected melee (`DAMAGE.VINE_PRAYED`) | `Guardian.FracturedArchive.js:137`, `497` |
| Vine Reach | `2` tiles | `Guardian.FracturedArchive.js:32`, `494` |
| Focus Beam (Direct Hit) | **Instant Kill**: `99` unabsorbable true damage (`DAMAGE.BEAM`) | `Guardian.FracturedArchive.js:138`, `572` |
| Focus Beam (Absorbed) | `10` true damage to player standing by battery (`DAMAGE.BEAM_ABSORBED`)| `Guardian.FracturedArchive.js:139`, `575` |
| Battery Reach | `2` tiles | `Guardian.FracturedArchive.js:31`, `570` |
| Battery Shield Share | `65%` (`0.65`) of max shield removed on first battery overload (`BATTERY_SHARE`)| `Guardian.FracturedArchive.js:35`, `607` |
| Second Battery Overload| Strips remainder of shield **and** deals equivalent direct damage to Guardian HP | `Guardian.FracturedArchive.js:601-605` |

---

## 7. State Transitions (`PHASE`)

```
DORMANT ──(Touch)──> FLYING (Shield Active)
                         │
        ┌────────────────┴────────────────┐
        ▼ (Shield Depleted)               ▼ (HP drops below 1/3)
     LANDING                           ENRAGED (Gaze & Beam Active)
        │                                 │
        ▼                                 ▼
     GROUNDED (DPS Window + Vines) ──(Window End or 1/3 HP threshold)──> FLYING / DEAD
```

1. **`DORMANT` (0):**
   - Boss is `GUARDIAN_INERT`, batteries are `BATTERY_DORMANT`, exit opflags set to 0 (`Guardian.FracturedArchive.js:147-158`, `703`).
   - Player triggers `Touch` interaction (`716-722`).
2. **`FLYING` (1):**
   - Boss takes off, transform to `GUARDIAN_FLYING`, shield initialized (`199-201`).
   - HUD displays Cyan shield bar (`colors: [0, 4]`) (`208`).
   - Boss targets random fighter with alternating Magic / Ranged attacks every 4 ticks (`256-281`).
   - Spore special casts every 13 ticks, causing 3-5 random mushrooms to explode with poison gas (`301-326`).
   - When enraged, boss ticks enrage loop (`530-536`): spore special -> 5 ticks -> focus gaze -> 5 ticks -> deadly beam (`550-578`). Players must stand near active battery to deflect.
3. **`LANDING` (2):**
   - Triggered when shield hits 0 (`407-422`).
   - Boss pauses attacks, flies to room center, plays swoop anim (`seq.GUARDIAN_SWOOP`), impacts floor (`seq.GUARDIAN_LANDING`), sets transform to `GUARDIAN_GROUNDED` (`423-435`).
4. **`GROUNDED` (3):**
   - Vulnerable to standard damage; attacks with Melee (if in 1 tile) or Magic/Ranged (`333-365`).
   - HUD switches to Red HP bar (`colors: [0, 0]`) (`436`).
   - Vine tentacles spawn beside players, attacking 3 times (`482-506`).
   - Window ends on timer (`FIRST_WINDOW` or `FIRST_WINDOW + growth`) OR when passing 2/3 or 1/3 HP threshold (`511-526`).
   - At 0/3 HP threshold (enraged threshold), takeoff leads into final enraged phase (`521-524`).
   - When returning to ground with 0 HP thirds remaining (`final = true`), stays grounded permanently, alternating attacks with enrage gaze / dives (`441-443`, `534-536`).
5. **`DEAD` (4):**
   - When boss HP reaches 0 (`619-639`).
   - Plays `seq.GUARDIAN_DEATH`, `spotanim.DEATH`, removes tentacles and batteries, transforms to `GUARDIAN_DEAD` after 7 ticks (`625-632`).
   - Unlocks exit door (`644`), calls `Hub.openFirstSection(this)` (`645`), runs post-Guardian Alliance reinforcements cutscene (`650-663`).

---

## 8. Unfinished / Stubbed Code
None. The boss encounter is fully implemented with scaled health/shields, custom animations, projectiles, area sounds, and post-encounter alliance scene.
