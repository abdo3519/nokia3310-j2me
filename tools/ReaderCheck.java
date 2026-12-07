import ar.BitmapFont;
import ar.TextCodec;
import ar.TextLayout;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/**
 * Checks the reader's text path over the whole Quran, without a phone.
 *
 * Three things can go wrong silently and all three are invisible until someone
 * reads the page: a cluster with no bitmap (the letter just disappears), a line
 * wider than the screen (text runs off the edge), and the ayah bookkeeping
 * (bookmarks and progress land in the wrong place). This walks every surah in
 * both scripts and fails on any of them.
 *
 * Usage: ReaderCheck <root> [first surah] [last surah]
 */
public final class ReaderCheck {

    private static final int WIDTH = 232;    // 240 screen minus the reader's margins

    public static void main(String[] args) throws IOException {
        String root = args.length > 0 ? args[0] : ".";
        int first = args.length > 1 ? Integer.parseInt(args[1]) : 1;
        int last = args.length > 2 ? Integer.parseInt(args[2]) : 114;

        BitmapFont font = BitmapFont.load(new FileInputStream(
                new File(root, "core/res/atlas.bin")));
        int[] ayahs = ayahCounts(root);

        int failures = 0;
        int lines = 0;
        long started = System.currentTimeMillis();
        for (int script = 0; script <= 1; script++) {
            for (int surah = first; surah <= last; surah++) {
                String text = decode(root, script, surah);
                TextLayout layout = new TextLayout(font, WIDTH, 0);
                layout.setText(text);
                lines += layout.getLineCount();

                int missing = layout.missingClusters();
                if (missing > 0) {
                    System.out.println("script " + script + " surah " + surah
                            + ": " + missing + " clusters missing from the atlas");
                    failures++;
                }
                if (layout.getLineCount() == 0) {
                    System.out.println("script " + script + " surah " + surah + ": no lines");
                    failures++;
                    continue;
                }
                for (int line = 0; line < layout.getLineCount(); line++) {
                    int width = layout.getLineWidth(line);
                    if (width > WIDTH) {
                        System.out.println("script " + script + " surah " + surah
                                + " line " + line + ": " + width + " px overflows " + WIDTH);
                        failures++;
                        break;
                    }
                }
                if (layout.getAyah(0) != 1) {
                    System.out.println("script " + script + " surah " + surah
                            + ": first line reports ayah " + layout.getAyah(0));
                    failures++;
                }
                int lastAyah = ayahs[surah - 1];
                int lastLine = layout.getLineCount() - 1;
                if (layout.getAyah(lastLine) > lastAyah) {
                    System.out.println("script " + script + " surah " + surah
                            + ": last line reports ayah " + layout.getAyah(lastLine)
                            + " of " + lastAyah);
                    failures++;
                }
                int target = layout.lineOfAyah(lastAyah);
                if (layout.getAyah(target) > lastAyah || target > lastLine) {
                    System.out.println("script " + script + " surah " + surah
                            + ": ayah " + lastAyah + " maps to line " + target);
                    failures++;
                }
            }
        }
        long elapsed = System.currentTimeMillis() - started;
        System.out.println("checked " + (last - first + 1) + " surahs x 2 scripts, "
                + lines + " lines, " + failures + " problems, " + elapsed + " ms");
        System.out.println(failures == 0 ? "RESULT: ok" : "RESULT: failed");
        if (failures != 0) {
            System.exit(1);
        }
    }

    private static String decode(String root, int script, int surah) throws IOException {
        TextCodec codec = TextCodec.open(
                new FileInputStream(new File(root, "apps/quran/res/q/alphabet.bin")),
                new FileInputStream(new File(root, String.format(
                        "apps/quran/res/q/%d/s%03d.bin", script, surah))));
        StringBuffer text = new StringBuffer(8192);
        int value;
        while ((value = codec.read()) >= 0) {
            text.append((char) value);
        }
        codec.close();
        return text.toString();
    }

    private static int[] ayahCounts(String root) throws IOException {
        File source = new File(root, "apps/quran/src/quran/Surahs.java");
        String body = new String(readFile(source), "UTF-8");
        int start = body.indexOf("AYAHS = {");
        int end = body.indexOf("};", start);
        String[] numbers = body.substring(start + 9, end).split("[,}\\s]+");
        int[] counts = new int[114];
        int at = 0;
        for (int i = 0; i < numbers.length && at < counts.length; i++) {
            if (numbers[i].length() > 0) {
                counts[at++] = Integer.parseInt(numbers[i].trim());
            }
        }
        return counts;
    }

    private static byte[] readFile(File file) throws IOException {
        FileInputStream in = new FileInputStream(file);
        try {
            byte[] data = new byte[(int) file.length()];
            int read = 0;
            while (read < data.length) {
                int got = in.read(data, read, data.length - read);
                if (got < 0) {
                    break;
                }
                read += got;
            }
            return data;
        } finally {
            in.close();
        }
    }
}
