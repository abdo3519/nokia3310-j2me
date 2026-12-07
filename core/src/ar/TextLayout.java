package ar;

/**
 * Word wrapping and drawing for Arabic text, shared by the reader and the
 * on-device adhkar screens.
 *
 * Lines are filled left to right with logical words, then each finished line is
 * shaped and drawn right to left, because {@link ArabicShaper} returns cells in
 * visual order. Wrapping therefore follows the text, not the pixels.
 *
 * Text uses {@link #AYAH} to start an ayah marker: the digits that follow it
 * become a token of their own, so a marker never gets separated from its ayah
 * number by a line break.
 */
public final class TextLayout {

    public static final char AYAH = '\u0000';

    private final BitmapFont font;
    private final int width;
    private final int lineStep;
    private final int spaceWidth;

    private String[] tokens = new String[128];
    private int[] measures = new int[128];
    private int tokenCount;

    private int[] lines = new int[64];
    private int lineCount;

    /**
     * @param lineStep vertical pitch in pixels, or 0 to use the atlas envelope,
     *                 which is the pitch that clips nothing.
     */
    public TextLayout(BitmapFont font, int width, int lineStep) {
        this.font = font;
        this.width = width;
        this.lineStep = lineStep > 0 ? lineStep : font.getAbove() + font.getBelow() + 1;
        this.spaceWidth = measure(" ");
    }

    public int getWidth() {
        return width;
    }

    public void setText(String text) {
        tokenCount = 0;
        lineCount = 0;
        int i = 0;
        while (i < text.length()) {
            char ch = text.charAt(i);
            if (ch == AYAH) {
                i++;
                StringBuffer marker = new StringBuffer("(");
                while (i < text.length()) {
                    char digit = text.charAt(i);
                    if (digit < '0' || digit > '9') {
                        break;
                    }
                    marker.append(digit);
                    i++;
                }
                marker.append(')');
                add(marker.toString());
            } else if (ch == ' ') {
                i++;
            } else {
                int start = i;
                while (i < text.length() && text.charAt(i) != ' ' && text.charAt(i) != AYAH) {
                    i++;
                }
                add(text.substring(start, i));
            }
        }
        wrap();
    }

    public int getLineCount() {
        return lineCount;
    }

    public int getLineStep() {
        return lineStep;
    }

    public int getHeight() {
        return lineCount * lineStep;
    }

    public int getLineWidth(int line) {
        int first = lines[line * 2];
        int last = lines[line * 2 + 1];
        int total = 0;
        for (int i = first; i <= last; i++) {
            total += measures[i];
            if (i > first) {
                total += spaceWidth;
            }
        }
        return total;
    }

    /**
     * Compose one line into an ARGB band.
     *
     * The band must be exactly {@link #getWidth()} wide and {@link #getLineStep()}
     * tall; it is the line's own clip box, so no ink escapes it and the caller
     * can blit it straight to the screen.
     */
    public void draw(int[] band, int line, int color) {
        if (line < 0 || line >= lineCount) {
            return;
        }
        int baseline = font.getAbove();
        int first = lines[line * 2];
        int last = lines[line * 2 + 1];
        StringBuffer text = new StringBuffer();
        for (int i = first; i <= last; i++) {
            if (i > first) {
                text.append(' ');
            }
            text.append(tokens[i]);
        }
        ArabicShaper.Cell[] cells = ArabicShaper.shape(text.toString());
        int x = width - lineWidth(cells);
        for (int i = 0; i < cells.length; i++) {
            ArabicShaper.Cell cell = cells[i];
            int cluster = font.lookup(cell.glyph, cell.marks, cell.markCount);
            font.draw(band, width, x, baseline, cluster, color);
            x += font.advance(cluster);
        }
    }

    private int lineWidth(ArabicShaper.Cell[] cells) {
        int total = 0;
        for (int i = 0; i < cells.length; i++) {
            int cluster = font.lookup(cells[i].glyph, cells[i].marks, cells[i].markCount);
            total += font.advance(cluster);
        }
        return total;
    }

    private int measure(String text) {
        ArabicShaper.Cell[] cells = ArabicShaper.shape(text);
        return lineWidth(cells);
    }

    private void add(String token) {
        if (tokenCount == tokens.length) {
            String[] wider = new String[tokens.length * 2];
            int[] widerMeasures = new int[tokens.length * 2];
            System.arraycopy(tokens, 0, wider, 0, tokens.length);
            System.arraycopy(measures, 0, widerMeasures, 0, measures.length);
            tokens = wider;
            measures = widerMeasures;
        }
        tokens[tokenCount] = token;
        measures[tokenCount] = measure(token);
        tokenCount++;
    }

    private void wrap() {
        int first = 0;
        while (first < tokenCount) {
            int used = measures[first];
            int last = first;
            while (last + 1 < tokenCount && used + spaceWidth + measures[last + 1] <= width) {
                last++;
                used += spaceWidth + measures[last];
            }
            addLine(first, last);
            first = last + 1;
        }
        if (tokenCount == 0) {
            addLine(0, -1);
        }
    }

    private void addLine(int first, int last) {
        if (lineCount * 2 + 1 >= lines.length) {
            int[] wider = new int[lines.length * 2];
            System.arraycopy(lines, 0, wider, 0, lines.length);
            lines = wider;
        }
        lines[lineCount * 2] = first;
        lines[lineCount * 2 + 1] = last;
        lineCount++;
    }
}
