package quran;

/**
 * Table of contents: the 114 surahs, numbered.
 *
 * The numbers are ordinary digits from the atlas, not the handset font, so the
 * list looks like the reader even where the device has no Arabic.
 */
final class ContentsCanvas extends ListCanvas {

    private final QuranMidlet app;

    ContentsCanvas(QuranMidlet app, Ink ink, int currentSurah) {
        super(ink);
        this.app = app;
        String[] items = new String[Surahs.COUNT];
        for (int i = 0; i < items.length; i++) {
            items[i] = (i + 1) + " " + Surahs.NAMES[i];
        }
        setItems("\u0627\u0644\u0641\u0647\u0631\u0633", items, currentSurah - 1);
    }

    void chosen(int index) {
        app.openSurah(index + 1);
    }

    void dismissed() {
        app.backToReader();
    }
}
