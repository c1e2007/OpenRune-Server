# Home city plan

The server's home: an island city out at sea, built around the Vestibule (the Sanctum raid lobby,
opened up so you walk straight through it). Built by `CityDesigner` into map squares 20..25 x 20..25
(world ~1280-1663 on both axes); spawn, respawn and home teleport land on the portal plaza.

## What other servers do, and where they fall short

Nearly every OSRS private server home is Edgeville or Varrock (or a recoloured copy of one), with
the same kit dropped in:

- bank booths, a teleport wizard or portal with a menu, rows of shop NPCs standing in the open
- a rejuvenation pool, an altar that switches spellbooks
- thieving stalls, a few rocks, a few trees, an anvil and furnace, all in a cramped square
- donator zone, vote booth, slayer master, a "Wise Old Man" with a guide
- a starter area and hiscore/leaderboard statues

What players actually say they want from a hub: a place that *feels alive* (people standing about,
trading, chatting), a working trading spot, clear guidance for new players, and somewhere to go next.
The common complaint is the same as yours: a flat, cramped square of NPCs and stalls that looks like
2012.

The game's own best city, Prifddinas, does the opposite: one landmark at the centre (the Tower of
Voices), eight districts round it each with its own job (the miners' district has the furnace, mine
and mining shop; the crafters' district has the loom and spinning wheel; and so on), two banks so
nothing is far, and real gardens and trees between them. Every district is themed, so you remember
where things are.

## The idea: a gothic island citadel

Not Prifddinas' white crystal, and not a recoloured Edgeville, but its own look: **a dark citadel
at dusk on a green island**. Black marble, Deathly Mansion brick and red Sanctum panelling (the
Vestibule's look) set against bright gardens, sand beaches and blue sea. Iron lanterns everywhere, so
it glows at night. Dark stone against living green is what makes it distinct.

It is laid out the way Prifddinas is: **one landmark at the centre, a ring boulevard round it, and
wards off the ring, each with one job**, so it is easy to learn and nothing is far.

```
                      N   (hill, crevice, lookout)
            Grove ward          The Crevice ward
                 \       Portal plaza       /
     Forge ward ----  [ VESTIBULE ]  ---- Rites ward (altar, pool)
                 /     (ring boulevard)     \
          Market ward       Harbour walk      Mining crater
                      S   (dock, beach, boats)
```

## The wards

| Ward | What's there | Notes |
|---|---|---|
| **Vestibule** (the heart) | bank chest, raid recruiting board, the lobby itself | Both arches open; the boulevard runs through. The only bank in town, as you asked. |
| **Portal plaza** (north of it) | Portal Nexus as the centrepiece (your teleport interface later), benches, planters, lanterns, banners | Spawn, respawn and home teleport land here. Paved in patterned stone with a border, raised flowerbeds in the corners. |
| **Rites ward** (east) | Altar that switches all four spellbooks, ornate pool of rejuvenation, prayer altar | A proper chapel hall: aisle runner, columns, candelabras, stained-glass windows. No chairs. |
| **Forge ward** (west) | one furnace, two anvils, a range in an inn next door (tables, a bar), spinning wheel and loom | The inn is a social spot: somewhere to stand about. No pottery. |
| **Market ward** (south-west) | thieving stalls in a ring facing the walkway, room for shop NPCs, a well | Stalls face the path so you thieve from the street. |
| **Grove ward** (north-west) | trees grouped naturally, normal to magic, deeper in = higher level | On rolling ground with a winding dirt trail, not a grid. |
| **Mining crater** (south-east) | a real crater dug into the hillside, ores scattered by level round its walls, gem rocks on a ledge | Lowest ores near the rim, best at the bottom. |
| **The Crevice** (north) | a cave crevice in a rocky hillside: the future raid dungeon entrance | Set into a cliff on the island's highest ground, with a lookout above it. |
| **Harbour** (south) | a real timber pier into a cove, moored boats, a fishing jetty | Fishing spots go on the jetty (NPC spawns, later). |

## Landscape

- **Coast:** irregular, organic coastline, not a rounded square: coves (the harbour), headlands and
  a rocky point, with a sand beach of varying width, then shallows fading to deep sea out to the
  map edge, so the horizon is water everywhere.
- **Ground:** real height. A hill rising to the north (the crevice), gentle rolling ground in the
  west and south, terraces stepping down to the harbour. The town centre is level; everything else
  undulates.
- **Paths:** the boulevard and plaza are textured stone with a contrasting border. Lesser walkways are
  natural dirt or gravel that blends into the grass, curving instead of L-shaped. No more flat grey
  strips.
- **Greenery:** trees line the boulevard; gardens with hedges and flowerbeds between wards; wild
  trees, bushes and grass on the slopes; palms and rocks along the beach.
- **Lighting:** lantern posts along every walkway and torches inside every building.

## Buildings

- **One wall per building edge.** The double wall (red Sanctum wall, a gap, then brick) is gone:
  each building has Deathly Mansion brick on the outside only.
- Stained-glass and decorative windows from the Deathly Mansion set instead of plain ones.
- Black marble floors with the Sanctum runner, columns, torches, candelabras inside.
- Entrances with paved thresholds and a lantern either side.
- Roofs: the Deathly Mansion set has none (it's a player-house style). The plan is to try a
  matching gothic roof set (Darkmeyer's), and if nothing fits, leave the buildings open-topped so
  the walls aren't hidden behind a mismatched roof.

## Not in this pass (needs server code or NPCs)

- Teleport interface for the portal
- Shopkeepers, fishing spots, a slayer master, a guide NPC, the raid entrance behind the crevice
- A trading post or Grand Exchange

The map leaves room for each of these.

## Build order

1. Terrain: coast, beach, sea, hills, crater, terraces.
2. Buildings: single walls, windows, interiors, thresholds.
3. Wards: plaza and portal, rites hall, forge and inn, market, grove, crater ores and gems, crevice,
   harbour.
4. Paths, gardens, lanterns, trees, wild dressing.
5. Render every square, fix what looks off, export, rebuild the cache, restart the server.
