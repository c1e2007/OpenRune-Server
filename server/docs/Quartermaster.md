# Fractured Archive: Quartermaster Specification

**Source File:** `server/plugins/minigames/tfa/Quartermaster.FracturedArchive.js`  
**Status:** Complete

---

## 1. Overview & Purpose
The Quartermaster manages the mid-raid resupply shop located in the Nexus Hub on Visit 2 (following the defeat of the second boss) (`Quartermaster.FracturedArchive.js:3-14`). Players earn non-item currency ("Supply Credits") by completing encounter chambers and exchange them for combat supplies, potions, and food via the engine's omnishop system.

---

## 2. Identifiers

### 2.1 NPCs
| Identifier Symbol / Name | Cache ID / Row | Usage / Citation |
|---|---|---|
| `Quartermaster` | `16761` (`"tfa_midraid_supplies_npc" (ID: `16761`)`) | Hub resupply merchant (`Quartermaster.FracturedArchive.js:4`, `67`) |

### 2.2 Shops & Omnishop Rows
| Name | DBRow / Key | Notes / Citation |
|---|---|---|
| Standard Supplies Shop | `tfa_midraid_supplies_shop` | Opened if `raid.deathCount === 0` (`Quartermaster.FracturedArchive.js:19`, `44`) |
| Failure Supplies Shop | `tfa_midraid_supplies_shop_failure` | Opened if `raid.deathCount > 0` (includes Leftovers) (`Quartermaster.FracturedArchive.js:20`, `44`) |
| Currency Identifier | `omnishop_currency_tfa_supply_points` | Points-based virtual currency (`Quartermaster.FracturedArchive.js:21`, `55`) |

### 2.3 Varbits & Attributes
| Key | Type / ID | Details / Citation |
|---|---|---|
| `varbit.tfa_supply_points` | ID `16381` | 7-bit varbit holding current player credit balance (range `0..127`) (`Quartermaster.FracturedArchive.js:6`, `24`, `33`) |
| `fractured-archive:supply-credits` | Player Attribute | Session storage for supply credit count (`Quartermaster.FracturedArchive.js:22`, `26-34`) |

---

## 3. Stock & Pricing (Cache Omnishop Table)

From cache definitions (`Quartermaster.FracturedArchive.js:8-11`):
| Item Name | Price (Supply Credits) | Purchase Options |
|---|---|---|
| Saradomin brew (4) | 3 | 1, 2, 3, 5 |
| Super restore (4) | 3 | 1, 2, 3, 5 |
| Prayer potion (4) | 2 | 1, 2, 3, 5 |
| Manta ray | 2 | 1, 2, 3, 5 |
| Halibut | 2 | 1, 2, 3, 5 |
| Ranging potion (2) | 2 | 1, 2, 3, 5 |
| Super combat potion (2) | 2 | 1, 2, 3, 5 |
| Giant krill | 1 | 1, 2, 3, 5 |
| Prayer potion (2) | 1 | 1, 2, 3, 5 |
| Alliance log | 0 (Free) | 1, 2, 3, 5 |
| Leftovers | Variable | Only present in `tfa_midraid_supplies_shop_failure` |

---

## 4. Mechanics & Logic

1. **Earning Credits:**
   - Players earn `10` Supply Credits per completed room (`CREDITS_PER_CHALLENGE = 10`) (`Quartermaster.FracturedArchive.js:23`, `38`).
   - HUB and VAULT rooms are excluded from awarding credits (`Quartermaster.FracturedArchive.js:37`).
   - Capped at `127` credits (`MAX_CREDITS = 127`) (`Quartermaster.FracturedArchive.js:24`, `31`).
2. **Shop Selection:**
   - Interacting with option `Resupply` checks party death count:
     - `raid.deathCount > 0` opens `tfa_midraid_supplies_shop_failure` (`Quartermaster.FracturedArchive.js:44`).
     - `raid.deathCount === 0` opens `tfa_midraid_supplies_shop` (`Quartermaster.FracturedArchive.js:44`).
3. **Dialogue (`Talk-to`):**
   - Displays mesbox: *"The Quartermaster trades supplies for the Supply Credits your party has earned in the Archive."* (`Quartermaster.FracturedArchive.js:50`).
4. **Credit Persistence & Reset:**
   - Supply credits are strictly ephemeral to the current raid instance.
   - Credits reset to `0` upon leaving the raid (`fractured-archive:left` event) and on player login (`Quartermaster.FracturedArchive.js:61-63`, `70-71`).

---

## 5. Unfinished / Stubbed Code
None. Mechanics, omnishop bindings, and currency listeners are fully wired.
