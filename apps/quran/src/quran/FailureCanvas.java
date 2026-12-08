package quran;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;

/**
 * The screen you hope never to see: why the app could not start.
 *
 * Drawn with the handset's own font, because the thing that broke may well be
 * the bitmap text engine. Shows the step that was reached, the exception, and
 * the top of the stack, which is usually enough to fix the bug without another
 * Bluetooth install.
 */
final class FailureCanvas extends Canvas {

    private static final int BACKGROUND = 0xFFFFFF;
    private static final int INK = 0x000000;

    private final String[] lines;
    private final Font font;

    FailureCanvas(String version, Throwable error) {
        this.font = Font.getFont(Font.FACE_MONOSPACE, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        this.lines = describe(version, error);
        setFullScreenMode(true);
    }

    private static String[] describe(String version, Throwable error) {
        String[] scratch = new String[24];
        int count = 0;
        scratch[count++] = version + " failed";
        scratch[count++] = "step: " + Trace.step();
        Runtime runtime = Runtime.getRuntime();
        scratch[count++] = "mem: " + (runtime.freeMemory() / 1024) + "K free "
                + (runtime.totalMemory() / 1024) + "K total";
        if (error != null) {
            scratch[count++] = clip(error.getClass().getName());
            if (error.getMessage() != null) {
                scratch[count++] = clip(error.getMessage());
            }
            StackTraceElement[] frames = error.getStackTrace();
            for (int i = 0; i < frames.length && count < scratch.length; i++) {
                String frame = frames[i].getClassName();
                int dot = frame.lastIndexOf('.');
                if (dot >= 0) {
                    frame = frame.substring(dot + 1);
                }
                scratch[count++] = clip(" " + frame + "." + frames[i].getMethodName()
                        + ":" + frames[i].getLineNumber());
            }
        }
        String[] out = new String[count];
        System.arraycopy(scratch, 0, out, 0, count);
        return out;
    }

    private static String clip(String text) {
        return text.length() <= 30 ? text : text.substring(0, 30);
    }

    protected void paint(Graphics g) {
        int width = getWidth();
        int height = getHeight();
        g.setColor(BACKGROUND);
        g.fillRect(0, 0, width, height);
        g.setColor(INK);
        g.setFont(font);
        int y = 2;
        int step = font.getHeight();
        for (int i = 0; i < lines.length && y + step <= height; i++) {
            g.drawString(lines[i], 1, y, Graphics.TOP | Graphics.LEFT);
            y += step;
        }
    }

    protected void keyPressed(int key) {
        // Nothing to do: the screen stays until the app is closed, so the text
        // can be photographed rather than vanishing on a stray keypress.
    }
}
