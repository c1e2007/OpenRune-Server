# Gathering.FracturedArchive.js Spec

## Purpose
Governs lobby gathering activities: the dynamic rotation of the 10 Ascension rocks, wall-mining mechanics, Ascension shard generation, the periodic gathering sprite event, and atmospheric ambient banter among the Alliance builders.

- **Source File**: `server/plugins/minigames/tfa/Gathering.FracturedArchive.js` (lines 1–295)
- **External Data**: `server/plugins/minigames/data/fractured-archive.json` (`DATA.gathering`)

---

## Objects, NPCs & Items

### Objects (`loc`)
- `ROCK_ACTIVE`: `["tfa_gathering_rock_active01" (ID: `63266`), "tfa_gathering_rock_active02" (ID: `63267`), "tfa_gathering_rock_active03" (ID: `63268`)]` ("Mine", variant index 0..2) (`Gathering.FracturedArchive.js:86`, `Shared.FracturedArchive.js:57`)
- `ROCK_INACTIVE`: `["tfa_gathering_rock_inactive01" (ID: `63269`), "tfa_gathering_rock_inactive02" (ID: `63270`), "tfa_gathering_rock_inactive03" (ID: `63271`)]` (variant index 0..2) (`Gathering.FracturedArchive.js:86`, `Shared.FracturedArchive.js:58`)

### NPCs (`npc`)
- `tfa_gathering_sprite` (ID: `16691`)(`<col=00ffff>Sprite</col>`): Wandering sprite entity (`Gathering.FracturedArchive.js:203, 291`)
- `tfa_wizard_apprentice` (ID: `16693`): Shouts on rotation (`Gathering.FracturedArchive.js:110-111`)
- `BUILDERS`: `["alliance_builder_1" (ID: `16706`), "alliance_builder_2" (ID: `16707`), "alliance_builder_3" (ID: `16708`), "alliance_builder_4" (ID: `16709`)]` (`Gathering.FracturedArchive.js:238`, `Shared.FracturedArchive.js:45`)

### Items (`obj`)
- `ascension_shards` (ID: `34669`): Output of mining (1 shard) and shattering sprite (1–2 shards) (`Gathering.FracturedArchive.js:193, 225-227`, `Shared.FracturedArchive.js:68`)

### Animations & VFX
- `crystal_ascension01..03_raise`: Animation played when rock rises (`Gathering.FracturedArchive.js:92`, `Shared.FracturedArchive.js:74`)
- `crystal_ascension01..03_lower`: Animation played when rock lowers (`Gathering.FracturedArchive.js:92`, `Shared.FracturedArchive.js:75`)
- `human_mining_<metal>_pickaxe_wall`: Dynamic wall-mining sequence determined by equipped/inventory pickaxe (`Gathering.FracturedArchive.js:139`)
- `tfa_gathering_sprite_explode` (ID: `15063`): Sprite shatter animation (`Gathering.FracturedArchive.js:224`, `Shared.FracturedArchive.js:76`)

### Audio & Scripts
- Sound `ROCK_SHIFT` (`2661`): Plays to viewers when rocks rise or lower (`Gathering.FracturedArchive.js:95`)
- Sound `SHARD` (`3600`): Plays on successful shard mine (`Gathering.FracturedArchive.js:194`)
- Sound `SPRITE_APPEAR` (`10391`): Plays on sprite spawn (`Gathering.FracturedArchive.js:208`)
- Sound `SPRITE_SHATTER` (`10467`): Plays on sprite shatter (`Gathering.FracturedArchive.js:229`)
- Client Script `7192` (`SPRITE_SHARDS`): Arguments `(npcId, SPRITE_LOOT_KEY (196151), shardId, count)` (`Gathering.FracturedArchive.js:35, 228`)

---

## Spatial Layout & Coordinates

