# Fractured Archive: Bork & Smorks Specification

**Source File:** `server/plugins/minigames/tfa/Bork.FracturedArchive.js`  
**Status:** Complete

---

## 1. Overview & Purpose
`BorkRoom` implements the Section 1 East encounter of the Fractured Archive (`Bork.FracturedArchive.js:4-55`). The encounter consists of a dual boss fight:
- **Bork (4x4):** Pursues the primary tank player while striking his gong to create rolling dust shockwaves.
- **The Smorks (3x3 Cannon Tower):** Shells non-tank players with ranged/magic volleys, fires incendiary napalm creating hazardous oil spills, and launches heavy cannonballs.
- Players lure heavy cannonballs onto Bork to stun him for 14 ticks, nullifying his flat armor and enabling 100% accurate melee damage, followed by a room-wide stomp that players must dodge by hiding in the cannon tower's geometric shadow.

---

## 2. Geometry & Spawns

All entities operate on plane `z = 0` (`Bork.FracturedArchive.js:62-66`):
- **Bork Spawn:** `x: 4194, y: 5603, z: 0`, size `4x4`, face `WEST` (Direction ID 3) (`Bork.FracturedArchive.js:63`, `134-135`)
- **Smorks Tower Spawn:** `x: 4190, y: 5598, z: 0`, size `3x3`, face `WEST` (`Bork.FracturedArchive.js:64`, `134-136`)
- **Arena Bounds:** `minX: 4184, maxX: 4198, minY: 5591, maxY: 5607`. The four extreme corners `[minX/maxX, minY/maxY]` are clipped/inaccessible (`Bork.FracturedArchive.js:65`, `654-658`).
- **Tower Line-of-Sight Blockers:** 9 invisible blocking objects (`loc.invisible_type8_blockrange`) placed on all tiles occupied by the tower (`4190..4192, 5598..5600`) (`Bork.FracturedArchive.js:138-139`).

---

## 3. Identifiers

### 3.1 NPCs
| Identifier Symbol / Name | Cache ID / Key | Details / Citation |
|---|---|---|
| `Bork` | `16640` (`"tfa_bork" (ID: `16640`)`) | Main boss entity (`Bork.FracturedArchive.js:11`, `135`) |
| `Smorks Tower` | `16641` (`"tfa_smork" (ID: `16641`)`) | Stationary 3x3 artillery platform (`Bork.FracturedArchive.js:11`, `136`) |
| `HP UI Handler` | `16642` (`"tfa_bork_smork_hp_ui_handler" (ID: `16642`)`) | Dual boss bar handler (`Bork.FracturedArchive.js:13`, `152`) |

### 3.2 Game Objects
| Identifier Symbol / Name | Cache Key | Details / Citation |
|---|---|---|
| Range Blocker | `invisible_type8_blockrange` (ID: `31588`)| Tower projectile obstacle (`Bork.FracturedArchive.js:138-139`) |
| Oil Spill | `tfa_bork_ragged_tile` (ID: `62544`)| Hazardous burning terrain (`Bork.FracturedArchive.js:320-326`) |

### 3.3 Animations (Sequences)
| Identifier Symbol / Key | Description / Citation |
|---|---|
| `npc_bork_gong_melee01` (ID: `14542`)| Bork swinging gong hammer (`Bork.FracturedArchive.js:202`) |
| `npc_smork_cannon_attack01` (ID: `14554`)| Tower firing normal volley or napalm (`Bork.FracturedArchive.js:275`, `293`) |
| `npc_smork_big_cannon_attack01` (ID: `14555`)| Tower loading and firing heavy bomb (`Bork.FracturedArchive.js:374`) |
| `npc_bork_14_cycle_stun01` (ID: `14545`)| Bork dazed stun animation (`Bork.FracturedArchive.js:400`) |
| `npc_bork_enraged_stomp_attack_in01` (ID: `14549`)| Bork preparing enraged stomp (`Bork.FracturedArchive.js:422`) |
| `npc_bork_enraged_stomp_attack01` (ID: `14550`)| Bork performing floor impact stomp (`Bork.FracturedArchive.js:425`) |
| `npc_bork_enraged_stomp_attack_cycle_and_out01` (ID: `14551`)| Bork recovering from stomp (`Bork.FracturedArchive.js:430`) |
| `npc_bork_death01` (ID: `14541`)| Bork death animation (`Bork.FracturedArchive.js:543`) |

