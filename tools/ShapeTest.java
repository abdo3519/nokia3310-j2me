import ar.ArabicShaper;

/** Desktop harness: prints the shaped cell stream so the table can be eyeballed. */
public final class ShapeTest {

    public static void main(String[] args) {
        String[] samples = {
            "\u0628\u0633\u0645 \u0627\u0644\u0644\u0647 \u0627\u0644\u0631\u062d\u0645\u0646 \u0627\u0644\u0631\u062d\u064a\u0645",
            "\u0644\u0627 \u0625\u0644\u0647 \u0625\u0644\u0627 \u0627\u0644\u0644\u0647",
            "\u0645\u064f\u062d\u064e\u0645\u064e\u0651\u062f\u064c \u0643\u0650\u062a\u064e\u0627\u0628\u064b\u0627",
            "\u0627\u0644\u062d\u0645\u062f \u0644\u0644\u0647 \u0631\u0628 \u0627\u0644\u0639\u0627\u0644\u0645\u064a\u0646"
        };
        int failures = 0;
        for (int s = 0; s < samples.length; s++) {
            String sample = samples[s];
            ArabicShaper.Cell[] cells = ArabicShaper.shape(sample);
            System.out.println("sample " + (s + 1) + ": " + sample.length() + " chars -> " + cells.length + " cells");
            StringBuffer line = new StringBuffer();
            for (int i = 0; i < cells.length; i++) {
                ArabicShaper.Cell cell = cells[i];
                if (cell.glyph == 0) {
                    failures++;
                }
                line.append(hex(cell.glyph));
                if (cell.markCount > 0) {
                    line.append('{');
                    for (int m = 0; m < cell.markCount; m++) {
                        if (m > 0) {
                            line.append(',');
                        }
                        line.append(hex(cell.marks[m]));
                    }
                    line.append('}');
                }
                line.append(' ');
            }
            System.out.println("  visual: " + line.toString().trim());
        }
        System.out.println(failures == 0 ? "RESULT: ok" : "RESULT: " + failures + " empty glyph(s)");
        if (failures > 0) {
            System.exit(1);
        }
    }

    private static String hex(int value) {
        String digits = Integer.toHexString(value).toUpperCase();
        while (digits.length() < 4) {
            digits = "0" + digits;
        }
        return digits;
    }
}
