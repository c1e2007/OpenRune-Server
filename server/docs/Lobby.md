# Lobby.FracturedArchive.js Spec

## Purpose
Manages the Fractured Archive Lobby Area (`Region 16470`), lifecycle hooks for entering and exiting the lobby, automatic display/closure of the lobby party overlay interface (`tfa_lobby`, ID 975), party departure triggers upon leaving, and dynamic dialogue pronoun resolution for General Montoya.

- **Source File**: `server/plugins/minigames/tfa/Lobby.FracturedArchive.js` (lines 1–65)

---

## Area Definition & Boundaries
- **Area Name**: `"The Fractured Archive lobby"` (`Lobby.FracturedArchive.js:25`)
- **Boundary**: `[Shared.LOBBY.minX, Shared.LOBBY.maxX, Shared.LOBBY.minY, Shared.LOBBY.maxY, Shared.LOBBY.z]` = `[4096..4159, 5504..5567, plane 0]` (`Lobby.FracturedArchive.js:36`, `Shared.FracturedArchive.js:198`)

---

## Entry and Exit Conditions

### Entering Lobby (`enterLobby`, `Lobby.FracturedArchive.js:39-43`)
- Triggered on `postEnter` into the Lobby Area boundary (`Lobby.FracturedArchive.js:28-29`).
- Check: Ignored if the player is actively in an active raid instance room (`Lobby.FracturedArchive.js:40`).
- Interface Action: Sends sub-interface `tfa_lobby` (ID 975) to `OVERLAY_HUD` component (`Lobby.FracturedArchive.js:41`, `Shared.FracturedArchive.js:127, 148`).
- Party Sync: Calls `Grouping.refreshOverlay(player)` to update member names and party status (`Lobby.FracturedArchive.js:42`).

### Leaving Lobby (`leaveLobby`, `Lobby.FracturedArchive.js:46-50`)
- Triggered on `postLeave` from the Lobby Area (`Lobby.FracturedArchive.js:32-33`).
- Check: Ignored if entering the raid proper (`Raid.raidOf(player)` is present) (`Lobby.FracturedArchive.js:47`).
- Interface Action: Closes sub-interface on `OVERLAY_HUD` (unless logging out) (`Lobby.FracturedArchive.js:48`).
- Party Action: Calls `Grouping.leaveLobby(player)` which removes player from any active party or pending applicant queue (`Lobby.FracturedArchive.js:49`).

---

## Dialogue Hooks
- **Target NPC**: `"General Montoya"` (`Lobby.FracturedArchive.js:17`)
- **Placeholder**: `"[his/her]"` (`Lobby.FracturedArchive.js:18`)
- **Hook**: `npc-dialogue:line` event (`Lobby.FracturedArchive.js:53-57, 62`)
- Replaces `[his/her]` with `"his"` if player is male (`isMale() !== false`), or `"her"` if female (`Lobby.FracturedArchive.js:55-56`).

---

## Completeness
**Complete**: Full lobby area lifecycle, overlay rendering, party departure, and pronoun substitution logic implemented.
