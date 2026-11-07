# Task: build a complete Tombs of Amascut (ToA) raid on our OpenRune server

You're working in **`C:\Users\cjeas\Desktop\OpenRune-Server`**, a Kotlin OSRS server (rsmod/OpenRune, revision 241). Build the whole ToA raid the same way we built the Fractured Archive raid:
- Take the mechanics from an open-source JavaScript port that was built from live captures.
- Rewrite them in Kotlin on our engine.
- Keep every captured number (timings, tiles, damage, hitpoints).

---

## 1. Where the mechanics come from

> **Port tsps's entire ToA raid. Don't redesign it.** The owner has chosen tsps's implementation as the correct reference.
> - Port every file in `server/plugins/minigames/toa/` faithfully into Kotlin: the same rooms, phases, timings, tiles, damage, hitpoints, invocations, points and loot.
> - Only change what our engine forces you to change (see sections 3 and 4).
> - Where tsps marks something as an estimate, keep its estimate.
> - tsps is BSD-2-Clause, so copying and adapting it is permitted. Keep its credit line in each ported file.

**Main source:** RSPSApp/tsps on GitHub (BSD-2-Clause, so reuse is allowed with credit).
- Code: `server/plugins/minigames/toa/*.js`, 24 files and about 13,400 lines:
  - Rooms: Akkha, Apmeken, BaBa, Crondis, Het, Kephri, Scabaras, Zebak, Wardens, WardensData.
  - Raid flow: Lobby, Nexus, Parties, Raid, RaidState, Invocations.
  - Support: Items, Loot, Rewards, Supplies, Summary, CombatAchievements, Shared, Commands.
- Entry point: `server/plugins/minigames/TombsOfAmascut.plugin.js`.
- Design notes: `server/docs/tombs-of-amascut.md`. Read the "Behaviour taken only from Near-Reality", "Simplifications" and "Checked against the Wiki" sections first.
- Raw file URL: `https://raw.githubusercontent.com/RSPSApp/tsps/main/server/<path>`

**Also read:**
- `content/raids/tombs-of-amascut/RESEARCH.md`: our own notes from live recordings, the LlemonDuck BSD-2 plugin data, rooms, scaling, invocations, points and loot.
- https://github.com/LlemonDuck/tombs-of-amascut (BSD-2) for scaling, invocations and points.

**Credit:** every ported file gets a KDoc line like *"Ported from RSPSApp/tsps (BSD-2-Clause), built from rsprox captures of live."*

## 2. What already exists

**Our ToA module** is `content/raids/tombs-of-amascut/`, about 1,300 lines:
- `ToaLayout.kt`: rooms copied from map squares into one large instance (Nexus is square 14160, Akkha 14676).
- `ToaRaids.kt`: InstanceManager sessions, start/join by leader name, leave.
- `ToaLobby.kt`, `ToaNexus.kt`, `ToaScaling.kt`.
- `akkha/`: Akkha on our **BossPluginScript/BossSpec framework** (`api/bosses`). It works but is only partial.
- `ToaModule.kt`: respawn hook back to the lobby.

**The pattern to copy** is the Fractured Archive raid in `content/minigames/fractured-archive/src/main/kotlin/org/rsmod/content/minigames/fracturedarchive/raid/`:

| File | What it shows |
|---|---|
| `TfaLayout.kt` | A large-region template copying whole map squares while keeping their layout (`RegionTemplate.createLarge`, up to 5x5 squares). Static↔instance conversion is one dx/dz offset. |
| `TfaRaids.kt` | The raid registry. Rooms tick every game tick through `worldQueues`; a raid's rooms are destroyed when its instance closes; an `onCreated` hook builds the first room **before** players enter. |
| `TfaRoom.kt` | The room base class: `later(ticks){}`, `spawn`/`despawn`, `placeLoc`/`replaceLoc`/`removeLoc`, `scaled(map)` per party size, `strike()` (styled hit with prayer pass-through), `damage()`, `damageNpc()`, `projectile()`, `projectileTo()`, `graphicAt()`, `sound(id)`, `start()`/`complete()`, auto-start, transporter, Navigator. |
| `GuardianRoom.kt`, `BorkRoom.kt`, `DreadnothRoom.kt` | Full JS boss rooms ported to Kotlin. **Read these before writing a ToA room.** |
| `TfaNexus.kt` | Doors between rooms, path choice, the hub room. |
| `TfaScript.kt` | Plugin wiring: loc/npc ops, the room factory `room(raid, key)`, `moveTo`, hit-modify hooks, AI suppression. |
| `FracturedArchiveModule.kt` | Safe-death hook (keep items) and respawn hook. |

