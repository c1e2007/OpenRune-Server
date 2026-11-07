package net.runelite.cache.editor;

import java.io.File;
import java.util.*;
import net.runelite.cache.definitions.LocationsDefinition;
import net.runelite.cache.definitions.MapDefinition;
import net.runelite.cache.definitions.ObjectDefinition;
import net.runelite.cache.region.Location;
import net.runelite.cache.region.Position;

/**
 * Dezion's sanctum: an enclosed Castle Drakan brick chamber (25x25) with a south entrance
 * corridor, a demonic throne dais to the north and a pentagram of summoning glyphs in the middle.
 *
 * Wall rule learned from Castle Drakan (region 9843): straight walls (type 0) sit on the void tile
 * outside the room with their rotation pointing at the room (0 W, 1 N, 2 E, 3 S edge); outer
 * corners are type 1 on the diagonal void tile (rotation = the tile corner touching the room:
 * 0 NW, 1 NE, 2 SE, 3 SW). Wall torches (type 4) sit on the room's edge tile, rotation = edge.
 *
 * Usage: DezionRoom <editor cache dir> <template region> <new region> [-Dseed=]
 */
public class DezionRoom {
    static final int N = 64, H = 48;
    // Room and corridor interiors (inclusive, local coordinates).
    static final int RX0 = 19, RX1 = 43, RY0 = 19, RY1 = 43;
    static final int CX0 = 29, CX1 = 33, CY0 = 8, CY1 = 18;
    static final int MIDX = 31, MIDY = 31;

    // Castle Drakan kit
    static final int WALLTOP = 61515;
    static final int WALL = 61319, WALL_DMG_A = 61326, WALL_DMG_A_M = 61327, WALL_DMG_B = 61328, WALL_DMG_C = 61331, WALL_DMG_C_M = 61332;
    static final int TORCH_N = 61498, TORCH_E = 61499, TORCH_S = 61500, TORCH_W = 61501;
    static final int FLOOR_BRICK_1 = 61307, FLOOR_BRICK_2 = 61309, FLOOR_BRICK_3 = 61310;
    static final int WEB = 54201, BLOOD_1 = 51105, BLOOD_2 = 51106, BLOOD_3 = 51107;
    static final int COFFIN_OPEN = 61026, COFFIN_BROKEN = 61037, CANDELABRA = 60984;
    // Demonic kit (Yama)
    static final int THRONE = 29394, PILLAR_1 = 56320, PILLAR_2 = 56321, PILLAR_3 = 56322;
    static final int TORCH_DEMONIC = 56315, FIRE_TALL = 56326, GLYPH = 56337;
    static final int SKULLS_LARGE_1 = 56266, SKULLS_LARGE_2 = 56273, SKULL_PILE = 56324, SKULL = 56325;
    static final int DESK_SCROLLS = 29395, DESK_RUNES = 29396, PORTAL = 11761, SMOKE = 56316;
    static final int RUG_SIDE = 29405, RUG_MID = 29406;

    static MapEditorService svc;
    static RegionModel m;
    static final boolean[][] used = new boolean[N][N];
    static final boolean[][] objects = new boolean[N][N];
    static final List<String> report = new ArrayList<>();

    public static void main(String[] a) throws Exception {
        svc = new MapEditorService(new File(a[0]), new JsonXteaKeyProvider(null));
        svc.open();
        RegionModel template = svc.loadRegion(Integer.parseInt(a[1]));
        int region = Integer.parseInt(a[2]);
        Random rng = new Random(Long.getLong("seed", 13));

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

        terrain(rng);
        walls(rng);
        decorate(rng);
        m.markDirty();
        svc.saveRegion(m);
        report.forEach(System.out::println);
        System.out.println("saved region " + region + " with " + locs.getLocations().size() + " locs");
        svc.close();
    }

    static boolean room(int x, int y) { return x >= RX0 && x <= RX1 && y >= RY0 && y <= RY1; }
    static boolean corridor(int x, int y) { return x >= CX0 && x <= CX1 && y >= CY0 && y <= CY1; }
    static boolean floor(int x, int y) { return x >= 0 && y >= 0 && x < N && y < N && (room(x, y) || corridor(x, y)); }
    static boolean dais(int x, int y) { return x >= 26 && x <= 36 && y >= 39 && y <= RY1; }
    static boolean runway(int x, int y) { return x >= 30 && x <= 32 && y >= RY0 && y <= 38; }

