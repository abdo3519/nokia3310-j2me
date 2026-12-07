package quran;

import java.io.IOException;
import java.io.InputStream;

import ar.BitmapFont;
import ar.TextCodec;
import ar.TextLayout;

/**
 * Opens surahs and lays them out.
 *
 * A whole surah is decoded at once. The longest is al-Baqarah at 56k characters,
 * which is 112 KB of UTF-16 plus the line table, and that is the worst case the
 * reader ever holds. Decoding costs a few milliseconds; the alternative, a
 * windowed stream, would have to re-decode from the surah start to scroll up
 * anyway, because the coder is sequential.
 */
final class Library {

    private final BitmapFont font;
    private int width;
    private TextLayout layout;
    private int script;
    private int surah;

    Library(BitmapFont font, int width) {
        this.font = font;
        this.width = width;
    }

    BitmapFont getFont() {
        return font;
    }

    void setWidth(int width) {
        this.width = width;
    }

    int getScript() {
        return script;
    }

    int getSurah() {
        return surah;
    }

    TextLayout getLayout() {
        return layout;
    }

    String getName() {
        return Surahs.NAMES[surah - 1];
    }

    void open(int scriptNumber, int surahNumber) throws IOException {
        InputStream alphabet = resource("/q/alphabet.bin");
        InputStream stream = resource("/q/" + scriptNumber + "/s"
                + pad(surahNumber) + ".bin");
        TextCodec codec = TextCodec.open(alphabet, stream);
        StringBuffer text = new StringBuffer(8192);
        int value;
        while ((value = codec.read()) >= 0) {
            text.append((char) value);
        }
        codec.close();
        script = scriptNumber;
        surah = surahNumber;
        layout = new TextLayout(font, width, 0);
        layout.setText(text.toString());
    }

    private static InputStream resource(String path) throws IOException {
        InputStream in = Library.class.getResourceAsStream(path);
        if (in == null) {
            throw new IOException("missing resource " + path);
        }
        return in;
    }

    private static String pad(int number) {
        if (number < 10) {
            return "00" + number;
        }
        if (number < 100) {
            return "0" + number;
        }
        return Integer.toString(number);
    }
}
