package net.runelite.cache.editor;

import java.io.File;
import net.runelite.cache.region.Location;
import net.runelite.cache.region.Position;

/** The raid entrance: an open manhole in the Lumbridge castle cellar (3209,9622) with a few faint cracks. */
public class ManholePatch {
    public static void main(String[] a) throws Exception {
        MapEditorService svc = new MapEditorService(new File(a[0]), new JsonXteaKeyProvider(null));
        svc.open();
        RegionModel m = svc.loadRegion(12950);
        m.getLocations().getLocations().removeIf(l -> l.getPosition().getZ() == 0 && (l.getId() == 882 || l.getId() == 14971 || l.getId() == 14972 || l.getId() == 14973));
        add(m, 882, 10, 0, 9, 22);          // manholeopen: Climb-down
        add(m, 14971, 22, 1, 10, 22);       // cracks_black1
        add(m, 14973, 22, 0, 9, 21);        // cracks_black3
        add(m, 14972, 22, 2, 8, 22);        // cracks_black2
        m.markDirty();
        svc.saveRegion(m);
        svc.close();
        System.out.println("manhole placed at local 9,22 of region 12950");
    }

    static void add(RegionModel m, int id, int type, int rot, int x, int y) {
        m.getLocations().getLocations().add(new Location(id, type, rot, new Position(x, y, 0)));
    }
}