**Recommendation:** make a `toa/raid/` package with a `ToaRoom` base and `ToaRaids` runtime copied from `TfaRoom`/`TfaRaids`. Port each tsps room into a Kotlin class. Rewrite Akkha in the same style (from tsps `Akkha.TombsOfAmascut.js`) rather than extending the BossSpec version.

## 3. Engine API cheat sheet (verified while porting the Fractured Archive)

- **NPCs:**
  - Create: `Npc("npc.name", coords)`, then `npcRepo.add(npc, Int.MAX_VALUE)` and `instanceManager.attachNpc(session.id, npc)`.
  - Remove: `npcRepo.del(npc, Int.MAX_VALUE)`, **only if `npc.isSlotAssigned`**. The instance deletes its attached NPCs when it closes, and deleting twice crashes the server.
  - Transform: `npc.transmog(type, Int.MAX_VALUE)` / `npc.resetTransmog()`. Look types up with `ServerCacheManager.getNpc("npc.x".asRSCM(RSCMType.NPC))`.
  - Animate: `npc.anim("seq.x")`, `npc.spotanim("spotanim.x", delay, height, slot)`, `npc.say(text)`.
  - Face: `npc.facePlayer(p)`, `npc.faceSquare(coords)`, `npc.resetFaceEntity()`.
  - Move: `npc.walk(coords)`, `PathingEntityCommon.exactMove(npc, start, end, delay1, delay2, dir, collision)` (dir 0..2047, 0 = south), `npc.telejump(collision, coords)`.
  - Hitpoints: `npc.hitpoints`, `npc.baseHitpointsLvl` (set both for custom HP).
  - Keep the room in control: call `npc.noneMode()` every tick, and register `onAiOpPlayer2(type){ npc.noneMode() }` and `onAiApPlayer2` for every scripted type.
- **Hits:**
  - `player.queueHit(npc, delay, HitType.X, damage, playerHitModifier, penetration = N)`. Penetration is the % that gets through a protection prayer (0.4 through means penetration 40).
  - **The delay must be at least 1.** A delay of 0 throws inside a world queue and took the whole server down.
  - NPC on NPC: `npc.queueHit(sourceNpc, 1, HitType.Typeless, dmg, npcHitModifier)`.
  - Changing player hits on an NPC: `onModifyNpcHit(type) { hit.damage = ... }`. This is keyed by the NPC's *visible* type, so register transmog forms too. To let the room decide a death, clamp a lethal hit to `hitpoints - 1` and run the room's death logic.
  - Prayer checks: `player.vars["varbit.prayer_protectfrommelee|missiles|magic"] > 0`.
  - Poison: `CombatEffects.poison(player, dmg)`.
- **Timing:** `worldQueues.add(ticks) { }`, ticks at least 1. Wrap every callback in `runCatching { }.onFailure { it.printStackTrace() }` so one bug can't stop the server.
- **Graphics and projectiles:**
  - `worldRepo.spotanimMap(SpotanimType(id), coords, height, delay)`.
  - `worldRepo.projAnim(ProjAnim(spotanim, startHeight, endHeight, startTime, endTime, angle, progress, sourceIndex = npc.slotId + 1, targetIndex = -(player.slotId + 1) or 0, startCoord, endCoord))`. Times are in client cycles (30 per tick).
  - `worldRepo.locAnim(loc, "seq.x")`.
- **Locs:** `locRepo.add(coords, "loc.x", Int.MAX_VALUE, LocAngle[n], LocShape.CentrepieceStraight)` and `locRepo.del(loc, Int.MAX_VALUE)`.
- **Sound and music by id:** `player.soundSynth(id)` and `player.client.write(MidiSongV2(id, 0, 0, 0, 0))`. Many new synth and midi ids have no names in our gamevals.
- **Boss bar:** inject `BossHpBarScript`, then `onOpen(player, npc)`, `onUpdate(player, npc, current, max)`, `onClose(player, npc)`.
- **Instances:**
  - `InstanceManager.create`/`join`/`leave`/`finalizeEntry`, with `withInstanceEnterTransition(InstanceEnterTransition()) { telejump(...) }`.
  - `resolveCoord(session, staticCoord)` gives the instance coord.
  - `InstanceArea.template(template, enterCoord = RegionLocal(...), exitCoord)`.
- **Dialogs (inside ProtectedAccess):** `menu(title, "A", "B")` returns a 0-based index; `stringDialog(title)`, `countDialog(title)`, `mes(text)`, `telejump(coords, TeleportType.Exempt)`, `delay(n)`, `anim("seq.x")`.
- **Script hooks:** `onOpLoc1/2("loc.x")`, `onOpNpc1/2("npc.x")`, `onPlayerLogin`, and `onWearposChange` (in `api.script.advanced`).
- **Death:** bind a `PlayerDeathHook` (keep items inside the raid) and a `PlayerRespawnHook` (lobby) with `addSetBinding` in a `PluginModule`.
- **Vars:** `private var Player.x by intVarBit("varbit.name")`.
- **Names:**
  - Everything is referred to by gameval name: `npc.`, `loc.`, `seq.`, `spotanim.`, `varbit.`.
  - Check that every name exists before using it. A dump of every gameval, one `<type> <name>=<id>` per line, is at `content/raids/tombs-of-amascut/gamevals-dump.txt`.
  - Our cache is rev 241 and has the 2026-10-20 content.

