import java.io.File;
import java.util.*;
import net.runelite.cache.IndexType;
import net.runelite.cache.definitions.ModelDefinition;
import net.runelite.cache.definitions.loaders.ModelLoader;
import net.runelite.cache.fs.*;

/** Prints the face colours (16-bit HSL) used by each model, most used first. */
public class ModelColours {
    public static void main(String[] a) throws Exception {
        try (Store store = new Store(new File(a[0]))) {
            store.load();
            Index models = store.getIndex(IndexType.MODELS);
            for (int i = 1; i < a.length; i++) {
                int id = Integer.parseInt(a[i]);
                Archive ar = models.getArchive(id);
                byte[] data = ar.decompress(store.getStorage().loadArchive(ar));
                ModelDefinition m = new ModelLoader().load(id, data);
                Map<Integer, Integer> counts = new TreeMap<>();
                for (short c : m.faceColors) counts.merge(c & 0xffff, 1, Integer::sum);
                List<Map.Entry<Integer, Integer>> l = new ArrayList<>(counts.entrySet());
                l.sort((x, y) -> y.getValue() - x.getValue());
                StringBuilder sb = new StringBuilder("model " + id + " (" + m.faceCount + " faces):");
                for (var e : l) {
                    int c = e.getKey();
                    sb.append(String.format(" %d[h%d s%d l%d]x%d", c, c >> 10, (c >> 7) & 7, c & 127, e.getValue()));
                }
                System.out.println(sb);
            }
        }
    }
}