### The 10 Ascension Rocks (`DATA.rocks`, `data/fractured-archive.json:74-85`)
| Index | Coordinates (`[x, y]`) | Plane | Variant (0..2) | Facing Orientation (0..3) |
|---|---|---|---|---|
| 0 | `[4111, 5538]` | 0 | 0 | 0 |
| 1 | `[4113, 5533]` | 0 | 0 | 3 |
| 2 | `[4116, 5535]` | 0 | 0 | 0 |
| 3 | `[4116, 5537]` | 0 | 1 | 2 |
| 4 | `[4113, 5538]` | 0 | 1 | 2 |
| 5 | `[4115, 5532]` | 0 | 1 | 1 |
| 6 | `[4117, 5534]` | 0 | 2 | 3 |
| 7 | `[4114, 5539]` | 0 | 2 | 1 |
| 8 | `[4110, 5536]` | 0 | 2 | 1 |
| 9 | `[4111, 5535]` | 0 | 2 | 0 |

### Sprite Spawn Location
- Coords: `[4115, 5536, 0]`, wander radius 3 (`Gathering.FracturedArchive.js:202-203`, `data/fractured-archive.json:88`)

---

## Timings, Rotations & Mechanics

### Rock Rotation Loop
- Active Rocks at one time: `DATA.activeCount = 3` (`Gathering.FracturedArchive.js:102`, `data/fractured-archive.json:86`)
- Rotation Interval: `DATA.rotateTicks = 289` ticks (`Gathering.FracturedArchive.js:8, 260`, `data/fractured-archive.json:87`)
- Shuffling: Selects 3 new rocks from the 7 currently inactive rocks (a new set never retains active rocks from previous cycle) (`Gathering.FracturedArchive.js:101-105`).
- On rotation after the initial set has been shown, the Wizard Apprentice (`WIZARD_APPRENTICE`) forces overhead shout: `"The roots are shifting!"` (`Gathering.FracturedArchive.js:111`).
- Active miners on rocks that lower are immediately stopped (`stopMining(player, true)`) (`Gathering.FracturedArchive.js:107`).

### Mining Mechanics
- Swing Re-animation Interval: `SWING_TICKS = 4` ticks (`Gathering.FracturedArchive.js:37, 183`)
- Attempt Interval: `session.pickaxe.attemptIntervalTicks` (`Gathering.FracturedArchive.js:184`)
- Target Varp: `GATHERING_COORD` (Varp 5916) sends packed coordinate `(z << 28) | (x << 14) | y` (`Gathering.FracturedArchive.js:159`)
- Success Chance Formula:
  $$\text{Chance} = 0.05 + (\text{Mining Level} \times 0.0003) + (\text{Pickaxe Speed} \times 0.1)$$
  Source: `Gathering.FracturedArchive.js:41, 186`
- Output: 1 `ascension_shards` (ID: `34669`)per success (`Gathering.FracturedArchive.js:193`).
- Full Inventory Check: Cancels mining if inventory has no free slots and does not already hold shards (`Gathering.FracturedArchive.js:188-191`).

### Gathering Sprite
- Scheduled Spawn: Once per rotation window, randomized between `cycle + random(20, rotateTicks - 40)` (`Gathering.FracturedArchive.js:114`)
- Lifetime: `DATA.sprite.lifeTicks = 40` ticks before automatic despawn (`Gathering.FracturedArchive.js:206, 267`, `data/fractured-archive.json:88`)
- Interaction: `"Look-at"` (`Gathering.FracturedArchive.js:291`)
- Shatter Effect: Plays `SPRITE_EXPLODE`, awards 1–2 `ascension_shards` (ID: `34669`), executes client script `7192`, plays sound `SPRITE_SHATTER` (`10467`), despawns 2 ticks later (`Gathering.FracturedArchive.js:223-231`).

### Builders Banter
- Banter Frequency: Randomized interval between `60` and `140` ticks (`BANTER_EVERY = [60, 140]`) (`Gathering.FracturedArchive.js:40, 257, 271`)
- Line Delay: `BANTER_REPLY_TICKS = 4` ticks between boast and reply (`Gathering.FracturedArchive.js:39, 243`)
- Retort Chance: `10%` (`Math.random() < 0.1`) after another 4 ticks (`Gathering.FracturedArchive.js:245`)
- Dialogue Texts (`data/fractured-archive.json:89-93`):
  1. Boast: `"This bridge will hold a thousand marching soldiers once I'm done with it!"`
  2. Reply: `"Stop boasting and get back to work, pal."`
  3. Retort: `"I am!"`

---

## Completeness
**Complete**: Full rock cycling, math formulas, sprite lifecycle, mining loops, audio, and builder tasks implemented.