### 3.4 Spot Animations (Graphics & Projectiles)
| Key | Type | Description / Citation |
|---|---|---|
| `tfa_wave_dust_short` (ID: `4395`)| Graphic | Dust ring spreading outward from gong/stomp (`Bork.FracturedArchive.js:207`, `451`) |
| `vfx_smork_mage_attack_projanim01` (ID: `4057`)| Projectile | Magic volley potion projectile (`Bork.FracturedArchive.js:273`) |
| `vfx_smork_range_attack_projanim01` (ID: `4056`)| Projectile | Ranged volley bone projectile (`Bork.FracturedArchive.js:273`) |
| `gargboss_debris_shadow_120` (ID: `1447`)| Graphic | Shadow marker for incoming napalm (`Bork.FracturedArchive.js:295`) |
| `vfx_smork_napalm_fire_projanim01` (ID: `4045`)| Projectile | Flying fire projectile for napalm (`Bork.FracturedArchive.js:296`) |
| `vfx_smork_napalm_fire_spotanim01` (ID: `4046`)| Graphic | Fire splash on impact (`Bork.FracturedArchive.js:306`) |
| `vfx_smork_napalm_splat_spotanim01` (ID: `4047`)(`_90`, `_180`, `_270`) | Graphic | Oil puddle graphics on splash (`Bork.FracturedArchive.js:303`, `307`) |
| `gargboss_debris_shadow_150` (ID: `1448`)| Graphic | Shadow marker for heavy cannonball (`Bork.FracturedArchive.js:376`) |
| `cannonball_travel_big` (ID: `4440`)| Projectile | Heavy cannonball bomb projectile (`Bork.FracturedArchive.js:377`) |
| `vfx_bork_14_cycle_stun_spotanim01` (ID: `4041`)| Graphic | Stun stars on Bork during daze (`Bork.FracturedArchive.js:401`) |
| `vfx_bork_enraged_stomp_spotanim01` (ID: `4039`)| Graphic | Shockwave visual on stomp impact (`Bork.FracturedArchive.js:426`) |
| `vfx_bork_death_spotanim01` (ID: `4036`)| Graphic | Death burst on Bork (`Bork.FracturedArchive.js:544`) |
| `vfx_smork_death_explosion_spotanim01` (ID: `4062`)| Graphic | Tower explosion on death (`Bork.FracturedArchive.js:578`) |
| `vfx_smork_goblins_death_spotanim01` (ID: `4061`)| Graphic (Slot 1) | Goblins flying off tower (`Bork.FracturedArchive.js:579`) |
| `vfx_smork_tower_death_spotanim01` (ID: `4060`)| Graphic (Slot 2) | Tower crumbling (`Bork.FracturedArchive.js:580`) |
| `vfx_smork_napalm_despawn_spotanim01*` | Graphic | Oil despawn burst on room victory (`Bork.FracturedArchive.js:608-612`) |

### 3.5 Sound Effects
| ID | Description / Citation |
|---|---|
| `12769` | Room encounter start sound (`Bork.FracturedArchive.js:154`) |
| `10051` | Bork gong strike / shockwave sound (`Bork.FracturedArchive.js:203`, `452`) |
| `12240` | Tower firing napalm sound (`Bork.FracturedArchive.js:294`) |
| `12239` | Napalm fire splash impact sound (`Bork.FracturedArchive.js:309`) |
| `12248` | Tower firing heavy bomb sound (`Bork.FracturedArchive.js:375`) |
| `3201`, `12273`, `12758`, `12249` | Dazed stun sound burst (`Bork.FracturedArchive.js:404`) |
| `12761` | Smork defeat voice ("Uh oh.") (`Bork.FracturedArchive.js:576`) |
| `12251` | Tower destruction sound (`Bork.FracturedArchive.js:581`) |
| `12747..12756` (9 variants) | Goblin voice lines during napalm cast (`Bork.FracturedArchive.js:116`, `288`) |

---

## 4. Boss Stats & Scaling

