package quran;

import javax.microedition.lcdui.Graphics;

import ar.BitmapFont;
import ar.TextLayout;

/**
 * Draws Arabic lines onto the screen.
 *
 * Each line is composed into one ARGB band and pushed with a single drawRGB,
 * because per-glyph drawRGB calls are what makes naive J2ME text crawl: this
 * way a full screen of text costs one call per line instead of one per cluster.
 *
 * The band is allocated once and reused, so the cost is fixed at one line of
 * pixels rather than one screen of them.
 */
final class Ink {

    private static final int MARGIN = 4;

    private final BitmapFont font;
    private final int width;
    private final int content;
    private final int step;
    private final int[] band;

    Ink(BitmapFont font, int width) {
        this.font = font;
        this.width = width;
        this.content = width - MARGIN * 2;
        this.step = font.getAbove() + font.getBelow() + 1;
        this.band = new int[content * step];
    }

    int step() {
        return step;
    }

    /** Full screen width, which is what the bars are drawn across. */
    int width() {
        return width;
    }

    /** Text width between the margins; layouts must use this, not width(). */
    int contentWidth() {
        return content;
    }

    BitmapFont font() {
        return font;
    }

    /** Lays out one line of text; the result keeps its own metrics. */
    TextLayout layout(String text) {
        TextLayout layout = new TextLayout(font, content, step);
        layout.setText(text);
        return layout;
    }

    void line(Graphics g, TextLayout layout, int index, int y, int ink, int paper) {
        if (index < 0 || index >= layout.getLineCount()) {
            return;
        }
        for (int i = 0; i < band.length; i++) {
            band[i] = paper;
        }
        layout.draw(band, index, ink);
        g.drawRGB(band, 0, content, MARGIN, y, content, step, false);
    }

    /** Draws a single line of text, right aligned, in the given colours. */
    void text(Graphics g, String text, int y, int ink, int paper) {
        line(g, layout(text), 0, y, ink, paper);
    }
}
