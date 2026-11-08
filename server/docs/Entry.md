# Entry.FracturedArchive.js Spec

## Purpose
Handles entrance to the Fractured Archive lobby from the Chasm of Tears shortcut, persistent miniquest/shortcut state tracking, and the opening narrative cutscene played on a player's first visit.

- **Source File**: `server/plugins/minigames/tfa/Entry.FracturedArchive.js` (lines 1–202)
- **External Data**: `server/plugins/minigames/data/fractured-archive.json` (`DATA.intro`)

---

## Entry and Exit Conditions
- **Shortcut Unlock Condition**: Player enters the Chasm of Tears map square (`Shared.CHASM`, coords `[4032..4095, 4544..4607]`) after completing *While Guthix Sleeps* (`Shared.questComplete(player)`) (`Entry.FracturedArchive.js:50-55`).
  - Sets persistent attribute `"fractured-archive:shortcut-unlocked"` = `true` (`Entry.FracturedArchive.js:29, 53`).
  - Sets varbit `wgs_tfa_shortcut_unlocked` (16354) = `1` (`Entry.FracturedArchive.js:54`).
- **Shortcut Usage Condition ("Crawl-through")**: Object interaction with `luc2_raid_entry_multi` (ID: `62542`)(`Entry.FracturedArchive.js:68`). Player must have finished *While Guthix Sleeps* (`Entry.FracturedArchive.js:69`).
  - If miniquest stage < 2 (`STAGE.INTRO_SEEN`): Triggers `playIntro(player)` cutscene (`Entry.FracturedArchive.js:77-79`).
  - If miniquest stage >= 2: Teleports directly to `Shared.TILE.LOBBY_ARRIVAL` (`{ x: 4127, y: 5508, z: 0 }`) (`Entry.FracturedArchive.js:81`).
- **Exit to Chasm ("Enter")**: Object interaction with `tfa_lobby_raid_exit` (ID: `63009`)(`Entry.FracturedArchive.js:90`).
  - Emits custom event `"wgs:enter-chasm"` with destination `Shared.TILE.CHASM_EXIT` (`{ x: 4053, y: 4568, z: 0 }`) (`Entry.FracturedArchive.js:98`).

---

## State Transitions & Miniquest Stages
- `STAGE.NOT_STARTED`: `0` (`Entry.FracturedArchive.js:32`)
- `STAGE.INTRO_SEEN`: `2` (Set upon completing cutscene or logging out during it; `Entry.FracturedArchive.js:32, 183`)
- `STAGE.ENTERED`: `4` (Set when entering the raid; `Entry.FracturedArchive.js:32`)
- Persistent Attributes:
  - `"fractured-archive:shortcut-unlocked"` (boolean, default false) (`Entry.FracturedArchive.js:29, 194`)
  - `"fractured-archive:miniquest"` (int, default 0) (`Entry.FracturedArchive.js:30, 195`)
- Tracked Varbits:
  - `wgs_tfa_shortcut_unlocked` (`Shared.id("varbit", "SHORTCUT")` = 16354) (`Entry.FracturedArchive.js:45`)
  - `tfa_miniquest` (`Shared.id("varbit", "MINIQUEST")` = 16426) (`Entry.FracturedArchive.js:46`)

---

## IDs & Data Values

### Objects (`loc`)
- `luc2_raid_entry_multi` (ID: `62542`): Blocked cavity/Opening in Chasm (`Entry.FracturedArchive.js:68`, `Shared.FracturedArchive.js:51`)
- `tfa_lobby_raid_exit` (ID: `63009`): Lobby exit opening back to Chasm (`Entry.FracturedArchive.js:90`, `Shared.FracturedArchive.js:52`)

### NPCs (`npc`)
- `ARMACUS_CUTSCENE` (`tfa_armacus_selles_cutscene`, ID 16727) at `[4137, 5547, 0]`, facing `[4136, 5548]` (`data/fractured-archive.json:5`)
- `EVA_CUTSCENE` (`tfa_eva_cashien_cutscene`, ID 16728) at `[4136, 5550, 0]`, facing `[4135, 5549]` (`data/fractured-archive.json:6`)
- `IVY_CUTSCENE` (`tfa_ivy_sophista_cutscene` (ID: `16729`), ID 16729) at `[4137, 5549, 0]`, facing `[4136, 5548]` (`data/fractured-archive.json:7`)

