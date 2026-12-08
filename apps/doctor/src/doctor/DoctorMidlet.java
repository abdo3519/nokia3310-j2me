package doctor;

import java.io.IOException;
import java.io.InputStream;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Displayable;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
import javax.microedition.midlet.MIDlet;
import javax.microedition.midlet.MIDletStateChangeException;
import javax.microedition.rms.RecordStore;

import ar.BitmapFont;
import ar.TextCodec;
import ar.TextLayout;

/**
 * Minimal app that exercises exactly the paths the Quran reader uses, one at a
 * time, and reports after each one.
 *
 * The reader is 833 KB and its startup can fail for at least four unrelated
 * reasons: the atlas does not load, the heap is too small, drawRGB is not
 * implemented the way we assume, or the record store is broken. This app is
 * ~110 KB, so it installs quickly over Bluetooth, and it names the failing step
 * and the exception instead of leaving the handset to say "application error".
 */
public class DoctorMidlet extends MIDlet implements Runnable {

    private static final String STORE = "doctor";

    private DoctorCanvas canvas;
    private volatile boolean done;

    protected void startApp() throws MIDletStateChangeException {
        if (canvas == null) {
            canvas = new DoctorCanvas(this);
        }
        Display.getDisplay(this).setCurrent(canvas);
        if (!done) {
            Thread worker = new Thread(this);
            worker.start();
        }
    }

    protected void pauseApp() {
    }

    protected void destroyApp(boolean unconditional) throws MIDletStateChangeException {
    }

    public void run() {
        done = true;
        try {
            step("heap");
            Runtime runtime = Runtime.getRuntime();
            say("heap " + (runtime.freeMemory() / 1024) + "K free / "
                    + (runtime.totalMemory() / 1024) + "K total");

            step("atlas stream");
            int bytes = drain(getClass().getResourceAsStream("/atlas.bin"));
            say("atlas " + bytes + " bytes");
            say("after read " + (runtime.freeMemory() / 1024) + "K free");

            step("atlas parse");
            BitmapFont font = BitmapFont.load(getClass().getResourceAsStream("/atlas.bin"));
            say("em " + font.getEm() + " line " + font.getLineHeight()
                    + " asc " + font.getAscent());
            say("after parse " + (runtime.freeMemory() / 1024) + "K free");

            step("surah decode");
            TextCodec codec = TextCodec.open(getClass().getResourceAsStream("/q/alphabet.bin"),
                    getClass().getResourceAsStream("/q/0/s001.bin"));
            StringBuffer text = new StringBuffer(512);
            int value;
            while ((value = codec.read()) >= 0) {
                text.append((char) value);
            }
            codec.close();
            say("s001 " + text.length() + " chars");
            say("after decode " + (runtime.freeMemory() / 1024) + "K free");

            step("layout");
            TextLayout layout = new TextLayout(font, canvas.getWidth() - 8, 0);
            layout.setText(text.toString());
            say("lines " + layout.getLineCount() + " first ayah "
                    + layout.getAyah(0));
            say("missing " + layout.missingClusters() + " clusters");

            step("band draw");
            int step = layout.getLineStep();
            int[] band = new int[layout.getWidth() * step];
            layout.draw(band, 0, 0x1C1C1C);
            say("band " + layout.getWidth() + "x" + step + " ok");

            step("drawRGB into image");
            Image image = Image.createImage(240, 320);
            Graphics g = image.getGraphics();
            g.setColor(0xEFE6D0);
            g.fillRect(0, 0, 240, 320);
            g.drawRGB(band, 0, layout.getWidth(), 4, 8, layout.getWidth(), step, true);
            canvas.setProof(image);
            say("drawRGB " + layout.getWidth() + " wide ok");

            step("record store");
            RecordStore store = RecordStore.openRecordStore(STORE, true);
            byte[] payload = new byte[] {1, 2, 3, 4, 5, 6, 7, 8};
            int id = store.addRecord(payload, 0, payload.length);
            byte[] back = store.getRecord(id);
            store.deleteRecord(id);
            store.closeRecordStore();
            RecordStore.deleteRecordStore(STORE);
            say("rms " + back.length + " bytes ok");

            step("done");
            say("ALL STEPS PASSED");
        } catch (Throwable t) {
            fail(t);
        }
        canvas.repaint();
    }

    private static int drain(InputStream in) throws IOException {
        if (in == null) {
            throw new IOException("resource missing");
        }
        byte[] buffer = new byte[2048];
        int total = 0;
        int read;
        while ((read = in.read(buffer)) > 0) {
            total += read;
        }
        in.close();
        return total;
    }

    void fail(Throwable error) {
        say("FAILED at: " + canvas.step());
        say(error.getClass().getName());
        if (error.getMessage() != null) {
            say(error.getMessage());
        }
        StackTraceElement[] frames = error.getStackTrace();
        for (int i = 0; i < frames.length && i < 4; i++) {
            String name = frames[i].getClassName();
            int dot = name.lastIndexOf('.');
            if (dot >= 0) {
                name = name.substring(dot + 1);
            }
            say(" " + name + "." + frames[i].getMethodName()
                    + ":" + frames[i].getLineNumber());
        }
    }

    private void step(String name) {
        canvas.setStep(name);
        say(">> " + name);
    }

    private void say(String line) {
        canvas.say(line);
        canvas.repaintNow();
    }

    Displayable canvas() {
        return canvas;
    }

    static Font screenFont() {
        return Font.getFont(Font.FACE_MONOSPACE, Font.STYLE_PLAIN, Font.SIZE_SMALL);
    }

    static Display displayOf(MIDlet midlet) {
        return Display.getDisplay(midlet);
    }
}

/** Scrolling ASCII log plus, at the bottom, a rendered proof image. */
final class DoctorCanvas extends Canvas {

    private static final int WIDTH = 240;
    private static final int HEIGHT = 320;

    private final DoctorMidlet app;
    private final Font font;
    private final StringBuffer log;
    private String step = "start";
    private Image proof;

    DoctorCanvas(DoctorMidlet app) {
        this.app = app;
        this.font = DoctorMidlet.screenFont();
        this.log = new StringBuffer();
        setFullScreenMode(true);
    }

    void setStep(String name) {
        step = name;
    }

    String step() {
        return step;
    }

    synchronized void say(String line) {
        log.append(line).append('\n');
    }

    void setProof(Image image) {
        proof = image;
    }

    void repaintNow() {
        repaint();
        serviceRepaints();
    }

    protected void paint(Graphics g) {
        int width = getWidth();
        int height = getHeight();
        g.setColor(0xFFFFFF);
        g.fillRect(0, 0, width, height);
        g.setColor(0x000000);
        g.setFont(font);
        int lineHeight = font.getHeight();
        int lines = log.length() == 0 ? 0 : countLines();
        int maxLines = (height - 4) / lineHeight;
        int first = Math.max(0, lines - maxLines);
        int y = 2;
        int seen = 0;
        String text = log.toString();
        int start = 0;
        for (int i = 0; i <= text.length(); i++) {
            if (i == text.length() || text.charAt(i) == '\n') {
                if (seen >= first) {
                    g.drawString(text.substring(start, i), 1, y, Graphics.TOP | Graphics.LEFT);
                    y += lineHeight;
                    if (y + lineHeight > height) {
                        break;
                    }
                }
                seen++;
                start = i + 1;
            }
        }
    }

    private int countLines() {
        String text = log.toString();
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                count++;
            }
        }
        return count;
    }

    protected void keyPressed(int key) {
        // Keep the log on screen: the reason for the visit is reading it.
    }
}
