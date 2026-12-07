package quran;

import java.io.IOException;

import javax.microedition.lcdui.Display;
import javax.microedition.midlet.MIDlet;
import javax.microedition.midlet.MIDletStateChangeException;

import ar.BitmapFont;

/**
 * The Quran reader.
 *
 * The MIDlet is a thin shell around a few screens: the reader, a table of
 * contents, a menu, and the bookmark list. Everything that can fail on a handset
 * (missing resource, corrupt record store, no heap for the atlas) is caught here
 * and reported on screen instead of ending the MIDlet, because a crash on this
 * device means a Bluetooth reinstall.
 */
public class QuranMidlet extends MIDlet {

    private static final int MENU_BOOKMARK = 0;
    private static final int MENU_CONTENTS = 1;
    private static final int MENU_BOOKMARKS = 2;
    private static final int MENU_SCRIPT = 3;
    private static final int MENU_ABOUT = 4;

    private final Store store = new Store();
    private Display display;
    private Ink ink;
    private ReaderCanvas reader;
    private String problem;

    protected void startApp() throws MIDletStateChangeException {
        if (display == null) {
            display = Display.getDisplay(this);
        }
        if (reader == null) {
            BitmapFont font;
            try {
                font = BitmapFont.load(getClass().getResourceAsStream("/atlas.bin"));
            } catch (Throwable t) {
                problem = "no atlas: " + t;
                display.setCurrent(new AboutCanvas(this, null, problem));
                return;
            }
            store.load();
            reader = new ReaderCanvas(this, store, font);
            ink = reader.ink();
            try {
                reader.show(store.script, store.surah, store.line);
            } catch (IOException e) {
                problem = "open failed: " + e.getMessage();
            }
        }
        display.setCurrent(reader);
    }

    protected void pauseApp() {
        store.save();
    }

    protected void destroyApp(boolean unconditional) throws MIDletStateChangeException {
        store.save();
    }

    Ink ink() {
        return ink;
    }

    Store store() {
        return store;
    }

    void showContents() {
        display.setCurrent(new ContentsCanvas(this, ink, reader.currentSurah()));
    }

    void showMenu() {
        display.setCurrent(new MenuCanvas(this, ink,
                store.hasBookmark(reader.currentSurah(), reader.currentAyah())));
    }

    void showBookmarks() {
        if (store.bookmarkCount() == 0) {
            reader.toast("\u0644\u0627 \u0639\u0644\u0627\u0645\u0627\u062a");
            display.setCurrent(reader);
            return;
        }
        display.setCurrent(new BookmarksCanvas(this, ink));
    }

    void backToReader() {
        display.setCurrent(reader);
    }

    void openSurah(int surah) {
        try {
            reader.show(reader.library().getScript(), surah, 0);
        } catch (IOException e) {
            problem = "open failed: " + e.getMessage();
        }
        display.setCurrent(reader);
    }

    void openBookmark(int index) {
        int surah = store.bookmarkSurah(index);
        int ayah = store.bookmarkAyah(index);
        try {
            reader.show(reader.library().getScript(), surah, 0);
            reader.jumpTo(reader.ayahLine(ayah));
        } catch (IOException e) {
            problem = "open failed: " + e.getMessage();
        }
        display.setCurrent(reader);
    }

    void menuChosen(int index) {
        if (index == MENU_BOOKMARK) {
            store.toggleBookmark(reader.currentSurah(), reader.currentAyah(),
                    reader.currentLine());
            store.save();
            reader.toast(store.hasBookmark(reader.currentSurah(), reader.currentAyah())
                    ? "\u0639\u064f\u0644\u0651\u0650\u0645\u064e\u062a\u0652"
                    : "\u0623\u064f\u0632\u0650\u064a\u0644\u064e\u062a\u0652");
            display.setCurrent(reader);
        } else if (index == MENU_CONTENTS) {
            showContents();
        } else if (index == MENU_BOOKMARKS) {
            showBookmarks();
        } else if (index == MENU_SCRIPT) {
            toggleScript();
        } else {
            display.setCurrent(new AboutCanvas(this, ink, problem));
        }
    }

    void toggleScript() {
        int other = reader.library().getScript() == Store.UTHMANI ? Store.SIMPLE : Store.UTHMANI;
        try {
            reader.show(other, reader.currentSurah(), reader.ayahLine(reader.currentAyah()));
            store.script = other;
            store.save();
        } catch (IOException e) {
            problem = "script failed: " + e.getMessage();
        }
        display.setCurrent(reader);
    }

    /** Position in the whole Quran by ayah, as a percentage with one decimal. */
    static String progress(int surah, int ayah) {
        int done = cumulative(surah) + ayah - 1;
        int tenths = done * 1000 / TOTAL_AYAHS;
        return (tenths / 10) + "." + (tenths % 10) + "%";
    }

    private static int cumulative(int surah) {
        int total = 0;
        for (int i = 0; i < surah - 1; i++) {
            total += Surahs.AYAHS[i];
        }
        return total;
    }

    private static final int TOTAL_AYAHS = countAyahs();

    private static int countAyahs() {
        int total = 0;
        for (int i = 0; i < Surahs.AYAHS.length; i++) {
            total += Surahs.AYAHS[i];
        }
        return total;
    }
}
