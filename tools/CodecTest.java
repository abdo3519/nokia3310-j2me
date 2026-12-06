import ar.TextCodec;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/**
 * Desktop check: decode the streams tools/quran_data.py wrote and compare them
 * to the original text. Runs in CI on every build, so the hand-written CLDC
 * decoder can never drift from the reference encoder unnoticed.
 */
public final class CodecTest {

    public static void main(String[] args) throws IOException {
        File dir = new File(args.length > 0 ? args[0] : "testdata");
        byte[] alphabetBytes = readAll(new File(dir, "alphabet.bin"));
        File[] files = dir.listFiles();
        int checked = 0;
        int failures = 0;
        long bytes = 0;
        long chars = 0;
        for (int i = 0; i < files.length; i++) {
            String name = files[i].getName();
            if (!name.endsWith(".bin") || name.equals("alphabet.bin")) {
                continue;
            }
            String base = name.substring(0, name.length() - 4);
            String expected = readUtf16(new File(dir, base + ".txt"));
            TextCodec codec = TextCodec.open(new ByteArrayInputStream(alphabetBytes),
                    new FileInputStream(files[i]));
            StringBuffer actual = new StringBuffer();
            int value;
            while ((value = codec.read()) >= 0) {
                actual.append((char) value);
            }
            codec.close();
            boolean same = expected.equals(actual.toString());
            if (same) {
                checked++;
            } else {
                failures++;
                System.out.println("  ! " + base + ": decoded "
                        + actual.length() + " chars, expected " + expected.length());
                System.out.println("    expected: " + escape(expected.substring(0, Math.min(40, expected.length()))));
                System.out.println("    actual  : " + escape(actual.substring(0, Math.min(40, actual.length()))));
            }
            bytes += files[i].length();
            chars += expected.length();
        }
        System.out.println("streams      : " + checked + " ok, " + failures + " failed");
        if (chars > 0) {
            System.out.println("ratio        : " + chars + " chars in " + bytes
                    + " bytes = " + (bytes * 8.0 / chars) + " bits/char");
        }
        System.out.println(failures == 0 ? "RESULT: ok" : "RESULT: " + failures + " mismatch(es)");
        if (failures != 0) {
            System.exit(1);
        }
    }

    private static String escape(String text) {
        StringBuffer out = new StringBuffer();
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch < 0x20) {
                out.append("\\u");
                String hex = Integer.toHexString(ch);
                for (int pad = hex.length(); pad < 4; pad++) {
                    out.append('0');
                }
                out.append(hex);
            } else {
                out.append(ch);
            }
        }
        return out.toString();
    }

    private static String readUtf16(File file) throws IOException {
        DataInputStream in = new DataInputStream(new FileInputStream(file));
        try {
            StringBuffer text = new StringBuffer();
            int first = in.readUnsignedShort();
            if (first != 0xFEFF) {
                text.append((char) first);
            }
            while (in.available() > 0) {
                text.append(in.readChar());
            }
            return text.toString();
        } finally {
            in.close();
        }
    }

    private static byte[] readAll(File file) throws IOException {
        FileInputStream in = new FileInputStream(file);
        try {
            byte[] data = new byte[(int) file.length()];
            int read = 0;
            while (read < data.length) {
                int step = in.read(data, read, data.length - read);
                if (step < 0) {
                    break;
                }
                read += step;
            }
            return data;
        } finally {
            in.close();
        }
    }
}