### 4.1 Hitpoints Scaling
Scaled by team size clamped to 2..4 (`Bork.FracturedArchive.js:67-68`, `150-151`):
| Entity | 2 Players | 3 Players | 4+ Players | Citation |
|---|---|---|---|---|
| **Bork** | 1,500 | 2,180 | 2,810 | `Bork.FracturedArchive.js:67` |
| **Smorks Tower** | 600 | 870 | 1,120 | `Bork.FracturedArchive.js:68` |

- Secondary HP bar colors: `[9312, 22784, 31104]` (`Bork.FracturedArchive.js:69`, `153`).

### 4.2 Flat Armor & Defense
- **Bork Flat Armor:** `10` base damage reduction; reduced to `2` against Magic; reduced to `0` while dazed (`Bork.FracturedArchive.js:102`, `513`).
- **Smorks Flat Armor:** `2` base damage reduction (`Bork.FracturedArchive.js:102`, `514`).
- **Dazed State:** While dazed, all incoming player Melee attacks bypass accuracy rolls (`forceAccurate = true`) (`Bork.FracturedArchive.js:520-523`).

---

## 5. Timings, Mechanics & Damage Formulas

### 5.1 Timings (`TIME`)
| Parameter | Value | Details / Citation |
|---|---|---|
| `FIRST_GONG` | 8 ticks | Delay before first gong attack (`Bork.FracturedArchive.js:72`, `157`) |
| `GONG` Tempo Spacing | `[7, 6, 5, 4]` ticks | Interval between gong attacks across tempo tiers 0..3 (`Bork.FracturedArchive.js:73`, `198`) |
| `GONG_SECOND` | 2 ticks | Delay from first gong beat to second beat (`Bork.FracturedArchive.js:74`, `217`) |
| `FIRST_VOLLEY` | 13 ticks | Delay before Smorks fire first artillery volley (`Bork.FracturedArchive.js:75`, `158`) |
| `SPACING` Tempo Spacing | `[7, 6, 5, 4]` ticks | Interval between Smorks volleys across tempo tiers (`Bork.FracturedArchive.js:76`, `258`) |
| `AFTER_DAZE` | 39 ticks | Delay before Smorks resume full cycle after daze (`Bork.FracturedArchive.js:77`, `407`) |
| `NAPALM_CAST` | 1 tick | Delay from telegraph line to projectile fire (`Bork.FracturedArchive.js:78`, `291`) |
| `NAPALM_LANDS` | 4 ticks | Flight time before napalm impacts (`Bork.FracturedArchive.js:79`, `297`) |
| `OIL_LASTS` | 199 ticks | Duration oil puddle remains on tile (`Bork.FracturedArchive.js:80`, `327`) |
| `BOMB_CAST` | 2 ticks | Telegraph delay before heavy bomb launch (`Bork.FracturedArchive.js:81`, `371`) |
| `BOMB_LANDS` | 5 ticks | Flight time before heavy bomb impacts floor (`Bork.FracturedArchive.js:82`, `378`) |
| `STOMP_IN` | 14 ticks | Duration of daze stun before stomp commences (`Bork.FracturedArchive.js:83`, `405`) |
| `STOMP` | 2 ticks | Delay from stomp telegraph anim to impact anim (`Bork.FracturedArchive.js:84`, `423`) |
| `SHOCKWAVES` | `[3, 6, 9, 12]` ticks | Shockwave emission ticks from stomp start (`Bork.FracturedArchive.js:85`, `428`) |
| `RECOVER` | 8 ticks | Bork recovery animation trigger (`Bork.FracturedArchive.js:86`, `429`) |
| `RETARGET` | 15 ticks | Bork selects new target: *"Bork smash <player> now."* (`Bork.FracturedArchive.js:87`, `432-436`) |
| `GONG_RESUMES` | 19 ticks | Bork resumes normal chasing and gong attacks (`Bork.FracturedArchive.js:88`, `437`) |
| `MISSED_STOMP` | 2 ticks | Delay before stomp if bomb missed Bork (`Bork.FracturedArchive.js:89`, `389`) |
| `STOMP_ALONE` | 45 ticks | Frequency of Bork stomping if Smorks die first (`Bork.FracturedArchive.js:90`, `589`) |
| `BORK_GONE` | 7 ticks | Despawn delay after Bork dies (`Bork.FracturedArchive.js:91`, `547`) |
| `FRENZY_AFTER` | 4 ticks | Delay before Smorks frenzy kicks in after Bork dies (`Bork.FracturedArchive.js:92`, `550`) |
| `FRENZY` | 2 ticks | Attack interval during Smorks frenzy (`Bork.FracturedArchive.js:93`, `567`) |
| `SMORK_GONE` | 9 ticks | Despawn delay after tower is destroyed (`Bork.FracturedArchive.js:97`, `584`) |
| `BURN_EVERY` | 4 ticks | Damage interval for oil burns (`Bork.FracturedArchive.js:98`, `354`) |
| `BURN_HITS` | 5 ticks | Number of burn ticks inflicted (`Bork.FracturedArchive.js:99`, `349`) |

