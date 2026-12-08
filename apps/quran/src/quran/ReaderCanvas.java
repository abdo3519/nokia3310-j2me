package quran;

import java.io.IOException;
import java.util.Timer;
import java.util.TimerTask;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

import ar.BitmapFont;
import ar.TextLayout;

/**
 * The reading screen.
 *
 * One key scrolls one line and one key turns a page, which is how a phone of
 * this size is actually read: the eye stays on a line, then the page jumps.
 * Switching script keeps the reader on the same ayah, not the same line, since
 * the two scripts wrap differently.
 */
final class ReaderCanvas extends Canvas {

    private static final int PAPER = 0xEFE6D0;
    private static final int INK = 0x1C1C1C;
    private static final int BAR = 0xE0D5BC;
    private static final int HIGHLIGHT = 0x1B4D3E;

    private final QuranMidlet app;
    private final Store store;
    private final BitmapFont font;
    private final Font small;
    private final Library library;

    private Ink ink;
    private int top;
    private int visible;
    private String title = "";
    private String toast;
    private Timer timer;
    private int savedAyah;

    ReaderCanvas(QuranMidlet app, Store store, BitmapFont font) {
        this.app = app;
        this.store = store;
        this.font = font;
        this.small = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        setFullScreenMode(true);
        this.ink = new Ink(font, screenWidth());
        this.library = new Library(font, ink.contentWidth());
    }

    /**
     * Screen width, with a floor.
     *
     * A MIDlet may be constructed before the handset has decided on a display
     * size, and some firmwares answer 0 there. Allocating a band from that
     * gives a negative array length, which kills the app during startup with a
     * message the user cannot act on.
     */
    private int screenWidth() {
        int width = getWidth();
        return width < 60 ? 240 : width;
    }

    Ink ink() {
        return ink;
    }

    Library library() {
        return library;
    }

    int contentWidth() {
        return ink.contentWidth();
    }

    void show(int script, int surah, int line) throws IOException {
        library.open(script, surah);
        top = Math.max(0, line);
        measure();
        updateTitle();
        savedAyah = currentAyah();
    }

    private void updateTitle() {
        String scriptName = library.getScript() == Store.UTHMANI
                ? "\u0639\u062b\u0645\u0627\u0646\u064a" : "\u0625\u0645\u0644\u0627\u0626\u064a";
        title = library.getName() + " \u00b7 " + scriptName;
    }

    private TextLayout body() {
        return library.getLayout();
    }

    private int header() {
        return ink.step() + 4;
    }

    private int footer() {
        return small.getHeight() + 4;
    }

    private void measure() {
        visible = Math.max(1, (getHeight() - header() - footer()) / ink.step());
        clamp();
    }

    private void clamp() {
        int lines = body() == null ? 0 : body().getLineCount();
        int last = Math.max(0, lines - visible);
        if (top > last) {
            top = last;
        }
        if (top < 0) {
            top = 0;
        }
    }

    int currentLine() {
        return top;
    }

    int currentAyah() {
        return body() == null ? 1 : body().getAyah(top);
    }

    int currentSurah() {
        return library.getSurah();
    }

    int ayahLine(int ayah) {
        return body() == null ? 0 : body().lineOfAyah(ayah);
    }

    void jumpTo(int line) {
        top = line;
        clamp();
        remember();
        repaint();
    }

    void scroll(int lines) {
        top += lines;
        clamp();
        remember();
        repaint();
    }

    void toast(String message) {
        toast = message;
        if (timer != null) {
            timer.cancel();
        }
        timer = new Timer();
        timer.schedule(new TimerTask() {
            public void run() {
                toast = null;
                repaint();
            }
        }, 1400);
    }

    private void remember() {
        store.surah = library.getSurah();
        store.line = top;
        store.script = library.getScript();
        int ayah = currentAyah();
        if (ayah != savedAyah) {
            // Save when the ayah changes rather than on every line: it keeps the
            // resume point honest even if the phone kills the MIDlet without
            // calling pauseApp, without writing flash on every keypress.
            savedAyah = ayah;
            store.save();
        }
    }

    protected void paint(Graphics g) {
        try {
            paintPage(g);
        } catch (Throwable t) {
            app.fail(t, "drawing");
        }
    }

    private void paintPage(Graphics g) {
        int width = screenWidth();
        int height = getHeight();
        if (width != ink.width()) {
            // Only reachable if the handset reports a different screen size than
            // at construction; the surah then has to be laid out again.
            ink = new Ink(font, width);
            library.setWidth(ink.contentWidth());
            try {
                library.open(library.getScript(), library.getSurah());
            } catch (IOException e) {
                // keep the old layout rather than blanking the screen
            }
            measure();
        }
        g.setColor(PAPER);
        g.fillRect(0, 0, width, height);

        g.setColor(BAR);
        g.fillRect(0, 0, width, header());
        ink.text(g, title, 2, INK, BAR);

        TextLayout layout = body();
        if (layout != null) {
            int step = ink.step();
            for (int i = 0; i < visible; i++) {
                int line = top + i;
                if (line >= layout.getLineCount()) {
                    break;
                }
                ink.line(g, layout, line, header() + i * step, INK, PAPER);
            }
        }

        int barTop = height - footer();
        g.setColor(BAR);
        g.fillRect(0, barTop, width, footer());
        if (toast != null) {
            ink.text(g, toast, barTop - ink.step(), INK, PAPER);
        }
        g.setColor(INK);
        g.setFont(small);
        int ayah = currentAyah();
        int total = Surahs.AYAHS[library.getSurah() - 1];
        g.drawString(ayah + "/" + total, 3, barTop + 1, Graphics.TOP | Graphics.LEFT);
        g.drawString(QuranMidlet.progress(library.getSurah(), ayah), width - 3, barTop + 1,
                Graphics.TOP | Graphics.RIGHT);
    }

    protected void keyPressed(int key) {
        try {
            handleKey(key);
        } catch (Throwable t) {
            app.fail(t, "key handling");
        }
    }

    private void handleKey(int key) {
        int action = getGameAction(key);
        if (action == Canvas.UP) {
            scroll(-1);
        } else if (action == Canvas.DOWN) {
            scroll(1);
        } else if (action == Canvas.LEFT) {
            scroll(-visible);
        } else if (action == Canvas.RIGHT) {
            scroll(visible);
        } else if (action == Canvas.FIRE || key == Canvas.KEY_NUM5) {
            app.showMenu();
        } else if (key == Canvas.KEY_STAR) {
            app.toggleScript();
        } else if (key == Canvas.KEY_POUND) {
            app.showContents();
        }
    }

    protected void keyRepeated(int key) {
        int action = getGameAction(key);
        if (action == Canvas.UP || action == Canvas.DOWN
                || action == Canvas.LEFT || action == Canvas.RIGHT) {
            keyPressed(key);
        }
    }

    protected void sizeChanged(int width, int height) {
        ink = new Ink(font, width);
        library.setWidth(ink.contentWidth());
        measure();
    }
}
