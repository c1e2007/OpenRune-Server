# FracturedArchive.plugin.js Spec

## Purpose
Root plugin registration entry point for **The Fractured Archive (Raids 4)**. Marks the content as members-only and registers all 18 lifecycle and room units in `./tfa/`.

- **Source File**: `server/plugins/minigames/FracturedArchive.plugin.js` (lines 1–32)
- **Plugin Name**: `"FracturedArchive"` (`FracturedArchive.plugin.js:10`)
- **Members Status**: `true` (`FracturedArchive.plugin.js:11`)

---

## Registration Sequence & Unit Invocations
When `register(api)` is called (`FracturedArchive.plugin.js:12`), it executes the module registration functions for the following sub-units in strict sequential order:

1. `Entry.FracturedArchive` (`FracturedArchive.plugin.js:13`)
2. `Lobby.FracturedArchive` (`FracturedArchive.plugin.js:14`)
3. `Gathering.FracturedArchive` (`FracturedArchive.plugin.js:15`)
4. `Grouping.FracturedArchive` (`FracturedArchive.plugin.js:16`)
5. `Records.FracturedArchive` (`FracturedArchive.plugin.js:17`)
6. `Raid.FracturedArchive` (`FracturedArchive.plugin.js:18`)
7. `Guardian.FracturedArchive` (`FracturedArchive.plugin.js:19`)
8. `Hub.FracturedArchive` (`FracturedArchive.plugin.js:20`)
9. `Bork.FracturedArchive` (`FracturedArchive.plugin.js:21`)
10. `Ezekiel.FracturedArchive` (`FracturedArchive.plugin.js:22`)
11. `Dreadnoth.FracturedArchive` (`FracturedArchive.plugin.js:23`)
12. `Quartermaster.FracturedArchive` (`FracturedArchive.plugin.js:24`)
13. `Xarth.FracturedArchive` (`FracturedArchive.plugin.js:25`)
14. `Ocellus.FracturedArchive` (`FracturedArchive.plugin.js:26`)
15. `Vault.FracturedArchive` (`FracturedArchive.plugin.js:27`)
16. `Spectate.FracturedArchive` (`FracturedArchive.plugin.js:28`)
17. `Commands.FracturedArchive` (`FracturedArchive.plugin.js:29`)
18. `Rewards.FracturedArchive` (`FracturedArchive.plugin.js:30`)

*(Note: `Shared.FracturedArchive`, `Parties.FracturedArchive`, and `RaidState.FracturedArchive` are support libraries required directly by the above sub-units rather than registered as standalone event hooks).*

---

## State & Data
- **NPCs, Objects, Items, Animations, GFX, Projectiles**: None declared directly in this root file; delegated entirely to `./tfa/` modules.
- **Tick Timings / Delays**: None.
- **Completeness**: **Complete** (Full orchestration loader).