    static void terrain(Random rng) {
        for (int z = 0; z < 4; z++) for (int x = 0; x < N; x++) for (int y = 0; y < N; y++) {
            MapDefinition.Tile t = m.getTile(z, x, y);
            t.height = z == 0 ? H : null;
            t.underlayId = 0; t.overlayId = 0; t.overlayPath = 0; t.overlayRotation = 0; t.settings = 0;
            if (z > 0) continue;
            if (floor(x, y)) {
                t.underlayId = 241;
                t.overlayId = (short) (dais(x, y) ? 42 : 228);
            } else {
                t.overlayId = 37;   // black void
                t.settings = 1;     // blocked
            }
        }
    }

    static final boolean[][] groundDecor = new boolean[N][N];

    /**
     * Adds a loc. A tile holds one ground decoration (type 22): the client asserts on a second one,
     * so later decorations on a taken tile are skipped.
     */
    static void add(int id, int type, int rot, int x, int y) {
        if (type == 22) {
            if (groundDecor[x][y]) return;
            groundDecor[x][y] = true;
        }
        m.getLocations().getLocations().add(new Location(id, type, rot, new Position(x, y, 0)));
    }

    static void walls(Random rng) {
        int[] damaged = {WALL_DMG_A, WALL_DMG_A_M, WALL_DMG_B, WALL_DMG_C, WALL_DMG_C_M};
        // Every void tile that borders floor on a straight edge gets a wall facing that floor.
        int[][] dir = {{-1, 0}, {0, 1}, {1, 0}, {0, -1}}; // edge 0 W, 1 N, 2 E, 3 S
        for (int x = 0; x < N; x++) for (int y = 0; y < N; y++) {
            if (floor(x, y)) continue;
            List<Integer> faces = new ArrayList<>();
            for (int r = 0; r < 4; r++) if (floor(x + dir[r][0], y + dir[r][1])) faces.add(r);
            if (faces.isEmpty()) {
                // outer corner: diagonal neighbour is floor
                int[][] diag = {{-1, 1}, {1, 1}, {1, -1}, {-1, -1}}; // NW, NE, SE, SW
                boolean corner = false;
                for (int r = 0; r < 4; r++) if (floor(x + diag[r][0], y + diag[r][1])) { add(WALL, 1, r, x, y); corner = true; break; }
                if (!corner) add(WALLTOP, 10, 0, x, y); // solid black fill, as Castle Drakan does
                continue;
            }
            int r = faces.get(0);
            int id = rng.nextDouble() < 0.22 ? damaged[rng.nextInt(damaged.length)] : WALL;
            add(id, 0, r, x, y);
            if (faces.size() > 1) add(WALLTOP, 10, 0, x, y);
        }
    }

    /** Places a type 10 object if its footprint is free floor; marks it used. */
    static boolean place(int id, int rot, int x, int y, int w, int h) {
        ObjectDefinition d = svc.getObject(id);
        int sw = (rot & 1) == 1 ? h : w, sh = (rot & 1) == 1 ? w : h;
        for (int dx = 0; dx < sw; dx++) for (int dy = 0; dy < sh; dy++) if (!floor(x + dx, y + dy) || used[x + dx][y + dy]) return false;
        for (int dx = 0; dx < sw; dx++) for (int dy = 0; dy < sh; dy++) { used[x + dx][y + dy] = true; objects[x + dx][y + dy] = true; }
        add(id, 10, rot, x, y);
        if (d != null && report.size() < 400) report.add("placed " + d.getName() + "#" + id + " at " + x + "," + y + " interact=" + d.getInteractType());
        return true;
    }

