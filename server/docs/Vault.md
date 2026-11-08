# Fractured Archive: Vault Specification

**Source File:** `server/plugins/minigames/tfa/Vault.FracturedArchive.js`  
**Referenced Data:** `server/plugins/minigames/data/fractured-archive.json` (`loot`)  
**Status:** Complete

---

## 1. Overview & Purpose
`VaultRoom` manages the final post-raid rewards chamber located on Level 2 (`z = 2`) (`Vault.FracturedArchive.js:3-23`). Following Ocellus' defeat, players travel to the island vault via The Blade:
- 8 individual player reward chests correspond to party roster slots.
- Opening a chest transforms it into a Rift, revealing the player's personal loot interface (Interface 973, Container 1029).
- If a unique item rolled, a special Unique Chest spawns at the north end of the vault island.
- The Merit Scroll object allows inspecting raid records and leaderboards.
- A small exit Rift spawns after 15 ticks, allowing players to leave or quick-leave back to the lobby. Unclaimed loot is automatically banked or held in player storage across sessions.

---

## 2. Geometry & Spawns

All entities are on Level 2 (`z = 2`) (`Vault.FracturedArchive.js:35-42`):
- **Arrival Tile:** `x: 4127, y: 5779, z: 2` (`Vault.FracturedArchive.js:7`)
- **Player Reward Chests (8 locations):**
  - Slot 0: `[4124, 5793]` | Slot 1: `[4130, 5793]`
  - Slot 2: `[4121, 5796]` | Slot 3: `[4133, 5796]`
  - Slot 4: `[4120, 5800]` | Slot 5: `[4134, 5800]`
  - Slot 6: `[4121, 5803]` | Slot 7: `[4133, 5803]` (`Vault.FracturedArchive.js:36`)
- **Unique Chest Spawn:** `x: 4126, y: 5806, z: 2` (`Vault.FracturedArchive.js:37`)
- **Exit Rift Spawn:** `x: 4126, y: 5796, z: 2` (spawns 15 ticks after arrival: `RIFT_AFTER = 15`) (`Vault.FracturedArchive.js:38`, `43`, `68`)
- **Vault Exit Loc:** `x: 4127, y: 5773, z: 2` (`Vault.FracturedArchive.js:39`, `54`)
- **Scoreboard / Merit Scroll:** `x: 4129, y: 5778, z: 2` (`Vault.FracturedArchive.js:40`, `55`)
- **Braziers (2):** `[4131, 5805]`, `[4123, 5805]` (`Vault.FracturedArchive.js:41`, `56`)

---

## 3. Identifiers

### 3.1 NPCs
| Identifier Symbol / Name | Cache ID / Key | Details / Citation |
|---|---|---|
| `Personal Reward Chests` | `"tfa_rewards_chest_vault_{1..8}_closed"` | Slot chests 1..8 closed (`Vault.FracturedArchive.js:61`) |
| `Personal Reward Chests (Open)` | `"tfa_rewards_chest_vault_{1..8}_open"` | Slot chests 1..8 transformed on open (`Vault.FracturedArchive.js:88`) |
| `Unique Chest (Closed)` | `"tfa_unique_chest_vault_closed" (ID: `16730`)` | Spawns at north if unique rolled (`Vault.FracturedArchive.js:66`) |
| `Unique Chest (Open)` | `"tfa_unique_chest_vault_open" (ID: `16731`)` | Transformed unique chest on open (`Vault.FracturedArchive.js:369`) |
| `Exit Rift` | `"tfa_vault_exit_small" (ID: `16690`)` | Small exit rift portal (`Vault.FracturedArchive.js:68`, `425`) |

### 3.2 Game Objects
| Identifier Symbol / Name | Cache Key | Details / Citation |
|---|---|---|
| Vault Exit Door | `tfa_vault_exit` (ID: `63297`)| Perimeter exit scenery (`Vault.FracturedArchive.js:54`) |
| Merit Scroll Scoreboard | `tfa_vault_scoreboard` (ID: `62775`)| Interacts with "Read" -> opens Records (`Vault.FracturedArchive.js:55`, `415-419`, `426`) |
| Guthixian Brazier | `tfa_brazier_guthixloot01_fire01` (ID: `62972`)| Vault lighting braziers (`Vault.FracturedArchive.js:56`) |

