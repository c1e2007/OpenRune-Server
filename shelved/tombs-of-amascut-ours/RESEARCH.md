# Tombs of Amascut — research notes

Collected 2026-10-17/18 for rebuilding ToA on OpenRune (rev 241). No code uses these yet except
where noted under "Already applied".

## Sources

| Source | Where | What it gives |
|---|---|---|
| Live fight recordings (fight recorder plugin) | `C:\Users\cjeas\.runelite\bde-fightrec\fight-20261017-*.jsonl` | Tick-by-tick NPC anims, gfx, projectiles, hits, spawns, forms, positions (party raid, raid level unknown) |
| Live Data Recorder uploads | Google Sheet "RuneLite Data Log" (id `1W6MnGv6FwUQF2cKemau148YHNA_9Xq-FVS5FkuiV5n0`) | Same kinds of data per tab, with template coords (`tx`, `ty`, `tplane`, `region`) |
| ToA Extended plugin source | https://github.com/Blunkie/runelite-toaextended (BSD-2-Clause, last updated 2023-06) | IDs, timings and HP breakpoints per boss/puzzle. Facts are free to use; keep its notice if code is copied. |
| Map/cache dumps | `ToaMapDumpTest` in this module | Room squares, loc positions, loc/npc ops |

Recording files by fight: Zebak `150728, 150813, 153917, 154100, 162436, 165857`; Kephri `170427,
170553, 170751`; Akkha `171105, 171142, 171253, 171352, 171518, 171617`; Wardens `172848`.

## Rooms (static map squares)

Lobby 13454 (static, not instanced) · Nexus 14160 · Het puzzle 14674 · Akkha 14676 · Scabaras 14162 ·
Kephri 14164 · Apmeken 15186 · Ba-Ba 15188 · Crondis 15698 · Zebak 15700 · Wardens P1/P2 15184 · P3 15696 ·
Vault 14672.

Akkha arena is on **level 1**. Recorded: arrival (3689, 5408, 1); Akkha starts at SW (3679, 5406);
shadows at SW tiles (3674,5401) (3685,5401) (3674,5412) (3685,5412); quadrant split x=3681, z=5408;
arena roughly x 3670–3691, z 5397–5418. Elements: fire NW, shadow NE, lightning SE, ice SW.

## Akkha (tick-by-tick from the six recordings, 2026-10-22)

