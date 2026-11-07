package net.runelite.cache.editor;

import java.io.File;
import java.util.*;
import net.runelite.cache.definitions.LocationsDefinition;
import net.runelite.cache.definitions.MapDefinition;
import net.runelite.cache.definitions.ObjectDefinition;
import net.runelite.cache.region.Location;
import net.runelite.cache.region.Position;

/**
 * The Sanctum raid: lobby, grand foyer (hub), three demi-boss rooms and the final chapel, each a
 * map square built in the Deathly Mansion style with gothic-horror dressing.
 *
 * Deathly Mansion rules (learned from its POH template, region 7790 level 2): floor overlay 52 at
 * height 30; walls sit on the room's edge tiles facing out (type 0, rotation = edge 0 W 1 N 2 E
 * 3 S), corners are type 2 on the corner tile (rotation r covers edges r and r+1). Double doors:
 * the left leaf (`_doorl`) on an edge tile, the right leaf one tile clockwise along the wall.
 * Furniture backed onto a wall uses rotation = that wall's side (N 0, E 1, S 2, W 3).
 *
 * Usage: RaidDesigner <editor cache dir> [-Dseed=]
 */
public class RaidDesigner {
    static final int N = 64, H = 30;

    // Deathly Mansion kit
    static final int FLOOR_WOOD = 52, FLOOR_DARK = 228, WALL = 27082, WALL_WINDOW = 27083, DOOR_L = 27085, DOOR_R = 27084;
    // Gothic furniture (Castle Drakan / Sanguinesti / Darkmeyer)
    static final int BOOKCASE_1 = 61696, BOOKCASE_2 = 61697, SHELVES = 61383, SHELVES_WIDE = 61486, SHELVES_WIDE_2 = 61487;
    static final int TABLE = 61390, CHAIR = 61386, CHAIR_BROKEN = 61027, CHAIR_BROKEN_LONG = 61028;
    static final int CLOCK = 61659, VANITY = 61488, MIRROR = 61489, CABINET = 60960, CHEST = 61016, BOOKSTAND = 61444;
    static final int COFFIN_OPEN = 61026, COFFIN_BROKEN = 61037, COFFIN_RANIS = 61392, COFFIN_VANESCULA = 61393;
    static final int CANDELABRA = 60984, CANDLES = 61429, CRATE = 61022, CRATES = 61025, BARREL = 61111;
    static final int FIREPLACE = 61760, SPIRAL_STAIRS_DOWN = 61604;
    static final int TORCH_N = 61498, TORCH_E = 61499, TORCH_S = 61500, TORCH_W = 61501;
    // Horror dressing
    static final int WEB = 54201, PAGES_1 = 61516, PAGES_2 = 61517;
    static final int[] BLOOD_LIGHT = {51105, 51106, 51107};
    // Large flat floor splats (Fortis Colosseum); the dungeonkit blood pieces are upright wall spatter.
    static final int[] BLOOD_HEAVY = {44842, 44843, 44844, 44845};
    static final int[] BLOOD_SPLAT = {652, 653, 654};
    static final int WALL_SKELETON = 13310, WALL_BLOOD = 13312, HAUNTED_PAINTING = 11497;
    static final int SKULL_PILE = 56324, SKULL = 56325;
    static final int[] HOOK_CHAINS = {32949, 32950, 32953, 32954, 32971};
    static final int LECTERN = 13648, STATUE = 13279, ALTAR = 13189, THRONE = 29394;
    static final int PILLAR_1 = 56320, PILLAR_2 = 56321, PILLAR_3 = 56322;
    static final int TORCH_DEMONIC = 56315;
    // Lobby amenities
    static final int BANK_CHEST = 62187, DEPOSIT_BOX = 29105, POOL = 29239, NOTICEBOARD = 27230, LADDER_UP = 11806;
    static final int RUG_SIDE = 29405, RUG_MID = 29406;
    static final int PILLAR_DARK = 47652, PILLAR_CHURCH = 47660;
    static final int[] FLOOR_CRACKS = {61307, 61309, 61310};
    static int floorOverlay = FLOOR_WOOD;
    static int wallId = WALL, wallWindowId = WALL_WINDOW, doorLeftId = DOOR_L, doorRightId = DOOR_R;

