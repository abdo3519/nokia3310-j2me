package quran;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

/**
 * A scrolling list drawn with the bitmap font, so Arabic names work without
 * relying on the handset's own text support.
 */
abstract class ListCanvas extends Canvas {

    static final int PAPER = 0xEFE6D0;
    static final int INK = 0x1C1C1C;
    static final int HIGHLIGHT = 0x1B4D3E;
    static final int BAR = 0xE0D5BC;

    private final Ink ink;
    private final Font small;
    private String title;
    private String[] items;
    private int selected;
    private int top;

    ListCanvas(Ink ink) {
        this.ink = ink;
        this.small = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        setFullScreenMode(true);
    }

    void setItems(String title, String[] items, int selected) {
        this.title = title;
        this.items = items;
        this.selected = Math.max(0, Math.min(selected, items.length - 1));
        this.top = 0;
        clampScroll();
        repaint();
    }

    void select(int index) {
        selected = Math.max(0, Math.min(index, items.length - 1));
        clampScroll();
    }

    int selected() {
        return selected;
    }

    abstract void chosen(int index);

    abstract void dismissed();

    private int header() {
        return ink.step() + 6;
    }

    private int footer() {
        return small.getHeight() + 4;
    }

    private int visible() {
        return Math.max(1, (getHeight() - header() - footer()) / ink.step());
    }

    private int screenWidth() {
        int width = getWidth();
        return width < 60 ? 240 : width;
    }

    private void clampScroll() {
        if (selected < top) {
            top = selected;
        }
        if (selected >= top + visible()) {
            top = selected - visible() + 1;
        }
        if (top < 0) {
            top = 0;
        }
    }

    protected void paint(Graphics g) {
        int width = screenWidth();
        int height = getHeight();
        g.setColor(PAPER);
        g.fillRect(0, 0, width, height);

        g.setColor(BAR);
        g.fillRect(0, 0, width, header());
        ink.text(g, title == null ? "" : title, 2, INK, BAR);

        int step = ink.step();
        int first = top;
        for (int i = 0; i < visible() && first + i < items.length; i++) {
            int index = first + i;
            int y = header() + i * step;
            if (index == selected) {
                g.setColor(HIGHLIGHT);
                g.fillRect(0, y, width, step);
                ink.line(g, ink.layout(items[index]), 0, y, PAPER, HIGHLIGHT);
            } else {
                ink.line(g, ink.layout(items[index]), 0, y, INK, PAPER);
            }
        }

        g.setColor(BAR);
        g.fillRect(0, height - footer(), width, footer());
        g.setColor(INK);
        g.setFont(small);
        g.drawString((selected + 1) + "/" + items.length, 3,
                height - footer() + 1, Graphics.TOP | Graphics.LEFT);
    }

    protected void keyPressed(int key) {
        int action = getGameAction(key);
        if (action == Canvas.UP) {
            selected--;
        } else if (action == Canvas.DOWN) {
            selected++;
        } else if (action == Canvas.LEFT) {
            selected -= visible();
        } else if (action == Canvas.RIGHT) {
            selected += visible();
        } else if (action == Canvas.FIRE || key == Canvas.KEY_NUM5) {
            chosen(selected);
            return;
        } else if (key == Canvas.KEY_NUM0) {
            dismissed();
            return;
        } else {
            return;
        }
        if (selected < 0) {
            selected = 0;
        }
        if (selected >= items.length) {
            selected = items.length - 1;
        }
        clampScroll();
        repaint();
    }
}
