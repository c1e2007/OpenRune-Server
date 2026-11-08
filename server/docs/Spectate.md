# Fractured Archive: Spectate Specification

**Source File:** `server/plugins/minigames/tfa/Spectate.FracturedArchive.js`  
**Status:** Complete

---

## 1. Overview & Purpose
`Spectate.FracturedArchive.js` implements the spectator system for the Fractured Archive (`Spectate.FracturedArchive.js:3-19`). Players in the lobby can observe ongoing raids in real-time from the perspective of an invisible entity with full camera following and HUD tracking by interacting with the lobby's Strategy board.

---

## 2. Requirements & Entry Conditions

1. **Location & State:**
   - Player must be within the Lobby spatial bounds (`Shared.inLobby`) (`Spectate.FracturedArchive.js:38`, `87`).
   - Player cannot already be in an active raid or watching a raid (`Spectate.FracturedArchive.js:38`).
2. **Item Restriction (`carriesAnything`):**
   - Spectators are **strictly prohibited** from carrying any items in their inventory or equipment slots (`Spectate.FracturedArchive.js:31-34`, `44-47`).
   - If any items are detected, the action is rejected with:
     *"Spectators cannot bring anything into the Archive. Please visit the bank to deposit your items."* (`Spectate.FracturedArchive.js:28`, `45`).

---

## 3. Identifiers & Objects

| Name | Type / Key | Details / Citation |
|---|---|---|
| Strategy Board | Object `63083` (`"Strategy board"`) | Lobby loc interacted with option `Spectate` (`Spectate.FracturedArchive.js:4`, `95`) |
| Spectator HUD | Interface `974` | Raid overlay interface showing party HP and room status (`RaidState.FracturedArchive.js:103`) |

---

## 4. Flow & Menu Operations

Interacting with the `Strategy board` opens a 3-way dialog menu:
*"Select an option"* (`Spectate.FracturedArchive.js:89`):
1. **Option 1: "Spectate a specific party." (`specific`)**
   - Displays client input prompt: *"Who would you like to spectate?"* (`Spectate.FracturedArchive.js:73`).
   - Validates target player:
     - If player is offline or privacy mode enabled: *"That player is offline, or has privacy mode enabled."* (`Spectate.FracturedArchive.js:26`, `62`).
     - If player is not in an active raid: *"{name} does not appear to be defending the Archive."* (`Spectate.FracturedArchive.js:25`, `67`).
     - Otherwise: calls `raid.addWatcher(player)` (`53`, `70`).
2. **Option 2: "Spectate a recent party." (`recent`)**
   - Searches all active raids where `raidStart >= 0` and `over === false`, sorted by most recently started (`Spectate.FracturedArchive.js:77-78`).
   - If no raids are active: *"There aren't any recent raids to spectate."* (`Spectate.FracturedArchive.js:27`, `80`).
   - Otherwise: attaches spectator to the most recent raid (`83`).
3. **Option 3: "Cancel."**
   - Closes dialogue.

---

## 5. Spectator Lifecycle & Camera Handling

- Spectator joins room via `raid.addWatcher(player)` (`RaidState.FracturedArchive.js:685-696`).
- Character is rendered invisible, collision disabled, and moved to current room staging tile.
- Spectator receives Interface 974 HUD. Clicking on a party member's health bar locks the spectator camera to follow that player.
- As the party transitions between rooms/encounters, the spectator automatically transitions with them (`RaidState.FracturedArchive.js:698-707`).
- If the raid finishes, wipes, or the spectator chooses "Leave", they are returned to `Shared.TILE.LOBBY` (`[4127, 5508, 0]`) and their view is reset (`RaidState.FracturedArchive.js:709-722`).

---

## 6. Unfinished / Stubbed Elements
None. All input prompt handlers, item equipment checks, and watcher attachment logic are fully wired.