    // The Sanctum's own architecture (models from tools/npc-editor RaidModels, locs in the dezion pack).
    static final int S_WALL = 64500, S_COLUMN = 64501, S_DOOR_L = 64502, S_DOOR_R = 64503;
    static final int S_FLOOR_A = 64504, S_FLOOR_B = 64505, S_RUNNER = 64506, S_RUNNER_EDGE = 64507, S_MEDALLION = 64508, S_SIGIL = 64509;
    static final int RECRUITING_BOARD = 29776, OBELISK = 46068;

    static MapEditorService svc;
    static RegionModel template;
    static RegionModel m;
    static boolean[][] floor, solid, ground, wallSet, door, decor;
    static Random rng;
    static final List<String> report = new ArrayList<>();

    public static void main(String[] a) throws Exception {
        svc = new MapEditorService(new File(a[0]), new JsonXteaKeyProvider(null));
        svc.open();
        template = svc.loadRegion(9843);
        rng = new Random(Long.getLong("seed", 31));

        // -Drooms=lobby,foyer,... rebuilds only those rooms (default: all).
        java.util.Set<String> rooms = new java.util.HashSet<>(java.util.Arrays.asList(System.getProperty("rooms", "lobby,foyer,library,banquet,surgeon,chapel").split(",")));
        if (rooms.contains("lobby")) lobby(region(11, 13));
        if (rooms.contains("foyer")) foyer(region(11, 14));
        if (rooms.contains("library")) library(region(12, 13));
        if (rooms.contains("banquet")) banquet(region(12, 14));
        if (rooms.contains("surgeon")) surgeon(region(12, 15));
        if (rooms.contains("chapel")) chapel(region(10, 14));
        if (rooms.contains("arena")) arena(region(14, 14));

        report.forEach(System.out::println);
        svc.close();
    }

    static int region(int x, int z) { return (x << 8) | z; }

    // ---------------------------------------------------------------------------------- framework

    static void begin(int region) {
        MapDefinition map = new MapDefinition();
        map.setRegionX(region >> 8);
        map.setRegionY(region & 0xFF);
        LocationsDefinition locs = new LocationsDefinition();
        locs.setRegionX(region >> 8);
        locs.setRegionY(region & 0xFF);
        m = new RegionModel(region, map, locs);
        m.mapFmt = template.mapFmt;
        m.mapCompression = template.mapCompression;
        m.locCompression = template.locCompression;
        m.terrainTrailer = template.terrainTrailer;
        m.locKeys = null;
        wallId = WALL; wallWindowId = WALL_WINDOW; doorLeftId = DOOR_L; doorRightId = DOOR_R;
        floor = new boolean[N][N]; solid = new boolean[N][N]; ground = new boolean[N][N];
        wallSet = new boolean[N][N]; door = new boolean[N][N]; decor = new boolean[N][N];
        for (int z = 0; z < 4; z++) for (int x = 0; x < N; x++) for (int y = 0; y < N; y++) {
            MapDefinition.Tile t = m.getTile(z, x, y);
            t.height = z == 0 ? H : null;
            t.underlayId = 0; t.overlayId = 0; t.overlayPath = 0; t.overlayRotation = 0;
            t.settings = (byte) (z == 0 ? 1 : 0);
        }
    }

    /** Subtle cracked-brick detail over a dark floor. */
    static void cracks(double chance) {
        for (int x = 0; x < N; x++) for (int y = 0; y < N; y++)
            if (floor[x][y] && !ground[x][y] && !solid[x][y] && rng.nextDouble() < chance) add(FLOOR_CRACKS[rng.nextInt(FLOOR_CRACKS.length)], 22, rng.nextInt(4), x, y);
    }

    static void end(String name) throws Exception {
        if (floorOverlay == FLOOR_DARK) cracks(0.18);
        m.markDirty();
        svc.saveRegion(m);
        report.add(name + ": region " + m.getRegionId() + ", " + m.getLocations().getLocations().size() + " locs");
    }

