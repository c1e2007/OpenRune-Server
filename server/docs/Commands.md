# Fractured Archive: Developer Commands Specification

**Source File:** `server/plugins/minigames/tfa/Commands.FracturedArchive.js`  
**Status:** Complete

---

## 1. Overview & Purpose
`Commands.FracturedArchive.js` implements administrative and developer test commands for The Fractured Archive (`Commands.FracturedArchive.js:3-10`). All commands require `DEVELOPER` permissions (`PlayerRights.DEVELOPER`) (`Commands.FracturedArchive.js:146`).

---

## 2. Command Reference

| Command | Arguments | Purpose / Citation |
|---|---|---|
| `::tfa` | None | Teleports player to lobby arrival coordinate `[4127, 5508, 0]` (`Commands.FracturedArchive.js:11-15`, `147`). |
| `::tfaguardian` | None | Instant party creation and entry directly into Encounter 1 (Guardian room) (`Commands.FracturedArchive.js:17-28`, `148`). |
| `::tfaintro` | None | Resets miniquest progress (`tfa_miniquest` varbit = 0, attribute `NOT_STARTED`) to replay cutscene on next crawl (`Commands.FracturedArchive.js:30-36`, `149`). |
| `::tfacomplete` | None | Instantly completes current room encounter (`raid.room.complete()`) (`Commands.FracturedArchive.js:38-48`, `150`). |
| `::tfahp` | `<amount> [2]` | Sets target boss hitpoints. Handles Guardian flying shield vs grounded HP, Ocellus Phase 3 shared pool, and Smorks tower (with arg `2`) (`Commands.FracturedArchive.js:50-81`, `151`). |
| `::tfaroom` | `<KEY>` | Skips raid state and party directly to specified room (`HUB`, `BORK`, `EZEKIEL`, `DREADNOTH`, `XARTH`, `OCELLUS`, `VAULT`), auto-completing preceding rooms along east path (`Commands.FracturedArchive.js:84-125`, `152`). |
| `::tfafade` | `<0-255> [cycles]` | Tests client entity opacity rendering by fading current boss to target alpha value over N client cycles (default 30) (`Commands.FracturedArchive.js:127-143`, `153`). |

---

## 3. Room Skipping Logic (`skipTo`)

Valid room keys: `HUB` (0), `BORK` (0), `EZEKIEL` (0), `DREADNOTH` (1), `XARTH` (2), `OCELLUS` (3), `VAULT` (3) (`Commands.FracturedArchive.js:84`):
1. Starts challenge timers (`raid.challengeStarted()`).
2. Advances raid section to `ROOM_SECTIONS[key]`.
3. Fills historical branch path defaults: `raid.path[beaten] = "east"` for all preceding sections (`Commands.FracturedArchive.js:119`).
4. Sets Guardian stage to `COMPLETED` (`Commands.FracturedArchive.js:122`).
5. If target is `VAULT`, records `finishedTicks = raid.elapsed()` to enable full loot rolls (`Commands.FracturedArchive.js:123`).
6. Relocates all active party members to the requested room (`Commands.FracturedArchive.js:124`).

---

## 4. Unfinished / Stubbed Elements
None. All developer hooks, state skips, and health modifiers are fully implemented.