Recordings `fight-20261017-171105 … 171617` (party of 6, ~520 of the fight's 640 ticks, 96% → dead).
Instance coords map to static by subtracting (7040, 6400); static coords are used below.

**Arena.** Level 1, x 3670–3691, z 5398–5418. Quadrant split x=3681, z=5408. Shadow corners (SW tile of
the 3×3 shadow): SW (3674,5401), SE (3685,5401), NW (3674,5412), NE (3685,5412). Hourglass npcs
(11805, size 2) at (3671,5398), (3689,5398), (3671,5416), (3689,5416).

**Forms and attacks.** 11790 melee (overhead 0) → 11791 ranged (1) → 11792 magic (2) → 11790 …
- Attacks every **6 ticks**; the attack anim plays for 3 ticks (melee 9770, ranged 9772, magic 9774).
- **Ranged and magic hit every player in the room**: one projectile per player (ranged travel 2255,
  magic travel 2253 with impact gfx 2254 on each player), landing after 1–3 ticks by distance.
- Melee (9770) hits only the current target.
- With the right protection prayer hits are 0–3. Unprotected hits seen: ranged 37, melee 34–39.
- He walks after his target (moves a tile every few ticks); he is not stationary.

**Specials.** After **5 attacks** the 6th action is a special, and the form (and overhead) moves to the
next style on that same tick. Each special plays its anim for 3 ticks; the message comes on the 3rd tick.
Order seen: Memory Blast, Trailing Orbs, Memory Blast, Detonate, ?, Trailing Orbs, Detonate, … (no
repeats in a row).
- **Memory Blast** — anim 9777, "Sections of the room start to glow...", then teleport out (9784) on the
  4th tick and he is gone (despawned) while quadrants glow and burst. Players in the wrong quadrant took
  27–32 about 15 ticks after the cast. He reappears (9785) at a new spot ~25–30 ticks after the cast.
- **Trailing Orbs** — anim 9778, gfx 3288 on players, "Magical orbs begin to materialise behind you!",
  he keeps attacking normally, and 20 ticks later "The magical orbs stop materialising." (green).
- **Detonate** — anim 9776, "You have been marked for detonation!" to the marked player. About 6 ticks
  later players standing next to the marked one take ~44. Party-only in effect.

**Shadows.** At 80/60/40/20% Akkha's HP stops at the threshold and he is immune.
- All four shadows (11797, spawn anim 9790) appear at the corners: first time "Shadows appear
  throughout the room!", later "The shadows in the room are restored!" (old ones despawn first).
- Killing **one** shadow (death anim 9792) makes Akkha damageable again; the others stay.
- Each corner's hourglass (11805) shows a timer bar 0→100, rising 2 per tick but pausing on ticks the
  party damages Akkha. At 100 the living shadows slam (9777 for 3 ticks), players in those quadrants
  take ~30 (7 and 34 seen), and the timers reset to 0. A killed shadow's hourglass despawns.
- "Akkha is currently immune to your attacks, but his shadows are still disrupted." is shown when
  attacking him while he is immune.
- Shadow base HP 70 (scaled, see HP scaling below).

**Final stand.** When Akkha's main HP reaches 0:
1. Form 11793 with anim 9779, "Akkha makes his final stand!"; remaining shadows die (9792).
2. Next tick form 11794 with a fresh bar at **20% of max HP**, then teleport out (9784).
3. He appears (9785) as 11795 in one corner; three enrage shadows (11798, also 9785) fill the others.
   Overhead 6 (protect from magic and missiles): only melee damages him. He does not attack.
4. **Unstable orbs** (11804): waves of 4–7 every ~3 ticks spawn on random **edge tiles** of the arena and
   travel 1 tile per tick in a straight line (straight or diagonal) across it, lasting until they leave
   (12–23 ticks). Touching one hits for up to 25 (16–25 seen).
5. Every ~4–5% of his max HP lost he swaps corners with a random shadow: both play 9784, then appear
   swapped with 9785 (swaps at 16, 11, 7 and 2%).
6. Death: 9792 on him and the shadows, then "Challenge complete: Akkha. Duration: m:ss".

## Zebak

- HP breakpoints 85/70/55/40%.
- Projectiles: venom 2194 (splash 1555), rock 2172, jug 2173, magic rock 2176 (enraged 2177), range
  rock 2178 (enraged 2179), magic attack 2181, range attack 2187.
- Blood magic graphics object 377, lasts 4 ticks.
- Also seen in recordings, not named by the plugin: projectiles 2193, 2188, 2189, 2190 (likely Zebak
  effects — check).
- Zebak anims recorded: 9624 (main), 9630, 9628, 9634, 9620.
- Room NPCs recorded: Wave, Crocodile, Jug, Blood cloud, "Zebak's ...".

## Ba-Ba

- HP breakpoints 66/33%.
- Falling boulder gfx 2250/2251, 7 ticks. Shockwave small 1447, large 1448.
- Projectiles: boulder 2245, baboon attack 2243, sarcophagus attack 2246. Rock throw anim 9744.

## Kephri

- Anims: fireball 9577, special 9578, inactive 9579, scarab swarm death 9607.
- Projectiles: agile scarab 2152, pre-fireball 1481, fireball 2266, bomber scarab 2147. Dung spotanim 2146.
- Attack count starts at 3, max 5. Egg timer 15 ticks.

## Wardens

- P2 projectiles: arcane scimitar 2204, white arrow 2206, blue spell 2208, red skull 2224, white skull
  2241, black skull 2210, lightning 2225, core 2240. Special projectile 5 ticks. Lightning tile gfx 1447,
  2197, 2198. Standing-up anim 9672. Down anim 9670.
- P3 HP breakpoints 80/60/40/20/5%. Red lightning gfx 1446 (4 ticks). Energy siphon 2226 (charge 2227),
  base 7 ticks. Tile debris 2228. Replays: Zebak rocks/attacks (above), Akkha range 9772 / magic 9774 /
  switch 9777, Ba-Ba boulders (7 ticks), Kephri fireball 1481 → 2266.

## Puzzle rooms

- **Het:** beam fires every 9 ticks; orb despawn gfx 379; seal HP 119 solo; vulnerable 15 ticks after
  a beam hit; messages "Challenge started: Path of Het." / "Challenge complete: Path of Het.".
- **Apmeken:** volatile baboon anim 9756; messages for roof supports and fumes (sense / fix / fail).
- **Scabaras:** obelisk 11698 inactive / 11699 active, falling rocks gfx 317; sequence puzzle objects
  45340/45341/45342, reset gfx 302; light puzzle objects 45344/45384; matching and addition puzzles —
  the addition puzzle's full answer table is in the plugin's `ScabarasAdditionPuzzle.java`.

## Raid-wide

- Points: base 5,000; max 20,000 per room; max total 64,000 + base.
- Unique chance: base rate 10,500, raid level modifier 20, reduction above level 400 at 1/3, cap at
  raid level 550, max rate 55.
- Path level widget children: Kephri 49, Akkha 51, Ba-Ba 53, Zebak 55.
- Messages: "You enter the Tombs of Amascut", "Challenge complete", "Your party failed to complete".
- Lobby party board is interface 774 (refreshes by closing/opening).

## Known gaps

HP and damage per raid level and team size (all recordings were party raids), jug rolling rules,
wave pushback rules, Crondis water tiles.


## From LlemonDuck/tombs-of-amascut (BSD-2-Clause, read 2026-10-22)

Facts only, no code copied. Source: https://github.com/LlemonDuck/tombs-of-amascut

### NPC HP scaling (from `AkkhaShadowHealth`, same rule as the game uses for raid NPCs)

Start from the base HP (Akkha's shadow is 70), then apply each step with integer maths:
1. Raid level: `hp += hp * (4 * raidLevel / 10) / 100` (+0.4% per raid level).
2. Path level (if > 0): `hp += hp * (3 + 5 * pathLevel) / 100` (first level +8%, then +5% each).
3. Party size (if ≥ 2): factor 9 for 2 players, 18 for 3, then +6 per extra player; `hp += hp * factor / 10`
   (so +90%, +180%, +240%, ...).
4. Rounding: above 100 HP, round to the nearest 5; above 300 HP, to the nearest 10.

Raid level comes from varbit `TOA_CLIENT_RAID_LEVEL`. Ba-Ba's sarcophagi have health scale 30.

### Invocations and raid levels

Try Again 5 · Persistence 10 · Softcore Run 15 · Hardcore Run 25 · Walk for It 10 · Jog for It 15 ·
Run for It 20 · Sprint for It 25 · Need Some Help 15 · Need Less Help 25 · No Help Needed 40 ·
Walk the Path 50 · Pathseeker 15 · Pathfinder 40 · Pathmaster 50 · Quiet Prayers 20 · Deadly Prayers 20 ·
On a Diet 15 · Dehydration 30 · Overly Draining 15 · Lively Larvae 5 · More Overlords 15 ·
Blowing Mud 10 · Medic! 15 · Aerial Assault 10 · Not Just a Head 15 · Arterial Spray 10 ·
Blood Thinners 5 · Upset Stomach 15 · Double Trouble 20 · Keep Back 10 · Stay Vigilant 15 ·
Feeling Special? 20 · Mind the Gap! 10 · Gotta Have Faith 10 · Jungle Japes 5 · Shaking Things Up 10 ·
Boulderdash 10 · Ancient Haste 10 · Acceleration 10 · Penetration 10 · Overclocked 10 ·
Overclocked 2 10 · Insanity 50. The invocation board widget child for entry *n* is `n * 3`.

### Rooms (regions agree with the list above)

Nexus 14160 · Crondis 15698 · Zebak 15700 · Scabaras 14162 · Kephri 14164 · Apmeken 15186 · Ba-Ba 15188 ·
Het 14674 · Akkha 14676 · Wardens 15184 + 15696 · Tomb 14672.

### Points

- Base 5,000. Per-room cap 20,000 (Zebak 10,000, Wardens 60,000). Total cap 64,000.
- Damage points = damage × factor. Factors: Ba-Ba (all forms) 2.0, Zebak 1.5, Kephri guardians 0.5,
  Kephri shield scarab 1.0, Apmeken baboons 1.2, Het vulnerable seal 2.5, Warden obelisks 1.5,
  P2 Wardens 2.0 (only while not downed, max 3 downs), P3 Wardens 2.5. Ba-Ba boulders, Warden cores
  and non-combat Warden forms 0. Everything else 1.0.
- Puzzle completion bonuses: Scabaras +300, Apmeken +450, Crondis +400 (+300 to non-party pool each),
  Het +300 non-party. MVP item pickups give +300 × team size.
- Dying costs `max(20% of points, 1,000)`.

### Loot chances

- Unique: raid level capped at 550; above 310 it counts 1/3, above 430 1/2 of that.
  Chance % = `points / (10,500 − 20 × level)`, capped at 55%.
- Pet: above level 400 counts 1/3. Chance % = `points / (350,000 − 700 × level)`.
