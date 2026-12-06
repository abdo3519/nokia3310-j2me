package probe;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Vector;

import javax.microedition.lcdui.Canvas;
import javax.microedition.lcdui.Display;
import javax.microedition.lcdui.Font;
import javax.microedition.lcdui.Graphics;
import javax.microedition.lcdui.Image;
import javax.microedition.midlet.MIDlet;
import javax.microedition.rms.RecordStore;

/**
 * Hardware probe. Everything the downstream Quran/Azkar work depends on is
 * measured here instead of guessed: canvas size, real heap, whether the device
 * font can draw Arabic, RMS, PNG alpha and drawRGB.
 *
 * Written in Java 1.4 style on purpose (no generics, no enhanced for) so the
 * same source compiles with the old WTK toolchain and with a modern JDK.
 */
public class ProbeCanvas extends Canvas {

    private static final String BASMALA =
            "\u0628\u0633\u0645 \u0627\u0644\u0644\u0647 \u0627\u0644\u0631\u062d\u0645\u0646 \u0627\u0644\u0631\u062d\u064a\u0645";
    private static final String LETTERS =
            "\u0628 \u062a \u062b \u062c \u062d \u062e \u062f \u0630";
    private static final int KEY_5 = 53;

    private final MIDlet midlet;
    private final Vector lines = new Vector();
    private final Font small;
    private final Font medium;
    private final Font large;
    private byte[] arabicBytes;
    private Image arabicStrip;
    private boolean fullscreen;
    private boolean reportReady;
    private int view;
    private int top;
    private int lastKey;
    private int lastAction;
    private int repeats;