### 5.2 Damages & Calculations (`DAMAGE`)
| Source | Damage Amount | Mechanics / Citation |
|---|---|---|
| **Gong Strike** | `30` base | Melee. 50% damage reduction if Protect from Melee is active (`Bork.FracturedArchive.js:104`, `213`). Reaches out up to 3 tiles towards target on beat 1; 1 tile ring on beat 2 (`216-217`). |
| **Smorks Volley** | `25` base | Ranged (bones) or Magic (potions). **100% blocked** by correct protection prayer (`prayerMultiplier: 0`) (`Bork.FracturedArchive.js:104`, `279`). |
| **Napalm Splash** | `17..35` | Direct damage to players standing in splash zone (`Bork.FracturedArchive.js:104`, `312`). Deals `25..50` direct damage to Bork if in splash (`314`). |
| **Oil Tile Damage** | `6..7` per tick | Dealt each tick standing on oil (`Bork.FracturedArchive.js:104`, `340`). |
| **Burn Status** | `2` damage | Ticks every 4 ticks for 5 hits (`Bork.FracturedArchive.js:104`, `359`). |
| **Heavy Bomb** | `20..40` | Dealt to players within 1 tile of impact (`Bork.FracturedArchive.js:104`, `384`). Stuns Bork if impacting directly on his 4x4 footprint (`387`). |
| **Stomp Shockwave**| `35` flat | **Unprayable** (`prayable: false`) (`Bork.FracturedArchive.js:104`, `463`). Covers entire arena except tiles in Tower Shadow (`457`, `489-495`). |

---

## 6. Flow, Phasing & Death

### 6.1 Tempo Progression (`checkTempo`)
Triggered when Smorks tower HP drops below 75%, 50%, and 25% (`Bork.FracturedArchive.js:117`, `497-505`):
- **75% HP:** *"Bork get into it!"* / *"Smorks go faster!"* -> tempo tier 1 (spacing 6 ticks).
- **50% HP:** *"Bork make fast drum!"* / *"Smorks feeling drum beat now!"* -> tempo tier 2 (spacing 5 ticks).
- **25% HP:** *"Bork maximum crush!"* / *"Smorks go fastest!"* -> tempo tier 3 (spacing 4 ticks).

### 6.2 Death Transitions
1. **Bork Dies First:**
   - Bork plays `npc_bork_death01` (ID: `14541`), chats *"Smorks... avenge... Bork."*, despawns 7 ticks later (`Bork.FracturedArchive.js:538-548`).
   - Smorks yell *"Human die for that!"* and enter permanent Frenzy 4 ticks later: fires volleys at everyone every 2 ticks, with napalm every 5 volleys (`Bork.FracturedArchive.js:549-568`).
2. **Smorks Die First:**
   - Tower explodes with multi-slot spotanims, fades over 30 cycles, despawns at 9 ticks (`Bork.FracturedArchive.js:570-587`).
   - Bork continues alone: without cannonballs to stun him, he periodically stomps on his own every 45 ticks (`Bork.FracturedArchive.js:589-593`). Without the tower, **the entire arena becomes lethal** during stomps.
3. **Victory:**
   - Triggers when both entities are dead (`Bork.FracturedArchive.js:596-598`).
   - Destroys remaining oil spills with despawn graphics and hides dual boss bars (`606-615`).

---

## 7. Unfinished / Stubbed Code
None. All geometry, shadow raycasting, tempo shifts, damage adjustments, and death sequences are completely modeled.