### 3.3 Animations & Clientscripts
| Name / Type | ID / Key | Citation |
|---|---|---|
| Chest Open Animation | `chest_guthixian02_open01` (ID: `15101`)| Sequence on chest open (`Vault.FracturedArchive.js:87`, `368`) |
| Inventory Init Clientscript | CS2 `149` (`interface_inv_init`) | Drives item grid layout and options (`Vault.FracturedArchive.js:48`, `117`) |

### 3.4 Interfaces, Components & Varbits
- **Chest Interface:** Interface `973` (`CHESTS` - ToA-style reward chest UI) (`Vault.FracturedArchive.js:11`, `115`).
- **Chest Inventory Container:** Container ID `1029` (`CHEST_INV`), `6` slots (`CHEST_SLOTS`) (`Vault.FracturedArchive.js:45-46`, `117`).
- **Item Interaction Mask:** `ITEM_EVENTS = (1 << 1) | (1 << 2) | (1 << 3) | (1 << 4) | (1 << 10)` (Take, Take-5, Take-10, Take-All, Examine) (`Vault.FracturedArchive.js:50`, `118`).
- **UI Button Components:**
  - `CHEST_ITEMS`: Container grid component (`Vault.FracturedArchive.js:116`, `400`)
  - `CHEST_BANK_ALL`: Bank all items button (`Vault.FracturedArchive.js:400`, `404`)
  - `CHEST_TAKE_ALL`: Take all items button (`Vault.FracturedArchive.js:400`, `405`)
  - `CHEST_DISCARD_ALL`: Discard confirmation button (`Vault.FracturedArchive.js:400`, `406`)
- **Varbits:**
  - `varbit.tfa_vault_own_chest`: Holds `slot + 1` (`1..8`), causing the player's personal chest multinpc to highlight (`Vault.FracturedArchive.js:9`, `73`).
  - `varbit.tfa_has_claimable_loot`: `1` if player has uncollected loot, `0` otherwise (`Vault.FracturedArchive.js:74`, `126`).
  - `varbit.tfa_vault_chest_{0..7}_state`: `1` when opened (`Vault.FracturedArchive.js:89`).
  - Persistent attribute: `tfa:unclaimed-held` (`HELD_ATTRIBUTE`) for overflow storage (`Vault.FracturedArchive.js:284`, `428`).

---

## 4. Loot Tables (`fractured-archive.json:loot`)

### 4.1 Unique Rolls (4% Base Chance)
If `Math.random() < 0.04`:
| Item Gameval Symbol | Display Name | Relative Weight (out of 100) |
|---|---|---|
| `rondache` (ID: `34719`)| Rondache | 30 |
| `zoryas_tome_uncharged` (ID: `34727`)| Zorya's tome (uncharged) | 22 |
| `tfa_zeal_reward` (ID: `34679`)| Horn of Bran | 22 |
| `ascension_crossbows` (ID: `34681`)| Ascension crossbows | 16 |
| `obligator_uncharged` (ID: `34717`)| Obligator (uncharged) | 10 |