    /** Marks a rectangle as floor. */
    static void room(int x0, int y0, int x1, int y1) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) {
            floor[x][y] = true;
            MapDefinition.Tile t = m.getTile(0, x, y);
            t.underlayId = 0; t.overlayId = (short) floorOverlay; t.settings = 0;
        }
    }

    static boolean isFloor(int x, int y) { return x >= 0 && y >= 0 && x < N && y < N && floor[x][y]; }

    static void overlay(int x0, int y0, int x1, int y1, int overlay) {
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) if (isFloor(x, y)) m.getTile(0, x, y).overlayId = (short) overlay;
    }

    static void add(int id, int type, int rot, int x, int y) {
        if (type == 22) {
            if (ground[x][y]) return;
            ground[x][y] = true;
        }
        if (type >= 4 && type <= 8) {   // one wall decoration per tile
            if (decor[x][y]) return;
            decor[x][y] = true;
        }
        m.getLocations().getLocations().add(new Location(id, type, rot, new Position(x, y, 0)));
    }

    /** Double door on an edge: (x, y) is the left leaf's tile, edge = its wall edge. */
    static void doorway(int x, int y, int edge) {
        int[][] next = {{0, -1}, {-1, 0}, {0, 1}, {1, 0}}; // right leaf, clockwise along the wall
        int rx = x + next[edge][0], ry = y + next[edge][1];
        add(doorLeftId, 0, edge, x, y);
        add(doorRightId, 0, edge, rx, ry);
        door[x][y] = door[rx][ry] = true;
        // keep the approach clear
        int[][] in = {{1, 0}, {0, -1}, {-1, 0}, {0, 1}};
        for (int k = 0; k <= 2; k++) {
            mark(x + in[edge][0] * k, y + in[edge][1] * k);
            mark(rx + in[edge][0] * k, ry + in[edge][1] * k);
        }
    }

    static void mark(int x, int y) { if (isFloor(x, y)) solid[x][y] = true; }

    /** Walls around every floor area, windows on long outer runs. */
    static void walls(boolean windows) {
        int[][] dir = {{-1, 0}, {0, 1}, {1, 0}, {0, -1}};
        for (int x = 0; x < N; x++) for (int y = 0; y < N; y++) {
            if (!floor[x][y] || door[x][y]) continue;
            boolean[] open = new boolean[4];
            int count = 0;
            for (int r = 0; r < 4; r++) if (!isFloor(x + dir[r][0], y + dir[r][1])) { open[r] = true; count++; }
            if (count == 0) continue;
            wallSet[x][y] = true;
            if (count >= 2) {
                for (int r = 0; r < 4; r++) if (open[r] && open[(r + 1) % 4]) { add(wallId, 2, r, x, y); break; }
                continue;
            }
            int r = 0;
            while (!open[r]) r++;
            boolean window = windows && (r == 1 ? x : y) % 5 == 2 && !nearDoor(x, y);
            add(window ? wallWindowId : wallId, 0, r, x, y);
        }
    }

    static boolean nearDoor(int x, int y) {
        for (int dx = -2; dx <= 2; dx++) for (int dy = -2; dy <= 2; dy++) if (isFloor(x + dx, y + dy) && door[x + dx][y + dy]) return true;
        return false;
    }

    /** Type 10 object if its footprint is free floor (not wall or door approach). */
    static boolean place(int id, int rot, int x, int y) {
        ObjectDefinition d = svc.getObject(id);
        int w = d == null ? 1 : d.getSizeX(), h = d == null ? 1 : d.getSizeY();
        int sw = (rot & 1) == 1 ? h : w, sh = (rot & 1) == 1 ? w : h;
        for (int dx = 0; dx < sw; dx++) for (int dy = 0; dy < sh; dy++) if (!isFloor(x + dx, y + dy) || solid[x + dx][y + dy]) return false;
        for (int dx = 0; dx < sw; dx++) for (int dy = 0; dy < sh; dy++) solid[x + dx][y + dy] = true;
        add(id, 10, rot, x, y);
        return true;
    }

    /** Object backed onto the wall on [side] (0 N, 1 E, 2 S, 3 W) at (x, y). */
    static boolean against(int id, int side, int x, int y) { return place(id, side, x, y); }

    /** Wall decoration (type 4) on a wall tile, facing in. */
    static void wallDecor(int id, int x, int y) {
        int[][] dir = {{-1, 0}, {0, 1}, {1, 0}, {0, -1}};
        if (!isFloor(x, y) || !wallSet[x][y] || door[x][y]) return;
        for (int r = 0; r < 4; r++) if (!isFloor(x + dir[r][0], y + dir[r][1])) { add(id, 4, r, x, y); return; }
    }

    /** Wall torches along every wall, [step] tiles apart. */
    static void torches(int step) {
        int[] ids = {TORCH_W, TORCH_N, TORCH_E, TORCH_S};
        int[][] dir = {{-1, 0}, {0, 1}, {1, 0}, {0, -1}};
        for (int x = 0; x < N; x++) for (int y = 0; y < N; y++) {
            if (!floor[x][y] || !wallSet[x][y] || door[x][y] || nearDoor(x, y)) continue;
            int along = 0, count = 0;
            for (int r = 0; r < 4; r++) if (!isFloor(x + dir[r][0], y + dir[r][1])) { along = r; count++; }
            if (count != 1) continue;
            if (((along == 1 || along == 3) ? x : y) % step != 0) continue;
            add(ids[along], 4, along, x, y);
        }
    }

    /** Scatters ground decals over free floor. */
    static void scatter(int[] ids, int count, int x0, int y0, int x1, int y1) {
        for (int i = 0, tries = 0; i < count && tries < count * 20; tries++) {
            int x = x0 + rng.nextInt(x1 - x0 + 1), y = y0 + rng.nextInt(y1 - y0 + 1);
            if (!isFloor(x, y) || ground[x][y]) continue;
            add(ids[rng.nextInt(ids.length)], 22, rng.nextInt(4), x, y);
            i++;
        }
    }

    /** Cobwebs in each inside corner of the rectangle. */
    static void webs(int x0, int y0, int x1, int y1) {
        int[][] corners = {{x0, y0, 1, 1}, {x1, y0, -1, 1}, {x0, y1, 1, -1}, {x1, y1, -1, -1}};
        for (int[] c : corners) for (int i = 0; i < 3; i++) {
            int x = c[0] + (i == 1 ? c[2] : 0), y = c[1] + (i == 2 ? c[3] : 0);
            if (isFloor(x, y)) add(WEB, 22, rng.nextInt(4), x, y);
        }
    }

    /** A blood trail between two points, dotted. */
    static void trail(int x0, int y0, int x1, int y1, int[] ids) {
        int steps = Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
        for (int s = 0; s <= steps; s += 2) {
            int x = x0 + (x1 - x0) * s / Math.max(1, steps) + (rng.nextInt(3) - 1), y = y0 + (y1 - y0) * s / Math.max(1, steps) + (rng.nextInt(3) - 1);
            if (isFloor(x, y)) add(ids[rng.nextInt(ids.length)], 22, rng.nextInt(4), x, y);
        }
    }

    // ---------------------------------------------------------------------------------- rooms

    /**
     * The Vestibule: the raid lobby, built entirely from the Sanctum's own architecture. An 18x13
     * hall (black marble floor, oxblood runner, panelled walls, marble columns) with two alcoves:
     * the Pool of Rejuvenation to the west, the bank chest to the east. Ladder up to the south,
     * the recruiting board beside the great door to the north.
     */
    static void lobby(int region) throws Exception {
        begin(region);
        floorOverlay = FLOOR_DARK;
        wallId = S_WALL; wallWindowId = S_WALL; doorLeftId = S_DOOR_L; doorRightId = S_DOOR_R;
        int x0 = 23, y0 = 26, x1 = 40, y1 = 38;
        room(x0, y0, x1, y1);
        room(21, 31, 22, 33);            // west alcove
        room(41, 31, 42, 33);            // east alcove
        doorway(32, y1, 1);              // north: the great door to the foyer
        walls(false);

        // Floor: oxblood runner (gold-edged) up the middle, medallions in the alcoves, marble elsewhere.
        // The Sigil of the Sanctum: 4x4 inlay at the heart of the hall (tiles 30..33), the runner
        // running into it from both ends.
        for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) add(S_SIGIL + i * 4 + j, 22, 0, 30 + i, 30 + j);
        for (int y = y0 + 1; y <= y1 - 1; y++) {
            add(S_RUNNER_EDGE, 22, 0, 31, y);
            add(S_RUNNER_EDGE, 22, 2, 32, y);
        }
        for (int y = 31; y <= 33; y++) for (int x : new int[]{21, 22, 41, 42}) add(S_MEDALLION, 22, 0, x, y);
        for (int x = 0; x < N; x++) for (int y = 0; y < N; y++)
            if (floor[x][y] && !ground[x][y]) add(((x + y) & 1) == 0 ? S_FLOOR_A : S_FLOOR_B, 22, (x * 7 + y * 3) & 3, x, y);

        // Marble columns: a rhythm along the long walls and a pair framing each alcove.
        for (int x : new int[]{25, 38}) { place(S_COLUMN, 0, x, y0 + 1); place(S_COLUMN, 0, x, y1 - 1); }
        for (int[] p : new int[][]{{x0 + 1, 30}, {x0 + 1, 34}, {x1 - 1, 30}, {x1 - 1, 34}}) place(S_COLUMN, 0, p[0], p[1]);

        // Function: ladder up (south), pool (west alcove), bank chest (east alcove), recruiting board.
        against(LADDER_UP, 2, 31, y0 + 1);
        mark(31, y0 + 2); mark(31, y0 + 3); mark(32, y0 + 2);
        place(POOL, 0, 21, 32);
        place(BANK_CHEST, 1, 41, 32);
        add(RECRUITING_BOARD, 4, 1, 29, y1);

        // Light: sconces between the columns, candelabras either side of the door.
        int[][] sconces = {{28, y1, 1}, {35, y1, 1}, {28, y0, 3}, {35, y0, 3}, {x0, 28, 0}, {x0, 36, 0}, {x1, 28, 2}, {x1, 36, 2}};
        int[] torch = {TORCH_W, TORCH_N, TORCH_E, TORCH_S};
        for (int[] p : sconces) add(torch[p[2]], 4, p[2], p[0], p[1]);
        place(CANDELABRA, 0, 30, y1 - 1);
        place(CANDELABRA, 0, 33, y1 - 1);
        end("lobby (The Vestibule)");
    }

    /**
     * Boss testing arena (square 14_14): a clear 32x32 hall in the Sanctum style with the summoning
     * obelisk near the south wall. Players arrive at local 31,18; bosses appear around 31,36.
     */
    static void arena(int region) throws Exception {
        begin(region);
        floorOverlay = FLOOR_DARK;
        wallId = S_WALL; wallWindowId = S_WALL;
        int x0 = 16, y0 = 16, x1 = 47, y1 = 47;
        room(x0, y0, x1, y1);
        walls(false);
        for (int x = 0; x < N; x++) for (int y = 0; y < N; y++)
            if (floor[x][y]) add(((x + y) & 1) == 0 ? S_FLOOR_A : S_FLOOR_B, 22, (x * 7 + y * 3) & 3, x, y);
        for (int[] p : new int[][]{{x0 + 2, y0 + 2}, {x1 - 2, y0 + 2}, {x0 + 2, y1 - 2}, {x1 - 2, y1 - 2}}) place(S_COLUMN, 0, p[0], p[1]);
        place(OBELISK, 0, 30, 20);
        int[] torch = {TORCH_W, TORCH_N, TORCH_E, TORCH_S};
        for (int k = x0 + 4; k <= x1 - 4; k += 6) { add(torch[1], 4, 1, k, y1); add(torch[3], 4, 3, k, y0); }
        for (int k = y0 + 4; k <= y1 - 4; k += 6) { add(torch[0], 4, 0, x0, k); add(torch[2], 4, 2, x1, k); }
        end("boss test arena");
    }

    /** The Grand Foyer: doors to the lobby and three demi-boss rooms, stairs down to the chapel. */
    static void foyer(int region) throws Exception {
        begin(region);
        floorOverlay = FLOOR_DARK;
        int x0 = 18, y0 = 16, x1 = 46, y1 = 44;
        room(x0, y0, x1, y1);
        doorway(31, y0, 3);              // south: lobby
        doorway(x0, 31, 0);              // west: library
        doorway(x1, 30, 2);              // east: banquet hall
        doorway(32, y1, 1);              // north: surgeon's cellar
        walls(true);

        // The stairs down to the chapel, in a ring of candles on a blood-red cross of runway.
        place(SPIRAL_STAIRS_DOWN, 0, 31, 30);
        for (int x = x0 + 3; x <= x1 - 3; x++) for (int y = 30; y <= 31; y++) if (!solid[x][y]) add(y == 30 ? RUG_SIDE : RUG_SIDE, 22, y == 30 ? 2 : 0, x, y);
        for (int y = y0 + 3; y <= y1 - 3; y++) for (int x = 31; x <= 32; x++) if (!solid[x][y]) add(RUG_SIDE, 22, x == 31 ? 3 : 1, x, y);
        for (int[] p : new int[][]{{29, 28}, {34, 28}, {29, 33}, {34, 33}}) place(CANDLES, 0, p[0], p[1]);
        for (int[] p : new int[][]{{28, 30}, {35, 31}, {31, 27}, {32, 34}}) place(CANDELABRA, 0, p[0], p[1]);

        // A colonnade of dark pillars frames the cross.
        for (int[] p : new int[][]{{24, 24}, {24, 36}, {39, 24}, {39, 36}, {27, 20}, {36, 20}, {27, 40}, {36, 40}, {21, 27}, {21, 34}, {42, 27}, {42, 34}}) place(PILLAR_CHURCH, 0, p[0], p[1]);
        // Statues watch the corners; braziers flank every door.
        for (int[] p : new int[][]{{x0 + 3, y0 + 3}, {x1 - 3, y0 + 3}, {x0 + 3, y1 - 3}, {x1 - 3, y1 - 3}}) place(STATUE, 0, p[0], p[1]);
        for (int[] p : new int[][]{{29, y0 + 1}, {34, y0 + 1}, {x0 + 1, 28}, {x0 + 1, 33}, {x1 - 1, 27}, {x1 - 1, 32}, {30, y1 - 1}, {34, y1 - 1}}) place(CANDELABRA, 0, p[0], p[1]);

        // Gothic furniture along the walls.
        against(CLOCK, 0, 26, y1 - 1);
        against(CLOCK, 0, 38, y1 - 1);
        against(BOOKCASE_1, 0, 22, y1 - 1); against(BOOKCASE_2, 0, 41, y1 - 1);
        against(COFFIN_RANIS, 3, x0 + 1, 20); against(COFFIN_VANESCULA, 1, x1 - 2, 20);
        against(COFFIN_RANIS, 3, x0 + 1, 37); against(COFFIN_VANESCULA, 1, x1 - 2, 37);
        against(VANITY, 2, 24, y0 + 1); against(MIRROR, 2, 38, y0 + 1);
        torches(4);
        for (int[] p : new int[][]{{x0, 24}, {x1, 24}, {x0, 38}, {x1, 38}}) wallDecor(HAUNTED_PAINTING, p[0], p[1]);
        wallDecor(WALL_SKELETON, 25, y0); wallDecor(WALL_SKELETON, 39, y1);
        webs(x0, y0, x1, y1);
        trail(x0 + 2, 31, 29, 31, BLOOD_LIGHT);
        scatter(BLOOD_LIGHT, 10, x0, y0, x1, y1);
        end("hub (Grand Foyer)");
    }

    /** Demi-boss 1, the Ossuary Library: toppled shelves, lecterns, drifts of loose pages. */
    static void library(int region) throws Exception {
        begin(region);
        floorOverlay = FLOOR_WOOD;
        int x0 = 18, y0 = 18, x1 = 46, y1 = 42;
        room(x0, y0, x1, y1);
        doorway(x1, 30, 2);              // east: back to the foyer
        walls(false);

        for (int x = x0 + 1; x <= x1 - 3; x += 3) { against(rng.nextBoolean() ? BOOKCASE_1 : BOOKCASE_2, 0, x, y1 - 1); against(rng.nextBoolean() ? BOOKCASE_1 : BOOKCASE_2, 2, x, y0 + 1); }
        for (int y = y0 + 2; y <= y1 - 3; y += 3) against(rng.nextBoolean() ? SHELVES_WIDE : SHELVES_WIDE_2, 3, x0 + 1, y);
        // Freestanding stacks: cover in the fight, and the room's maze-like heart.
        for (int[] p : new int[][]{{24, 24}, {24, 35}, {38, 24}, {38, 35}}) { place(BOOKCASE_1, 0, p[0], p[1]); place(BOOKCASE_2, 2, p[0], p[1] + 1); }
        for (int[] p : new int[][]{{28, 30}, {36, 30}, {32, 26}, {32, 35}}) place(LECTERN, rng.nextInt(4), p[0], p[1]);
        place(BOOKSTAND, 0, 31, 31);
        for (int[] p : new int[][]{{x0 + 1, y0 + 1}, {x0 + 1, y1 - 1}, {x1 - 1, y0 + 1}, {x1 - 1, y1 - 1}}) place(CANDELABRA, 0, p[0], p[1]);
        for (int[] p : new int[][]{{27, 27}, {37, 33}, {30, 38}}) place(CANDLES, 0, p[0], p[1]);
        place(CHAIR_BROKEN, 1, 29, 33); place(CHAIR_BROKEN_LONG, 0, 35, 27);
        torches(4);
        wallDecor(WALL_SKELETON, x0, 25); wallDecor(HAUNTED_PAINTING, x0, 35);
        webs(x0, y0, x1, y1);
        scatter(new int[]{PAGES_1, PAGES_2}, 40, x0 + 1, y0 + 1, x1 - 1, y1 - 1);
        scatter(BLOOD_LIGHT, 8, x0, y0, x1, y1);
        end("demi 1 (Ossuary Library)");
    }

    /** Demi-boss 2, the Rotten Banquet Hall: a ruined feast, mirrors and stopped clocks. */
    static void banquet(int region) throws Exception {
        begin(region);
        floorOverlay = FLOOR_DARK;
        int x0 = 18, y0 = 18, x1 = 46, y1 = 42;
        room(x0, y0, x1, y1);
        doorway(x0, 31, 0);              // west: back to the foyer
        walls(true);

        // The long table down the middle of the north half, chairs on both sides (some toppled).
        for (int x = 24; x <= 38; x += 2) {
            place(TABLE, 0, x, 36);
            place(rng.nextInt(4) == 0 ? CHAIR_BROKEN : CHAIR, 2, x, 37);
            place(rng.nextInt(4) == 0 ? CHAIR_BROKEN : CHAIR, 0, x + 1, 35);
        }
        place(CHAIR, 1, 23, 36); place(CHAIR, 3, 40, 36);
        for (int x = 25; x <= 37; x += 4) add(CANDLES, 10, 0, x, 36);
        // Pillars along the long walls.
        for (int x = 22; x <= 41; x += 6) { place(PILLAR_CHURCH, 0, x, y0 + 3); place(PILLAR_CHURCH, 0, x, y1 - 3); }
        // Mirrors and stopped clocks around the hall.
        for (int x = x0 + 2; x <= x1 - 2; x += 5) against(x % 2 == 0 ? VANITY : MIRROR, 2, x, y0 + 1);
        against(CLOCK, 0, x0 + 1, y1 - 1); against(CLOCK, 0, x1 - 1, y1 - 1);
        against(FIREPLACE, 1, x1 - 1, 25);
        against(CABINET, 3, x0 + 1, 24); against(CABINET, 3, x0 + 1, 37);
        for (int[] p : new int[][]{{x0 + 1, y0 + 1}, {x1 - 1, y0 + 1}, {x0 + 1, y1 - 1}, {x1 - 1, y1 - 1}, {21, 31}, {43, 31}}) place(CANDELABRA, 0, p[0], p[1]);
        place(CHAIR_BROKEN_LONG, 1, 28, 25); place(CHAIR_BROKEN, 0, 35, 22);
        torches(5);
        for (int[] p : new int[][]{{26, y1}, {38, y1}}) wallDecor(HAUNTED_PAINTING, p[0], p[1]);
        webs(x0, y0, x1, y1);
        trail(24, 34, 32, 22, BLOOD_LIGHT);
        scatter(BLOOD_LIGHT, 12, x0, y0, x1, y1);
        scatter(BLOOD_SPLAT, 4, 24, 34, 40, 38);
        end("demi 2 (Rotten Banquet Hall)");
    }

    /** Demi-boss 3, the Surgeon's Cellar: hooks, coffins, skulls and far too much blood. */
    static void surgeon(int region) throws Exception {
        begin(region);
        floorOverlay = FLOOR_DARK;
        int x0 = 18, y0 = 18, x1 = 46, y1 = 42;
        room(x0, y0, x1, y1);
        doorway(31, y0, 3);              // south: back to the foyer
        walls(false);

        // Rows of hanging hooks.
        for (int x = 23; x <= 41; x += 3) for (int y : new int[]{24, 36}) place(HOOK_CHAINS[rng.nextInt(HOOK_CHAINS.length)], rng.nextInt(4), x, y);
        // Operating tables, slick with blood.
        for (int[] p : new int[][]{{26, 30}, {36, 30}}) {
            place(TABLE, 1, p[0], p[1]);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 2; dy++) if (rng.nextInt(3) > 0 && isFloor(p[0] + dx, p[1] + dy) && !solid[p[0] + dx][p[1] + dy]) add(BLOOD_HEAVY[rng.nextInt(BLOOD_HEAVY.length)], 22, rng.nextInt(4), p[0] + dx, p[1] + dy);
        }
        // Coffins and skulls along the walls.
        for (int y = y0 + 2; y <= y1 - 4; y += 5) { against(rng.nextBoolean() ? COFFIN_OPEN : COFFIN_BROKEN, 3, x0 + 1, y); against(rng.nextBoolean() ? COFFIN_OPEN : COFFIN_BROKEN, 1, x1 - 2, y); }
        for (int x = x0 + 2; x <= x1 - 2; x += 2) if (rng.nextInt(3) == 0) against(rng.nextBoolean() ? SKULL_PILE : SKULL, 0, x, y1 - 1);
        against(CRATES, 0, x0 + 1, y1 - 1); against(BARREL, 0, x1 - 1, y1 - 1); against(CHEST, 0, 30, y1 - 1);
        for (int[] p : new int[][]{{x0 + 1, y0 + 1}, {x1 - 1, y0 + 1}, {29, y0 + 1}, {34, y0 + 1}}) place(CANDELABRA, 0, p[0], p[1]);
        torches(5);
        for (int y = y0 + 3; y <= y1 - 3; y += 6) { wallDecor(WALL_BLOOD, x0, y); wallDecor(WALL_SKELETON, x1, y + 3); }
        webs(x0, y0, x1, y1);
        scatter(BLOOD_HEAVY, 30, x0, y0, x1, y1);
        scatter(BLOOD_SPLAT, 10, x0, y0, x1, y1);
        trail(31, y0 + 2, 26, 30, BLOOD_HEAVY);
        end("demi 3 (Surgeon's Cellar)");
    }

    /**
     * The final room, the Chapel of the Bound (Dezion). Same footprint as before: 25x25 nave
     * (19..43) and a south corridor (29..33 x 8..18), so Dezion's spawn and the entrance stay put.
     */
    static void chapel(int region) throws Exception {
        begin(region);
        floorOverlay = FLOOR_DARK;
        room(19, 19, 43, 43);
        room(29, 8, 33, 18);
        overlay(26, 39, 36, 43, 42);     // the dais
        doorway(31, 8, 3);               // south: back to the foyer
        walls(true);

        // Altar and throne on the dais.
        place(THRONE, 2, 30, 41);
        place(ALTAR, 0, 30, 39);
        for (int[] p : new int[][]{{26, 39}, {36, 39}, {26, 43}, {36, 43}}) place(TORCH_DEMONIC, 0, p[0], p[1]);
        place(STATUE, 0, 27, 41); place(STATUE, 0, 35, 41);
        // Corner pillars: Dezion's soulfire bolt can be dodged behind them.
        place(PILLAR_1, 0, 21, 21); place(PILLAR_2, 1, 39, 21); place(PILLAR_3, 2, 21, 37); place(PILLAR_1, 3, 39, 37);
        // Nave pillars along the aisle.
        for (int y = 22; y <= 34; y += 6) { place(PILLAR_CHURCH, 0, 27, y); place(PILLAR_CHURCH, 0, 35, y); }
        // Ruined pews either side of the aisle in the south half.
        for (int y = 21; y <= 27; y += 3) for (int x : new int[]{24, 26, 36, 38}) place(rng.nextInt(4) == 0 ? CHAIR_BROKEN : CHAIR, 0, x, y);
        // Blood-red aisle from the door to the altar.
        for (int y = 9; y <= 38; y++) { add(RUG_SIDE, 22, 3, 30, y); add(RUG_MID, 22, 0, 31, y); add(RUG_SIDE, 22, 1, 32, y); }
        for (int[] p : new int[][]{{19, 24}, {19, 31}, {43, 24}, {43, 31}, {28, 19}, {34, 19}}) place(CANDELABRA, 0, p[0], p[1]);
        for (int[] p : new int[][]{{25, 33}, {37, 33}, {28, 37}, {34, 37}}) place(CANDLES, 0, p[0], p[1]);
        against(COFFIN_RANIS, 3, 20, 27); against(COFFIN_VANESCULA, 1, 42, 27);
        torches(4);
        for (int[] p : new int[][]{{19, 35}, {43, 35}}) wallDecor(HAUNTED_PAINTING, p[0], p[1]);
        wallDecor(WALL_SKELETON, 29, 14); wallDecor(WALL_SKELETON, 33, 12);
        webs(19, 19, 43, 43);
        scatter(BLOOD_LIGHT, 16, 19, 19, 43, 43);
        scatter(BLOOD_SPLAT, 5, 22, 22, 40, 38);
        end("final (Chapel of the Bound)");
    }
}
