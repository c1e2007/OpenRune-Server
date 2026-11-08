# Fractured Archive: Rewards Item Usability Specification

**Source File:** `server/plugins/minigames/tfa/Rewards.FracturedArchive.js`  
**Status:** Complete (with cutscene stand-in noted)

---

## 1. Overview & Purpose
`Rewards.FracturedArchive.js` defines the gameplay mechanics, requirements, and interactive options for the unique items obtained from the Fractured Archive raid:
1. **Horn of Bran:** Unlocks the high-tier Zeal chivalric prayer upon presentation at Camelot Castle.
2. **Archivist's Folio:** Reusable teleportation tablet leading directly to the Fractured Archive lobby, rechargeable via Ascension shards.

---

## 2. Horn of Bran & Zeal Prayer

### 2.1 Identifiers & Storage
| Name | Identifier / Key | Details / Citation |
|---|---|---|
| Horn of Bran Item | `ItemIdentifiers.HORN_OF_BRAN` (`"tfa_zeal_reward" (ID: `34679`)`) | Tradeable raid unique reward (`Rewards.FracturedArchive.js:6`, `50`) |
| Unlocked Varbit | Varbit ID `16578` (`prayer_zeal_unlocked`) | OSRS client varbit unlocking Zeal icon (`Rewards.FracturedArchive.js:19`, `37`) |
| Persistent Attribute | `prayer:zeal-unlocked` (`ZEAL_UNLOCKED_ATTRIBUTE`) | Player account persistence (`Rewards.FracturedArchive.js:16`, `155`) |
| Camelot Castle Area | `Boundary(2745, 2776, 3489, 3524, plane: 0)` | Triggers unlock upon entry (`Rewards.FracturedArchive.js:26`, `69`) |

### 2.2 Zeal Stat Requirements
Sourced from cache unlock table (DBRow `17168`) and `core.PrayerData.ZEAL` (`Rewards.FracturedArchive.js:8-9`, `78-82`):
- **Prayer Level:** `84`
- **Attack Level:** `75` (`ZEAL_ATTACK = 75`)
- **Strength Level:** `75` (`ZEAL_STRENGTH = 75`)
- **Defence Level:** `70` (`ZEAL_DEFENCE = 70`)
- **Validation:** If requirements are unmet, prayer activation is rejected with:
  *"You need 75 Attack, 75 Strength and 70 Defence to use Zeal."* (`Rewards.FracturedArchive.js:81`).

### 2.3 Interaction Flow
1. **Inspect Option (`inspectHorn`):**
   - *"You inspect the horn-like item..."*
   - *"You notice a small symbol, similar to the one you've seen the Knights of the Round Table wear."* (`Rewards.FracturedArchive.js:41-44`).
2. **Camelot Castle Entry (`enterCamelot`):**
   - Stepping across the castle boundary (`2745..2776, 3489..3524`) with the Horn of Bran in inventory:
   - Deletes 1 `HORN_OF_BRAN` from inventory (`Rewards.FracturedArchive.js:52`).
   - Sets attribute `prayer:zeal-unlocked = true` and updates varbit `16578` to `1` (`53-54`).
   - Displays message: *"You present the Horn of Bran to King Arthur. You have unlocked the Zeal prayer."* (`55`).

---

## 3. Archivist's Folio

### 3.1 Identifiers & Constants
| Name | Identifier / Key | Details / Citation |
|---|---|---|
| Charged Folio | `ItemIdentifiers.ARCHIVISTS_FOLIO` | Active charged teleport item (`Rewards.FracturedArchive.js:103`) |
| Inert Folio | `ItemIdentifiers.ARCHIVISTS_FOLIO_INERT_` | Uncharged item variant (`Rewards.FracturedArchive.js:103`) |
| Ascension Shards | `ItemIdentifiers.ASCENSION_SHARDS` | Currency item used for recharging (`Rewards.FracturedArchive.js:136`) |
| Item Meta Key | `fractured-archive:folio-charges` | Stores charge count on item instance (`Rewards.FracturedArchive.js:18`, `90`) |
| Charges Per Shard | `5` charges | `CHARGES_PER_SHARD = 5` (`Rewards.FracturedArchive.js:23`, `144`) |
| Wilderness Limit | Level `20` Wilderness | Teleport blocked above level 20 (`Rewards.FracturedArchive.js:24`, `124`) |
| Teleport Target | `x: 4127, y: 5508, z: 0` (`LOBBY`) | Fractured Archive Lobby entrance (`Rewards.FracturedArchive.js:27`, `123`) |

### 3.2 Interactions & Behaviors
1. **Check Option (`checkFolio`):**
   - If charges > 0: *"Your folio has {count} charge(s) left."* (`Rewards.FracturedArchive.js:114`).
   - If charges == 0: *"Your folio has no charges. It can be charged with ascension shards."* (`Rewards.FracturedArchive.js:115`).
2. **Read Option (`readFolio`):**
   - Verifies player is below Wilderness level 20 (`Rewards.FracturedArchive.js:124`).
   - Executes standard teleport to `[4127, 5508, 0]`.
   - Decrements charges by 1. If charges reach 0, item in slot transforms to `ARCHIVISTS_FOLIO_INERT_` (`103`, `128-130`).
3. **Charge Option (`chargeFolio` / `chargeWithShards`):**
   - Triggered via right-click `Charge` or using `Ascension shards` on either charged or inert folio (`Rewards.FracturedArchive.js:149-163`).
   - Consumes all ascension shards in player inventory.
   - Adds `shards * 5` charges to the folio and updates item to `ARCHIVISTS_FOLIO` (`143-145`).

---

## 4. Unfinished / Stubbed Elements
1. **King Arthur Cutscene:** The official OSRS game initiates an animated cutscene when entering Camelot Castle with the horn. In TSPS, this cutscene is not implemented and is substituted with an immediate chatbox message unlock (`Rewards.FracturedArchive.js:46`, `55`).
