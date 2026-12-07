package quran;

/** The reader's menu: bookmark this ayah, jump around, switch script. */
final class MenuCanvas extends ListCanvas {

    private final QuranMidlet app;

    MenuCanvas(QuranMidlet app, Ink ink, boolean bookmarked) {
        super(ink);
        this.app = app;
        String[] items = new String[]{
            bookmarked ? "\u0623\u0632\u0650\u0644\u0652 \u0627\u0644\u0639\u0644\u0627\u0645\u0629"
                       : "\u0639\u0644\u0651\u0650\u0645\u0652 \u0627\u0644\u0622\u064a\u0629",
            "\u0627\u0644\u0641\u0647\u0631\u0633",
            "\u0627\u0644\u0639\u0644\u0627\u0645\u0627\u062a",
            "\u062a\u0628\u062f\u064a\u0644 \u0627\u0644\u062e\u0637",
            "\u062d\u0648\u0644 \u0627\u0644\u0628\u0631\u0646\u0627\u0645\u062c",
        };
        setItems("\u0627\u0644\u0642\u0627\u0626\u0645\u0629", items, 0);
    }

    void chosen(int index) {
        app.menuChosen(index);
    }

    void dismissed() {
        app.backToReader();
    }
}
