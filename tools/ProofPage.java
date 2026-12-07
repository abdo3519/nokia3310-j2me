import ar.BitmapFont;
import ar.TextCodec;
import ar.TextLayout;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;

/**
 * Desktop proof of the device text path: decode a coded surah, wrap it, and
 * render a page with the same classes and the same atlas the handset will use.
 *
 * This exists because typography is the one thing CI cannot eyeball in code.
 * The PNG it writes is the screen, pixel for pixel, so the layout can be judged
 * (and fixed) before anything is installed on the phone.
 *
 * Usage: ProofPage <script 0|1> <surah> <width> <height> <out.png> [lineStep] [zoom]
 */
public final class ProofPage {

    private static final int BACKGROUND = 0xEFE6D0;
    private static final int INK = 0x1c1c1c;

    public static void main(String[] args) throws IOException {
        int script = Integer.parseInt(args[0]);
        int surah = Integer.parseInt(args[1]);
        int width = Integer.parseInt(args[2]);
        int height = Integer.parseInt(args[3]);
        String out = args[4];
        int lineStep = args.length > 5 ? Integer.parseInt(args[5]) : 0;
        int zoom = args.length > 6 ? Integer.parseInt(args[6]) : 1;

        String root = System.getProperty("app.root", ".");
        BitmapFont font = BitmapFont.load(new FileInputStream(
                new File(root, "core/res/atlas.bin")));

        TextCodec codec = TextCodec.open(
                new FileInputStream(new File(root, "apps/quran/res/q/alphabet.bin")),
                new FileInputStream(new File(root, String.format(
                        "apps/quran/res/q/%d/s%03d.bin", script, surah))));
        StringBuffer text = new StringBuffer();
        int value;
        while ((value = codec.read()) >= 0) {
            text.append((char) value);
        }
        codec.close();

        int margin = 6;
        int contentWidth = width - margin * 2;
        TextLayout layout = new TextLayout(font, contentWidth, lineStep);
        layout.setText(text.toString());

        int step = layout.getLineStep();
        int perPage = (height - margin * 2) / step;
        System.out.println("surah " + surah + " script " + script
                + ": " + text.length() + " chars, "
                + layout.getLineCount() + " lines of " + contentWidth + " px, "
                + perPage + " per page, pitch " + step
                + ", atlas em " + font.getEm() + ", ink above " + font.getAbove()
                + ", below " + font.getBelow());

        int[] page = new int[width * height];
        for (int i = 0; i < page.length; i++) {
            page[i] = BACKGROUND;
        }
        int[] band = new int[contentWidth * step];
        for (int line = 0; line < layout.getLineCount() && line < perPage; line++) {
            for (int i = 0; i < band.length; i++) {
                band[i] = BACKGROUND;
            }
            layout.draw(band, line, INK);
            int top = margin + line * step;
            for (int row = 0; row < step; row++) {
                System.arraycopy(band, row * contentWidth,
                        page, (top + row) * width + margin, contentWidth);
            }
        }

        BufferedImage image = new BufferedImage(width * zoom, height * zoom,
                BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rgb = page[y * width + x];
                for (int dy = 0; dy < zoom; dy++) {
                    for (int dx = 0; dx < zoom; dx++) {
                        image.setRGB(x * zoom + dx, y * zoom + dy, rgb);
                    }
                }
            }
        }
        File target = new File(out);
        if (target.getParentFile() != null) {
            target.getParentFile().mkdirs();
        }
        ImageIO.write(image, "png", target);
        System.out.println("wrote " + out);
    }
}
