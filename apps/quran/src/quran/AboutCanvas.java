package quran;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

/**
 * Version and build facts, plus whatever went wrong at startup.
 *
 * Deliberately plain ASCII in the device font: this is the screen you look at
 * when the Arabic engine is the thing that failed.
 */
final class AboutCanvas extends Canvas {

    private final QuranMidlet app;
    private final String problem;
    private final Font font;

    AboutCanvas(QuranMidlet app, Ink ink, String problem) {
        this.app = app;
        this.problem = problem;
        this.font = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        setFullScreenMode(true);
    }

    protected void paint(Graphics g) {
        int width = getWidth();
        int height = getHeight();
        g.setColor(ListCanvas.PAPER);
        g.fillRect(0, 0, width, height);
        g.setColor(ListCanvas.INK);
        g.setFont(font);
        int y = 8;
        g.drawString("3310 Quran " + QuranMidlet.VERSION, 6, y, Graphics.TOP | Graphics.LEFT);
        y += font.getHeight() + 2;
        g.drawString("Amiri bitmap text, 2 scripts", 6, y, Graphics.TOP | Graphics.LEFT);
        y += font.getHeight() + 2;
        Runtime runtime = Runtime.getRuntime();
        g.drawString("heap " + (runtime.freeMemory() / 1024) + "K free of "
                + (runtime.totalMemory() / 1024) + "K", 6, y, Graphics.TOP | Graphics.LEFT);
        y += font.getHeight() + 2;
        g.drawString("Keys: up/down line, 4/6 page", 6, y, Graphics.TOP | Graphics.LEFT);
        y += font.getHeight() + 2;
        g.drawString("* script  # contents  fire menu", 6, y, Graphics.TOP | Graphics.LEFT);
        y += font.getHeight() + 6;
        if (problem != null) {
            g.drawString(clip("problem: " + problem), 6, y, Graphics.TOP | Graphics.LEFT);
        }
    }

    private String clip(String text) {
        return text.length() <= 34 ? text : text.substring(0, 34);
    }

    protected void keyPressed(int key) {
        app.backToReader();
    }
}