    public ProbeCanvas(MIDlet midlet) {
        this.midlet = midlet;
        small = Font.getFont(Font.FACE_MONOSPACE, Font.STYLE_PLAIN, Font.SIZE_SMALL);
        medium = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_PLAIN, Font.SIZE_MEDIUM);
        large = Font.getFont(Font.FACE_SYSTEM, Font.STYLE_BOLD, Font.SIZE_LARGE);
        try {
            setFullScreenMode(true);
            fullscreen = true;
        } catch (Throwable t) {
            fullscreen = false;
        }
        arabicBytes = readResource("/arabic.png");
        if (arabicBytes != null) {
            try {
                arabicStrip = Image.createImage(arabicBytes, 0, arabicBytes.length);
            } catch (Throwable t) {
                arabicStrip = null;
            }
        }
    }

    protected void showNotify() {
        if (!reportReady) {
            reportReady = true;
            buildReport();
        }
    }

    // ---------------------------------------------------------------- report

    private void buildReport() {
        lines.removeAllElements();
        try {
            section("DEVICE");
            kv("canvas", getWidth() + "x" + getHeight());
            kv("fullscreen", fullscreen ? "yes" : "no");
            kv("platform", prop("microedition.platform"));
            kv("config", prop("microedition.configuration"));
            kv("profiles", prop("microedition.profiles"));
            kv("locale", prop("microedition.locale"));
            kv("encoding", prop("microedition.encoding"));
            kv("vendor", prop("java.vendor"));
            kv("java", prop("java.version"));

            section("FONTS");
            kv("height", small.getHeight() + " / " + medium.getHeight() + " / " + large.getHeight());
            kv("latin w", String.valueOf(small.stringWidth("Nokia 3310")));
            kv("arabic w", String.valueOf(small.stringWidth(BASMALA)));
            kv("arabic ch", small.charWidth('\u0628') + " / " + small.charWidth((char) 0xFE91));
            kv("png strip", arabicStrip == null ? "FAIL" : arabicStrip.getWidth() + "x" + arabicStrip.getHeight());

            section("OPTIONAL APIS");
            cls("JSR-75 file", "javax.microedition.io.file.FileConnection");
            cls("JSR-135 media", "javax.microedition.media.Manager");
            cls("JSR-120 sms", "javax.wireless.messaging.MessageConnection");
            cls("JSR-82 bt", "javax.bluetooth.LocalDevice");
            cls("Nokia UI", "com.nokia.mid.ui.DirectUtils");
            cls("Nokia vibrate", "com.nokia.mid.ui.DeviceControl");
            cls("Nokia FullCanvas", "com.nokia.mid.ui.FullCanvas");
            kv("pointer", hasPointerEvents() ? "yes" : "no");
            kv("repeats", hasRepeatEvents() ? "yes" : "no");

            section("DISPLAY");
            try {
                Display d = Display.getDisplay(midlet);
                kv("colors", String.valueOf(d.numColors()));
                kv("isColor", d.isColor() ? "yes" : "no");
            } catch (Throwable t) {
                kv("colors", "n/a");
            }

            section("MEMORY");
            readHeap();
            kv("total", kb(Runtime.getRuntime().totalMemory()));
            try {
                kv("max", kb(Runtime.getRuntime().maxMemory()));
            } catch (Throwable t) {
                kv("max", "n/a");
            }

            section("STORAGE");
            testRms();

            section("GRAPHICS");
            testPng();
            testDrawRgb();
        } catch (Throwable t) {
            add("");
            add("REPORT ERROR: " + shortName(t));
        }
    }

    private void readHeap() {
        Runtime rt = Runtime.getRuntime();
        kv("heap now", kb(rt.freeMemory()) + " free of " + kb(rt.totalMemory()));
    }

    private static String kb(long bytes) {
        return (bytes / 1024) + "k";
    }

    private void testRms() {
        RecordStore rs = null;
        String result;
        try {
            rs = RecordStore.openRecordStore("probe", true);
            byte[] data = new byte[32];
            for (int i = 0; i < data.length; i++) {
                data[i] = (byte) i;
            }
            int id = rs.addRecord(data, 0, data.length);
            byte[] back = rs.getRecord(id);
            boolean ok = back.length == data.length;
            for (int i = 0; ok && i < data.length; i++) {
                ok = back[i] == data[i];
            }
            result = (ok ? "OK " : "MISMATCH ") + rs.getSize() + "b";
        } catch (Throwable t) {
            result = "FAIL " + shortName(t);
        } finally {
            try {
                if (rs != null) {
                    rs.closeRecordStore();
                }
            } catch (Throwable t) {
            }
            try {
                RecordStore.deleteRecordStore("probe");
            } catch (Throwable t) {
            }
        }
        kv("rms", result);
    }

    private void testPng() {
        if (arabicBytes == null) {
            kv("png", "no asset");
            return;
        }
        try {
            Image im = Image.createImage(arabicBytes, 0, arabicBytes.length);
            kv("png decode", im.getWidth() + "x" + im.getHeight() + " " + arabicBytes.length + "b");
            int[] row = new int[im.getWidth()];
            im.getRGB(row, 0, im.getWidth(), 0, 0, im.getWidth(), 1);
            int alpha = 0;
            for (int i = 0; i < row.length; i++) {
                alpha |= row[i] >>> 24;
            }
            kv("png alpha", alpha == 255 ? "opaque" : "supported");
        } catch (Throwable t) {
            kv("png decode", "FAIL " + shortName(t));
        }
    }

    private void testDrawRgb() {
        try {
            Image im = Image.createImage(8, 8);
            Graphics g = im.getGraphics();
            int[] px = new int[64];
            for (int i = 0; i < px.length; i++) {
                px[i] = 0x00FF0000 | ((i * 4) << 8) | i;
            }
            g.drawRGB(px, 0, 8, 0, 0, 8, 8, true);
            int[] back = new int[64];
            im.getRGB(back, 0, 8, 0, 0, 8, 8);
            int diff = 0;
            for (int i = 0; i < px.length; i++) {
                if (back[i] != px[i]) {
                    diff++;
                }
            }
            kv("drawRGB", diff == 0 ? "OK exact" : "diff " + diff + "/64");
        } catch (Throwable t) {
            kv("drawRGB", "FAIL " + shortName(t));
        }
    }

    private void cls(String label, String className) {
        String result;
        try {
            Class.forName(className);
            result = "yes";
        } catch (Throwable t) {
            result = "no";
        }
        kv(label, result);
    }

    private static String prop(String key) {
        try {
            String value = System.getProperty(key);
            return value == null ? "-" : value;
        } catch (Throwable t) {
            return "!";
        }
    }

    private static String shortName(Throwable t) {
        String name = t.getClass().getName();
        int dot = name.lastIndexOf('.');
        return dot >= 0 ? name.substring(dot + 1) : name;
    }

    // ------------------------------------------------------------- rendering

    private void section(String title) {
        add("");
        add("== " + title);
    }

    private void kv(String key, String value) {
        StringBuffer sb = new StringBuffer(key);
        while (sb.length() < 10) {
            sb.append(' ');
        }
        add(sb.toString() + value);
    }

    private void add(String text) {
        if (text == null) {
            text = "";
        }
        int maxWidth = Math.max(120, getWidth() - 6);
        String remaining = text;
        while (remaining.length() > 0) {
            int fit = remaining.length();
            while (fit > 0 && small.stringWidth(remaining.substring(0, fit)) > maxWidth) {
                fit--;
            }
            if (fit <= 0) {
                fit = 1;
            }
            if (fit < remaining.length()) {
                int space = remaining.lastIndexOf(' ', fit);
                if (space > 0) {
                    fit = space;
                }
            }
            lines.addElement(remaining.substring(0, fit).trim());
            remaining = remaining.substring(fit).trim();
        }
    }

    protected void paint(Graphics g) {
        int w = getWidth();
        int h = getHeight();
        g.setColor(0x000000);
        g.fillRect(0, 0, w, h);
        if (view == 0) {
            paintReport(g, w, h);
        } else if (view == 1) {
            paintKeys(g, w, h);
        } else {
            paintArabic(g, w, h);
        }
    }

    private void paintReport(Graphics g, int w, int h) {
        int bar = small.getHeight() + 2;
        g.setFont(small);
        g.setColor(0x004422);
        g.fillRect(0, 0, w, bar);
        g.setColor(0x66FF99);
        g.drawString("3310 PROBE", 3, 1, Graphics.TOP | Graphics.LEFT);
        g.drawString("1/3", w - 3, 1, Graphics.TOP | Graphics.RIGHT);

        int y0 = bar + 3;
        int y1 = h - small.getHeight() - 2;
        int lh = small.getHeight() + 1;
        int visible = (y1 - y0) / lh;
        int maxTop = lines.size() - visible;
        if (maxTop < 0) {
            maxTop = 0;
        }
        if (top > maxTop) {
            top = maxTop;
        }
        if (top < 0) {
            top = 0;
        }

        g.setColor(0xCCFFCC);
        for (int i = 0; i < visible && top + i < lines.size(); i++) {
            g.drawString((String) lines.elementAt(top + i), 3, y0 + i * lh,
                    Graphics.TOP | Graphics.LEFT);
        }

        if (lines.size() > visible) {
            int track = y1 - y0;
            int thumb = Math.max(6, track * visible / lines.size());
            int ty = y0 + (track - thumb) * top / Math.max(1, maxTop);
            g.setColor(0x225522);
            g.fillRect(w - 3, y0, 2, track);
            g.setColor(0x66FF99);
            g.fillRect(w - 3, ty, 2, thumb);
        }

        g.setColor(0x004422);
        g.fillRect(0, h - small.getHeight() - 1, w, small.getHeight() + 1);
        g.setColor(0x99FFBB);
        g.drawString("< > view   ^ v scroll   5 heap", 2, h - small.getHeight(),
                Graphics.TOP | Graphics.LEFT);
    }

    private void paintArabic(Graphics g, int w, int h) {
        int y = 6;
        g.setFont(large);
        g.setColor(0xFFFFFF);
        g.drawString(BASMALA, w / 2, y, Graphics.TOP | Graphics.HCENTER);
        y += large.getHeight() + 3;

        g.setFont(medium);
        g.drawString(LETTERS, w / 2, y, Graphics.TOP | Graphics.HCENTER);
        y += medium.getHeight() + 4;

        g.setFont(small);
        g.setColor(0x88FF99);
        g.drawString("device font above", 4, y, Graphics.TOP | Graphics.LEFT);
        y += small.getHeight() + 6;

        if (arabicStrip != null) {
            g.setColor(0x336633);
            g.drawRect(w / 2 - arabicStrip.getWidth() / 2 - 1, y - 1,
                    arabicStrip.getWidth() + 1, arabicStrip.getHeight() + 1);
            g.drawImage(arabicStrip, w / 2, y, Graphics.TOP | Graphics.HCENTER);
            y += arabicStrip.getHeight() + 4;
            g.setColor(0x88FF99);
            g.drawString("bitmap font below", 4, y, Graphics.TOP | Graphics.LEFT);
        } else {
            g.setColor(0xFF6666);
            g.drawString("arabic.png missing", 4, y, Graphics.TOP | Graphics.LEFT);
        }

        g.setColor(0x004422);
        g.fillRect(0, h - small.getHeight() - 1, w, small.getHeight() + 1);
        g.setColor(0x99FFBB);
        g.drawString("< > view", 2, h - small.getHeight(), Graphics.TOP | Graphics.LEFT);
    }

    private void paintKeys(Graphics g, int w, int h) {
        g.setFont(small);
        g.setColor(0x004422);
        g.fillRect(0, 0, w, small.getHeight() + 2);
        g.setColor(0x66FF99);
        g.drawString("KEY TEST", 3, 1, Graphics.TOP | Graphics.LEFT);
        g.drawString("2/3", w - 3, 1, Graphics.TOP | Graphics.RIGHT);

        g.setFont(large);
        g.setColor(0xFFFFFF);
        g.drawString("KEY " + lastKey, w / 2, 34, Graphics.TOP | Graphics.HCENTER);

        g.setFont(medium);
        g.setColor(0x99FFBB);
        g.drawString(actionName(lastAction), w / 2, 84, Graphics.TOP | Graphics.HCENTER);
        g.drawString("repeats " + repeats, w / 2, 116, Graphics.TOP | Graphics.HCENTER);

        g.setFont(small);
        g.setColor(0x88FF99);
        g.drawString("hold a key to test repeats", w / 2, 156, Graphics.TOP | Graphics.HCENTER);
        g.drawString("press keys to inspect codes", w / 2, 172, Graphics.TOP | Graphics.HCENTER);
    }

    private static String actionName(int action) {
        switch (action) {
            case Canvas.UP:
                return "UP";
            case Canvas.DOWN:
                return "DOWN";
            case Canvas.LEFT:
                return "LEFT";
            case Canvas.RIGHT:
                return "RIGHT";
            case Canvas.FIRE:
                return "FIRE";
            case Canvas.GAME_A:
                return "GAME_A";
            case Canvas.GAME_B:
                return "GAME_B";
            case Canvas.GAME_C:
                return "GAME_C";
            case Canvas.GAME_D:
                return "GAME_D";
            default:
                return "raw key";
        }
    }

    // ----------------------------------------------------------------- input

    protected void keyPressed(int keyCode) {
        onKey(keyCode, false);
    }

    protected void keyRepeated(int keyCode) {
        onKey(keyCode, true);
    }

    private void onKey(int keyCode, boolean repeated) {
        int action = 0;
        try {
            action = getGameAction(keyCode);
        } catch (Throwable t) {
            action = 0;
        }
        lastKey = keyCode;
        lastAction = action;
        if (repeated) {
            repeats++;
        } else {
            repeats = 0;
        }

        if (view == 0) {
            if (action == Canvas.UP) {
                top = Math.max(0, top - 1);
            } else if (action == Canvas.DOWN) {
                top = top + 1;
            } else if (action == Canvas.LEFT) {
                view = 2;
            } else if (action == Canvas.RIGHT) {
                view = 1;
            } else if (keyCode == KEY_5) {
                buildReport();
                top = 0;
            }
        } else if (view == 1) {
            if (action == Canvas.LEFT) {
                view = 0;
            } else if (action == Canvas.RIGHT) {
                view = 2;
            }
        } else {
            if (action == Canvas.LEFT) {
                view = 1;
            } else if (action == Canvas.RIGHT) {
                view = 0;
            }
        }
        repaint();
    }

    // ---------------------------------------------------------------- helper

    private static byte[] readResource(String name) {
        try {
            InputStream in = ProbeMidlet.class.getResourceAsStream(name);
            if (in == null) {
                return null;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[512];
            int read;
            while ((read = in.read(buf)) > 0) {
                out.write(buf, 0, read);
            }
            in.close();
            return out.toByteArray();
        } catch (Throwable t) {
            return null;
        }
    }
}
