package quran;

/** Saved places: surah name and ayah number, newest last. */
final class BookmarksCanvas extends ListCanvas {

    private final QuranMidlet app;

    BookmarksCanvas(QuranMidlet app, Ink ink) {
        super(ink);
        this.app = app;
        Store store = app.store();
        int count = store.bookmarkCount();
        String[] items = new String[count];
        for (int i = 0; i < count; i++) {
            int surah = store.bookmarkSurah(i);
            items[i] = store.bookmarkAyah(i) + " " + Surahs.NAMES[surah - 1];
        }
        setItems("\u0627\u0644\u0639\u0644\u0627\u0645\u0627\u062a", items, 0);
    }

    void chosen(int index) {
        app.openBookmark(index);
    }

    void dismissed() {
        app.backToReader();
    }
}