## 4. Known pitfalls (each of these has already crashed or broken something)

1. A hit delay of 0 crashes the server: use at least 1.
2. Code placed after `withInstanceEnterTransition` in a loc/door handler may never run, because the transition ends the script. Build rooms when the instance is created, not after entering.
3. Don't delete NPCs the instance already removed (check `isSlotAssigned`).
4. Hit-modify events are keyed by the visible (transmog) type.
5. A boss arena may be entered through a transporter loc whose ops ("Use"/"Quick-use") must start the fight. Look for these in each room's JS.
6. JS `Shared.damage(...)` calls with no delay become `damage(npc, player, amt)` with delay 1.

## 5. Build and deploy (8 GB machine: always use these flags)

```
cd C:/Users/cjeas/Desktop/OpenRune-Server
export JAVA_HOME="C:/Program Files/Eclipse Adoptium/jdk-21.0.9.10-hotspot"
F='--max-workers=1 -Dorg.gradle.jvmargs=-Xmx900m -Pkotlin.compiler.execution.strategy=in-process --console=plain -q'
```

| Step | Command |
|---|---|
| Compile one module | `./gradlew :content:raids:tombs-of-amascut:compileKotlin --no-configuration-cache $F` |
| Code-only deploy | `./gradlew :content:raids:tombs-of-amascut:jar --no-configuration-cache $F`, then copy the jar from `content/raids/tombs-of-amascut/build/libs/` into `server/app/build/install/app/lib/` and restart the server |
| Full staged build (server keeps running) | `./gradlew :server:app:stageDist --no-configuration-cache $F` (output in `server/app/build/staged/app`) |
| Cache rebuild | Server must be stopped: `JAVA_TOOL_OPTIONS=-Dopenrune.cs2.bundles=file:///C:/Users/cjeas/AppData/Roaming/openrune/cs2-local/ ./gradlew :or-cache:mergePluginGamevals :or-cache:buildCache --no-build-cache $F` |
| Run the server | `java -XX:AutoBoxCacheMax=65535 -Xms512m -Xmx4g -cp "server/app/build/install/app/lib/*" org.rsmod.server.app.GameServerKt` (log in `tools/control-panel/server.log`) |
| Stop the build daemon afterwards | `./gradlew --stop -q` |

- New modules need `--no-configuration-cache` or they aren't packaged.
- The cache only needs rebuilding when pack files change (interfaces, cs2, configs, maps). Kotlin-only changes need just the jar copy.
- The control panel `tools/control-panel/ControlPanel.ps1` has "Build (server stays up)" and "Apply update" buttons.

## 6. Rules from the owner (follow them)

- **Don't shut down or restart the server without asking.** Stage the build, then say "it's ready, time to update the server?"
- Don't add furniture or decorative props anywhere unless asked.
- Don't commit or push unless asked.
- Never automate input or build detection evasion.
- Test in game when possible. The RSProx client runs the OpenRune dev-tools MCP at http://127.0.0.1:7780/mcp. Use it to look, not to change things the owner didn't ask for.
- Keep the code style of the surrounding Kotlin: KDoc on classes explaining the mechanic and its source, named constants, no magic numbers.

## 7. Suggested order

1. **Runtime.** Make a `ToaRoom`/`ToaRaids` runtime like `TfaRoom`/`TfaRaids`, and a layout covering every ToA room square (find them in tsps `RaidState`/`Shared` and RESEARCH.md "Rooms").
2. **Lobby, parties, invocations and raid level, then the Nexus.** Port `Lobby`, `Parties`, `Invocations` and `Nexus`, and wire the four path entrances.
3. **Bosses, one at a time.** Build, deploy and test after each:
   1. Akkha (rewrite from tsps)
   2. Ba-Ba
   3. Kephri
   4. Zebak
4. **Puzzle rooms:** Het, Apmeken, Crondis, Scabaras.
5. **Wardens** (`Wardens` + `WardensData`, the largest).
6. **The rest:** Supplies, Loot, Rewards, Summary, CombatAchievements, Items.
7. **Docs.** Update `RESEARCH.md` and add a short `content/raids/tombs-of-amascut/README.md` listing what's done, what's an estimate, and how to test (`::` commands).