### 4.2 Standard Rolls (3 Rolls if No Unique)
Each roll has a `1/51` chance (`bonusChance`) to multiply quantity by `5x` (`bonusFactor`):
| Item Gameval Symbol | Display Name | Min Qty | Max Qty | Weight (out of 145) |
|---|---|---|---|---|
| `battlestaff` | Battlestaff | 34 | 37 | 5 |
| `dragon_platelegs` | Dragon platelegs | 1 | 1 | 5 |
| `dragon_plateskirt` | Dragon plateskirt | 1 | 1 | 5 |
| `rune_kiteshield` | Rune kiteshield | 5 | 7 | 5 |
| `naturerune` | Nature rune | 301 | 385 | 5 |
| `astralrune` | Astral rune | 301 | 385 | 5 |
| `bloodrune` | Blood rune | 301 | 385 | 5 |
| `soulrune` | Soul rune | 301 | 380 | 5 |
| `earthrune` | Earth rune | 3,009 | 3,551 | 5 |
| `unidentified_harralander` | Grimy harralander | 60 | 66 | 3 |
| `unidentified_ranarr` | Grimy ranarr weed | 18 | 20 | 3 |
| `unidentified_toadflax` | Grimy toadflax | 24 | 28 | 3 |
| `snapdragon_seed` | Snapdragon seed | 3 | 4 | 3 |
| `kwuarm_seed` | Kwuarm seed | 7 | 8 | 3 |
| `snape_grass_seed` | Snape grass seed | 7 | 8 | 3 |
| `yew_seed` | Yew seed | 4 | 5 | 3 |
| `sapphire` | Sapphire | 24 | 27 | 5 |
| `emerald` | Emerald | 24 | 26 | 5 |
| `ruby` | Ruby | 23 | 27 | 5 |
| `diamond` | Diamond | 24 | 26 | 5 |
| `iron_ore` | Iron ore | 851 | 915 | 3 |
| `adamantite_ore` | Adamantite ore | 60 | 72 | 3 |
| `runite_ore` | Runite ore | 25 | 26 | 3 |
| `ascension_shards` (ID: `34669`)| Ascension shards | 75 | 82 | 22 |
| `xbows_bolt_tips_onyx` | Onyx bolt tips | 50 | 58 | 5 |
| `earth_orb` | Earth orb | 68 | 75 | 5 |
| `desiccated_page` | Desiccated page | 30 | 36 | 3 |
| `blankrune_high` | Pure essence | 1,404 | 1,632 | 3 |
| `mahogany_logs` | Mahogany logs | 140 | 152 | 3 |
| `dragon_arrowheads` | Dragon arrowheads | 350 | 369 | 3 |
| `raw_shark` | Raw shark | 80 | 91 | 3 |
| `wine_of_zamorak` | Wine of zamorak | 32 | 36 | 3 |

### 4.3 Tertiaries & Pet (Rolled Independently Per Chest)
| Item Gameval Symbol | Drop Rate |
|---|---|
| `CLUE_SCROLL_ELITE_` (ID: `12073`)| 1 / 12 |
| `archivists_folio_empty` (ID: `34722`)| 1 / 20 |
| `tfa_mote_air` (ID: `34675`)| 1 / 80 |
| `tfa_mote_water` (ID: `34673`)| 1 / 80 |
| `tfa_mote_earth` (ID: `34671`)| 1 / 80 |
| `tfa_mote_fire` (ID: `34677`)| 1 / 80 |
| `ocelluspet` (ID: `34646`)(Orion) | 1 / 750 |

---

## 5. Chest & Unclaimed Item Lifecycle

1. **Opening & Searching:**
   - Player clicks their personal chest (`Open`): plays `chest_guthixian02_open01` (ID: `15101`), transforms into open rift model, sets chest state varbit (`Vault.FracturedArchive.js:78-90`).
   - If player rolled a unique, their standard chest displays: *"Something special waits for you in the chest at the north end of the vault."* (`103-106`).
   - Searching open chest/rift opens Interface 973 (`111-119`).
2. **Collection Log:**
   - All rolled items are automatically registered to the player's collection log on chest search or auto-delivery (`Vault.FracturedArchive.js:112`, `264-277`).
   - Pet drop is routed to `pets:award` / `pets:owns` events (`234-252`).
3. **Leaving Vault & Persistence:**
   - Exiting via Rift (`Leave` or `Quick-leave`) or logging out in the vault executes `bankUnclaimed(player)` (`Vault.FracturedArchive.js:164-182`):
     - Attempts to deposit all remaining items into bank (`330-343`).
     - Any excess that cannot fit in bank is transferred to player's inventory (`344-355`).
     - Any remaining excess is serialized into persistent player attribute `tfa:unclaimed-held` (`HELD_ATTRIBUTE`), restored on next login via `deliverHeld` (`283-328`).

---

## 6. Unfinished / Stubbed Elements
1. **Aether Catalyst:** Omitted from the loot table in TSPS because no cache item existed for `"aether_catalyst"` (`fractured-archive.json:loot.$comment`).
