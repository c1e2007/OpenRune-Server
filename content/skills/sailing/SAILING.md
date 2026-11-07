# Sailing: boats and boat building

Boat sailing for all three hulls (raft, skiff, sloop) and boat building, rebuilt from the cache's
own Sailing tables and checked against RSProx recordings of live (`.data/sailing-recordings`).

## Testing it (moderator account)

| Command | What it does |
|---|---|
| `::boat raft` / `::boat skiff` / `::boat sloop` | Launches that boat on the nearest open water (within 15 tiles). Moderators who don't own one get one built for free. |
| `::unboat` | Leaves the boat for the nearest land. |
| `::shipyard` | Teleports to the shipyard (schematics board, workbenches, tool crates, gangplank). |
| `::boatbuild` | Opens the building menu anywhere. |

Good place to start: Port Sarim docks (the gangplank is at 3051, 3193; sea to the east).

**Sailing a boat:**
1. Board it from a port's gangplank (Board / Board-previous) or with `::boat`.
2. Click the helm: **Navigate**. You are locked to the helm, and clicking the sea now steers.
3. Set the sails, either from the mast/sail ("Set sails" option) or from the Sailing side panel
   (opens in the combat tab): the first sail button sets or lowers them, the second trims them to
   half speed.
4. Click the sea to steer. The boat turns 22.5 degrees a tick towards where you clicked.
5. Click the helm again to step away. The sails come down and the boat coasts to a stop.
6. Dock: sail within 12 tiles of a port's gangplank with the sails down and click the gangplank.
   The boat is moored at that port, and boarding from there brings it back.

**Building:**
- At the shipyard's schematics board or a workbench, any port shipwright (Talk-to or option 3),
  or `::boatbuild`:
  - Build a new boat: raft (Sailing 1), skiff (15) or sloop (50).
  - Upgrade a boat's parts: hull, keel, mast and sails, sail pattern, helm and trim, every option
    the cache has (7 woods/metals each, 8 sail colours, 11 decorative trims).
  - View or scrap your boats (up to 5).
- Normal players need a hammer and saw (crates at the shipyard), the Sailing and Construction
  levels from the part's row, and its materials.
- **Moderators and admins need nothing: no materials, tools or levels.**

## How it matches live

| Behaviour | Source |
|---|---|
| Deck = the hull's template zone on the static map (one per wood, x 3840 + 8 per hull option). Keel, trim, mast, sail cloth and helm locs added at their row positions. | Part rows; verified against the raft/skiff/sloop recordings tile for tile. |
| Stats: hp, base speed, speed cap, acceleration and boost duration are the sum of the fitted parts' stats rows. | Raft sums to exactly live's 20 / 192 / 320 / 64 / 20. |
| Navigate: `sailing_boat_facility_lockedin=3`, interaction modes (root world tile mode 2 = heading clicks), helm and player helm animations. Release: interaction reset, camera back on the player, sails lowered. | Raft recording, ticks 109-142 |
| Move modes: 0 sails down, 1 trimmed (half), 2 full, 4 at the helm idle. Sail transitions (`down_to_full`, `full_to_half`, `half_to_down`, plus `_offset` versions on the sail cloth). | Raft and skiff recordings |
| Side panel: `sailing_sidepanel` in the combat tab; sail buttons are facilities click layer subs 0 (main), 1 (slow), 2 (speed). | Skiff recording; `sailing_sidepanel_facility_sails` row |
| Gusts: "You feel a gust of wind." carries the boat at its speed cap for its boost duration; then "The wind dies down and your sails with it." | Skiff recording, ticks 253-280 |
| Boats saved in `sailing_boat_<1-5>_*` varbits (owned, type, port, keel, hull, sail, sail_pattern, steering, trim); part varbits hold option + 1. | Shipyard recording |

## Not done yet (later parts of the skill)

- Facilities on hotspots (cargo hold, salvaging hooks, cannons and so on), crew, charting,
  salvaging, port tasks, sailing combat, boat health and damage, and Sailing XP.
- The live customisation interface (`sailing_customisation`) and boat selection interface: menus
  are used instead.
- The speed button (wind motes) only gives a message.
- Canvas and cotton sails still show the linen sail cloth; the cloth loc per sail material comes
  from rows the cache tables don't link directly.
- Boarding a friend's boat.

## Files

- `BoatType.kt`: the three hulls (world entity types 1-3, deck templates, animation names, live
  base stats).
- `SailingRows.kt`: reads the cache's boat tables raw. The generated
  `org.rsmod.api.table.sailing` classes crash on this cache's hull rows.
- `BoatConfig.kt`: an owned boat's parts, saved in the slot varbits.
- `Boats.kt`: spawning, helm, sails, steering, movement and gusts.
- `SailingScript.kt`: gangplanks, helm/sail loc ops, side panel, `::boat` and `::unboat`.
- `Shipyard.kt`: building and upgrading.
- `api/net/.../OpLocHandler.kt` + `PlayerOpRemoteLocEvent`: lets you click a dock's gangplank from
  the deck. The deck is in another world, so the click is passed to Sailing instead of being
  walked to.
- `api/game-process/.../PlayerZoneUpdateProcessor.kt` + `PathingEntity.lastVisibleZone`: an engine
  fix. The zone visibility and the player's zone registration shared one field. On a deck those
  differ, so from the second tick aboard the player was re-registered and disconnected.
- Tests: `src/integration/.../BoatSailingTest.kt` (launch, sail, steer, trim, stop and dock for
  every hull; varbit save and load; boarding at Port Sarim's gangplank). All pass
  (`gradlew :content:skills:sailing:integration`). `src/test/.../SailingCacheDumpTest.kt` holds the dev dumps
  (env-gated).