    static void decorate(Random rng) {
        // Keep the walking lines clear: runway, corridor, the entrance and the throne approach.
        for (int x = 0; x < N; x++) for (int y = 0; y < N; y++) if (runway(x, y) || corridor(x, y)) used[x][y] = true;

        // Exit portal at the south end of the corridor; players arrive just north of it.
        for (int x = CX0; x <= CX1; x++) for (int y = CY0; y <= CY0 + 2; y++) used[x][y] = false;
        place(PORTAL, 0, 30, CY0, 3, 3);

        // Throne dais.
        for (int x = 26; x <= 36; x++) for (int y = 39; y <= RY1; y++) used[x][y] = false;
        place(THRONE, 2, 30, 41, 2, 2);
        place(FIRE_TALL, 0, 27, 41, 2, 2);
        place(FIRE_TALL, 0, 34, 41, 2, 2);
        place(TORCH_DEMONIC, 0, 26, 39, 1, 1);
        place(TORCH_DEMONIC, 0, 36, 39, 1, 1);
        place(TORCH_DEMONIC, 0, 26, RY1, 1, 1);
        place(TORCH_DEMONIC, 0, 36, RY1, 1, 1);
        for (int x = 27; x <= 35; x++) used[x][39] = true; // approach row stays open
        used[29][40] = used[32][40] = true;

        // Corner pillars: cover from line-of-sight attacks.
        place(PILLAR_1, 0, RX0 + 2, RY0 + 2, 3, 3);
        place(PILLAR_2, 1, RX1 - 4, RY0 + 2, 3, 3);
        place(PILLAR_3, 2, RX0 + 2, RY1 - 6, 3, 3);
        place(PILLAR_1, 3, RX1 - 4, RY1 - 6, 3, 3);

        // Ritual desks against the north wall either side of the dais.
        place(DESK_SCROLLS, 0, RX0 + 1, RY1 - 1, 4, 2);
        place(DESK_RUNES, 0, RX1 - 4, RY1 - 1, 4, 2);

        // Coffins along the side walls.
        place(COFFIN_OPEN, 0, RX0, 27, 2, 2);
        place(COFFIN_BROKEN, 0, RX0, 34, 2, 2);
        place(COFFIN_BROKEN, 2, RX1 - 1, 27, 2, 2);
        place(COFFIN_OPEN, 2, RX1 - 1, 34, 2, 2);

        // Skull mounds in the south corners, braziers along the walls.
        place(SKULLS_LARGE_1, 0, RX0 + 1, RY0, 4, 2);
        place(SKULLS_LARGE_2, 0, RX1 - 4, RY0, 4, 2);
        for (int[] p : new int[][]{{RX0, 24}, {RX0, 31}, {RX0, 38}, {RX1, 24}, {RX1, 31}, {RX1, 38}, {26, RY0}, {36, RY0}}) place(CANDELABRA, 0, p[0], p[1], 1, 1);
        int piles = 0;
        for (int tries = 0; tries < 200 && piles < 10; tries++) {
            boolean west = rng.nextBoolean();
            int x = rng.nextBoolean() ? (west ? RX0 : RX1) : RX0 + 1 + rng.nextInt(RX1 - RX0 - 1);
            int y = (x == RX0 || x == RX1) ? RY0 + rng.nextInt(RY1 - RY0) : (rng.nextBoolean() ? RY0 : RY1);
            if (place(rng.nextInt(3) == 0 ? SKULL_PILE : SKULL, rng.nextInt(4), x, y, 1, 1)) piles++;
        }

        // Blood-red runway from the entrance to the dais.
        for (int y = RY0; y <= 38; y++) {
            add(RUG_SIDE, 22, 3, 30 - 0, y);
            add(RUG_MID, 22, 0, 31, y);
            add(RUG_SIDE, 22, 1, 32, y);
        }

        // Wall torches every 4 tiles (on the room's edge tiles, facing the wall).
        for (int x = RX0 + 2; x <= RX1 - 2; x += 4) { torch(TORCH_N, 1, x, RY1); if (x < CX0 - 1 || x > CX1 + 1) torch(TORCH_S, 3, x, RY0); }
        for (int y = RY0 + 2; y <= RY1 - 2; y += 4) { torch(TORCH_W, 0, RX0, y); torch(TORCH_E, 2, RX1, y); }
        for (int y = CY0 + 3; y <= CY1; y += 3) { torch(TORCH_W, 0, CX0, y); torch(TORCH_E, 2, CX1, y); }

        int[][] corners = {{RX0, RY0}, {RX1, RY0}, {RX0, RY1}, {RX1, RY1}, {CX0, CY0}, {CX1, CY0}};
        for (int[] c : corners) for (int i = 0; i < 4; i++) {
            int x = c[0] + (c[0] == RX0 || c[0] == CX0 ? i % 2 : -(i % 2)), y = c[1] + (c[1] == RY0 || c[1] == CY0 ? i / 2 : -(i / 2));
            if (floor(x, y)) add(WEB, 22, rng.nextInt(4), x, y);
        }
        int[] blood = {BLOOD_1, BLOOD_2, BLOOD_3};
        for (int i = 0; i < 28; i++) {
            double ang = rng.nextDouble() * Math.PI * 2, rad = 3 + rng.nextDouble() * 10;
            int x = (int) Math.round(MIDX + rad * Math.cos(ang)), y = (int) Math.round(MIDY + rad * Math.sin(ang));
            if (floor(x, y) && !runway(x, y)) add(blood[rng.nextInt(3)], 22, rng.nextInt(4), x, y);
        }
        // Cracked brick tiles on the remaining floor (decals, walkable).
        int[] bricks = {FLOOR_BRICK_1, FLOOR_BRICK_2, FLOOR_BRICK_3};
        for (int x = 0; x < N; x++) for (int y = 0; y < N; y++) {
            if (!floor(x, y) || runway(x, y) || dais(x, y)) continue;
            if (rng.nextDouble() < 0.3) add(bricks[rng.nextInt(bricks.length)], 22, rng.nextInt(4), x, y);
        }
    }

    static void torch(int id, int rot, int x, int y) {
        if (floor(x, y) && !objects[x][y]) add(id, 4, rot, x, y);
    }
}
