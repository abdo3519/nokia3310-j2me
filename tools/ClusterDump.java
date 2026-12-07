import ar.ArabicShaper;
import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.util.Hashtable;

/**
 * Dump every distinct drawable cluster (base glyph + its marks) in a text
 * corpus, with counts, so tools/make_atlas.py can rasterise exactly the glyphs
 * the reader will ask for and nothing else.
 *
 * Output format, one line per cluster:  <count> <hex> <hex> ...
 * The first hex is the shaped base glyph, the rest are its marks in logical
 * order (order matters: stacked marks depend on it).
 */
public final class ClusterDump {

    public static void main(String[] args) throws Exception {
        Hashtable counts = new Hashtable();
        for (int f = 0; f < args.length; f++) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(
                    new FileInputStream(args[f]), "UTF-8"));
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.length() == 0 || line.charAt(0) == '#') {
                    continue;
                }
                int bar = line.indexOf('|');
                if (bar < 0) {
                    continue;
                }
                int second = line.indexOf('|', bar + 1);
                if (second < 0) {
                    continue;
                }
                count(ArabicShaper.shape(line.substring(second + 1)), counts);
            }
            reader.close();
        }
        String[] keys = new String[counts.size()];
        counts.keySet().toArray(keys);
        sort(keys, counts);
        for (int i = 0; i < keys.length; i++) {
            System.out.println(counts.get(keys[i]) + " " + keys[i]);
        }
        System.err.println("clusters: " + keys.length);
    }

    private static void count(ArabicShaper.Cell[] cells, Hashtable counts) {
        for (int i = 0; i < cells.length; i++) {
            ArabicShaper.Cell cell = cells[i];
            StringBuffer key = new StringBuffer();
            key.append(hex(cell.glyph));
            for (int m = 0; m < cell.markCount; m++) {
                key.append(' ').append(hex(cell.marks[m]));
            }
            String text = key.toString();
            Integer previous = (Integer) counts.get(text);
            counts.put(text, new Integer(previous == null ? 1 : previous.intValue() + 1));
        }
    }

    private static void sort(String[] keys, Hashtable counts) {
        for (int i = 1; i < keys.length; i++) {
            String key = keys[i];
            int value = ((Integer) counts.get(key)).intValue();
            int j = i - 1;
            while (j >= 0 && ((Integer) counts.get(keys[j])).intValue() < value) {
                keys[j + 1] = keys[j];
                j--;
            }
            keys[j + 1] = key;
        }
    }

    private static String hex(int value) {
        String digits = Integer.toHexString(value).toUpperCase();
        while (digits.length() < 4) {
            digits = "0" + digits;
        }
        return digits;
    }
}
