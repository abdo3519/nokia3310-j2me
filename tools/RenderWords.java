import ar.BitmapFont;
import ar.TextLayout;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import javax.imageio.ImageIO;

/**
 * Renders one line of literal text through the device path, for close review of
 * a single word. Useful because a page at 19 px is too small to judge whether a
 * haraka sits where the font intended.
 *
 * Usage: RenderWords <width> <zoom> <out.png> <text>
 */
public final class RenderWords {

    private static final int BACKGROUND = 0xEFE6D0;
    private static final int INK = 0x1c1c1c;

    public static void main(String[] args) throws Exception {
        int width = Integer.parseInt(args[0]);
        int zoom = Integer.parseInt(args[1]);
        String out = args[2];
        String text = args[3];

        String root = System.getProperty("app.root", ".");
        BitmapFont font = BitmapFont.load(new FileInputStream(new File(root, "core/res/atlas.bin")));
        TextLayout layout = new TextLayout(font, width, 0);
        layout.setText(text);
        int step = layout.getLineStep();
        int height = step * Math.max(1, layout.getLineCount());

        int[] page = new int[width * height];
        for (int i = 0; i < page.length; i++) {
            page[i] = BACKGROUND;
        }
        int[] band = new int[width * step];
        for (int line = 0; line < layout.getLineCount(); line++) {
            for (int i = 0; i < band.length; i++) {
                band[i] = BACKGROUND;
            }
            layout.draw(band, line, INK);
            System.arraycopy(band, 0, page, line * step * width, band.length);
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
        ImageIO.write(image, "png", new File(out));
        System.out.println("lines " + layout.getLineCount() + " pitch " + step
                + " width " + width + " -> " + out);
    }
}