### Animations (`seq`)
- `human_longcrawl` (ID: `2796`)(`Shared.id("seq", "LONGCRAWL")`): Player crawl animation (`Entry.FracturedArchive.js:72, 93`)
- `emote_bow` (ID: `858`)(`Shared.id("seq", "BOW")`): Ivy Sophista bow upon cutscene exit (`Entry.FracturedArchive.js:171`)
- `emote_laugh` (ID: `861`)(`Shared.id("seq", "LAUGH")`): Armacus laugh during conversation (`data/fractured-archive.json:44`)
- Dialogue chathead animations: `554`, `555`, `567`, `568`, `569`, `570`, `576`, `588`, `589`, `590`, `591`, `613`, `13954`, `13958`, `13968` (`data/fractured-archive.json:21-60`)

### Sound & Music
- Sound `CRAWL` (`2454`): 4 loops, delay 4 (`Entry.FracturedArchive.js:35-36, 73, 94`)
- Music `INTO_THE_ARCHIVE` (`891`): Unlocked and played on cutscene start (`Entry.FracturedArchive.js:131-132`)

---

## Timings, Camera & Sequences

### Crawl Transition
- Crawl duration: `CRAWL_MOVE_TICKS = 2` ticks (`Entry.FracturedArchive.js:34, 75, 96`)
- Fade out immediately on click, move 2 ticks later, fade in 1 tick after arrival (`Entry.FracturedArchive.js:74-82, 95-99`).

### Opening Cutscene Script (`Entry.FracturedArchive.js:122-189`, `data/fractured-archive.json`)
- **Player Start Tile**: `Shared.TILE.INTRO_START` (`{ x: 4131, y: 5540, z: 0 }`) (`Entry.FracturedArchive.js:126`)
- **Camera Movement Rates**: `rate: 232, rate2: 100` (`Entry.FracturedArchive.js:37`)
  - **Tick 1**: Move to `[4123, 5551, 1100]`, look at `[4123, 5562, 500]` (`data/fractured-archive.json:10`)
  - **Tick 2**: Glide to `[4132, 5551, 1100]` over 500 cycles (`ease_in_sine`) (`data/fractured-archive.json:11`)
  - **Tick 17**: Move to `[4127, 5542, 1100]`, look at `[4127, 5562, 900]` and glide to `[4127, 5532, 1000]` over 555 cycles (`ease_out_sine`) (`data/fractured-archive.json:12-13`)
  - **Tick 27**: Move to `[4119, 5545, 500]`, look at `[4113, 5550, 200]` (`data/fractured-archive.json:14`)
  - **Tick 32**: Move to `[4129, 5539, 800]`, look at `[4133, 5545, 500]` (`data/fractured-archive.json:15`)
- **Player Walk**: At Tick 32, walks waypoint path `[[4131, 5544], [4135, 5548]]` (`data/fractured-archive.json:17-18`)
- **Dialogue Start**: At Tick 41 (`data/fractured-archive.json:19`), 40 dialogue lines.
  - Lines 1 (`Ivy`) and 35 (`Player`) have `cutOffAfter: 3` ticks without needing player click (`data/fractured-archive.json:21, 55`, `Entry.FracturedArchive.js:163`).
- **Cutscene Exit**:
  - Ivy bows after 1 tick (`data/fractured-archive.json:63`, `Entry.FracturedArchive.js:171`).
  - Actors walk off: Ivy to `[4134, 5546]`, Eva to `[4134, 5549]`, Armacus to `[4136, 5547]` (`data/fractured-archive.json:65-67`, `Entry.FracturedArchive.js:174`).
  - Fade out after 2 ticks (`data/fractured-archive.json:69`, `Entry.FracturedArchive.js:176`).
  - End scene after 4 ticks (`data/fractured-archive.json:70`, `Entry.FracturedArchive.js:177`).
  - Teleport player to `Shared.TILE.INTRO_END` (`{ x: 4135, y: 5548, z: 0 }`), advance miniquest to `STAGE.INTRO_SEEN` (2) (`Entry.FracturedArchive.js:183-185`).

---

## Completeness
**Complete**: Full shortcut gating, animation, audio, camera cutscene, and dialogue chain implementation.
