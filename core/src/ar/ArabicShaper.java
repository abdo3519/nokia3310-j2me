package ar;

/**
 * Arabic shaping for CLDC 1.1: no bidi, no GSUB, just the Unicode presentation
 * forms plus the standard joining classes.
 *
 * Usage:
 *   ArabicShaper.Cell[] cells = ArabicShaper.shape(someArabicText);
 *   // cells are in visual (left-to-right) order; draw each glyph, then its marks
 *
 * Deliberate limits: this handles Arabic script runs, not mixed-direction
 * paragraphs. Quran and adhkar text are pure Arabic runs, and numbers are
 * handled as neutral cells, which is enough for ayah markers.
 */
public final class ArabicShaper {

    public static final int TYPE_NONE = 0;        // non-joining or non-Arabic
    public static final int TYPE_DUAL = 1;        // joins on both sides
    public static final int TYPE_RIGHT = 2;       // joins only to the previous letter
    public static final int TYPE_LEFT = 3;        // joins only to the next letter (rare)
    public static final int TYPE_CAUSING = 4;     // tatweel: joins but keeps its shape
    public static final int TYPE_TRANSPARENT = 5; // combining mark

    public static final int LAM = 0x0644;

    /** One drawable position: a base glyph plus the combining marks above/below it. */
    public static final class Cell {
        public int glyph;
        public int base;
        public char[] marks = new char[6];
        public int markCount;
        public boolean space;

        void addMark(char mark) {
            if (markCount < marks.length) {
                marks[markCount] = mark;
                markCount++;
            }
        }
    }

    private ArabicShaper() {
    }

    public static Cell[] shape(String text) {
        if (text == null) {
            return new Cell[0];
        }
        Cell[] cells = new Cell[text.length()];
        int count = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (isMark(ch)) {
                if (count > 0) {
                    cells[count - 1].addMark(ch);
                }
                continue;
            }
            Cell cell = new Cell();
            cell.base = ch;
            cell.glyph = ch;
            cell.space = (ch == ' ');
            cells[count] = cell;
            count++;
        }
        if (count == 0) {
            return new Cell[0];
        }

        shiftTanwin(cells, count);
        count = applyLigatures(cells, count);
        applyForms(cells, count);
        return reverse(cells, count);
    }

    // ------------------------------------------------------------- tanwin

    /**
     * Unicode stores tanwin before the alef it belongs to ("كِتَابًا" = ...ب + ً + ا),
     * but it is drawn over the alef. Move those marks to the alef cell so the
     * renderer places them correctly.
     */
    private static void shiftTanwin(Cell[] cells, int count) {
        for (int i = 0; i < count - 1; i++) {
            Cell cell = cells[i];
            if (cell.markCount == 0 || !isAlefFamily(cells[i + 1].base)) {
                continue;
            }
            int kept = 0;
            for (int m = 0; m < cell.markCount; m++) {
                char mark = cell.marks[m];
                if (mark == '\u064B' || mark == '\u064C' || mark == '\u064D') {
                    cells[i + 1].addMark(mark);
                } else {
                    cell.marks[kept] = mark;
                    kept++;
                }
            }
            cell.markCount = kept;
        }
    }

    private static boolean isAlefFamily(int cp) {
        return cp == 0x0622 || cp == 0x0623 || cp == 0x0625
                || cp == 0x0627 || cp == 0x0649 || cp == 0x0671;
    }

    // ------------------------------------------------------------ lam-alef

    private static int applyLigatures(Cell[] cells, int count) {
        for (int i = 0; i < count - 1; i++) {
            Cell cell = cells[i];
            if (cell.base != LAM) {
                continue;
            }
            Cell next = nextBase(cells, count, i);
            if (next == null) {
                continue;
            }
            int ligature = ligatureFor(next.base, joinsPrevious(cells, i));
            if (ligature == 0) {
                continue;
            }
            cell.glyph = ligature;
            cell.base = -1; // consumed marker: never treat as a letter again
            removeCell(cells, count, indexOf(cells, count, next));
            count--;
        }
        return count;
    }

    private static int ligatureFor(int alef, boolean joinedToPrevious) {
        for (int i = 0; i < Forms.LAM_ALEF.length; i++) {
            int[] row = Forms.LAM_ALEF[i];
            if (row[0] == alef) {
                int indexed = joinedToPrevious ? row[2] : row[1];
                return indexed;
            }
        }
        return 0;
    }

    // --------------------------------------------------------------- forms

    private static void applyForms(Cell[] cells, int count) {
        for (int i = 0; i < count; i++) {
            Cell cell = cells[i];
            if (cell.base == -1) {
                continue; // already a ligature
            }
            int type = joiningType(cell.base);
            if (type != TYPE_DUAL && type != TYPE_RIGHT && type != TYPE_LEFT) {
                continue;
            }
            boolean joinPrev = joinsPrevious(cells, i);
            boolean joinNext = joinsNext(cells, count, i);
            cell.glyph = formOf(cell.base, joinPrev, joinNext);
        }
    }

    private static boolean joinsPrevious(Cell[] cells, int index) {
        for (int i = index - 1; i >= 0; i--) {
            int base = cells[i].base;
            if (base == -1) {
                return false; // a lam-alef ligature never joins to its left
            }
            int type = joiningType(base);
            if (type == TYPE_TRANSPARENT) {
                continue;
            }
            boolean leftSide = (type == TYPE_DUAL || type == TYPE_LEFT || type == TYPE_CAUSING);
            boolean rightSide = (joiningType(cells[index].base) == TYPE_DUAL
                    || joiningType(cells[index].base) == TYPE_RIGHT);
            return leftSide && rightSide;
        }
        return false;
    }

    private static boolean joinsNext(Cell[] cells, int count, int index) {
        int current = joiningType(cells[index].base);
        boolean leftSide = (current == TYPE_DUAL || current == TYPE_LEFT || current == TYPE_CAUSING);
        if (!leftSide) {
            return false;
        }
        for (int i = index + 1; i < count; i++) {
            int type = joiningType(cells[i].base);
            if (type == TYPE_TRANSPARENT) {
                continue;
            }
            return (type == TYPE_DUAL || type == TYPE_RIGHT || type == TYPE_CAUSING);
        }
        return false;
    }

    static int formOf(int base, boolean joinPrev, boolean joinNext) {
        int[] row = rowFor(base);
        if (row == null) {
            return base;
        }
        int isolated = row[1];
        int finalForm = row[2];
        int initial = row[3];
        int medial = row[4];
        int chosen;
        if (joinPrev && joinNext) {
            chosen = medial;
        } else if (joinPrev) {
            chosen = finalForm;
        } else if (joinNext) {
            chosen = initial;
        } else {
            chosen = isolated;
        }
        if (chosen == 0) {
            chosen = finalForm != 0 ? finalForm : isolated;
        }
        return chosen != 0 ? chosen : base;
    }

    static int[] rowFor(int base) {
        for (int i = 0; i < Forms.LETTERS.length; i++) {
            if (Forms.LETTERS[i][0] == base) {
                return Forms.LETTERS[i];
            }
        }
        return null;
    }

    // -------------------------------------------------------------- classes

    public static int joiningType(int cp) {
        if (cp == 0x0640) {
            return TYPE_CAUSING;
        }
        if (isMark(cp)) {
            return TYPE_TRANSPARENT;
        }
        if (cp == 0x0621) {
            return TYPE_NONE; // hamza stands alone
        }
        if (isRightJoining(cp)) {
            return TYPE_RIGHT;
        }
        if (cp >= 0x0620 && cp <= 0x06FF && rowFor(cp) != null) {
            return TYPE_DUAL;
        }
        if (cp >= 0x0750 && cp <= 0x077F && rowFor(cp) != null) {
            return TYPE_DUAL;
        }
        if (cp >= 0x08A0 && cp <= 0x08FF && rowFor(cp) != null) {
            return TYPE_DUAL;
        }
        return TYPE_NONE;
    }

    private static boolean isRightJoining(int cp) {
        switch (cp) {
            case 0x0622: case 0x0623: case 0x0624: case 0x0625:
            case 0x0627: case 0x0629:
            case 0x062F: case 0x0630: case 0x0631: case 0x0632:
            case 0x0648:
            case 0x0671: case 0x0672: case 0x0673:
            case 0x0675: case 0x0676: case 0x0677:
            case 0x0688: case 0x0689: case 0x068A: case 0x068B:
            case 0x068C: case 0x068D: case 0x068E: case 0x068F:
            case 0x0690: case 0x0691: case 0x0692: case 0x0693:
            case 0x0694: case 0x0695: case 0x0696: case 0x0697:
            case 0x0698: case 0x0699:
            case 0x06C0: case 0x06C3: case 0x06C4: case 0x06C5:
            case 0x06C6: case 0x06C7: case 0x06C8: case 0x06C9:
            case 0x06CA: case 0x06CB: case 0x06CD: case 0x06CF:
            case 0x06D2: case 0x06D3: case 0x06D5:
            case 0x06EE: case 0x06EF:
                return true;
            default:
                return false;
        }
    }

    public static boolean isMark(int cp) {
        if (cp >= 0x0610 && cp <= 0x061A) {
            return true;
        }
        if (cp >= 0x064B && cp <= 0x065F) {
            return true;
        }
        if (cp == 0x0670) {
            return true;
        }
        if (cp >= 0x06D6 && cp <= 0x06DC) {
            return true;
        }
        if (cp >= 0x06DF && cp <= 0x06E4) {
            return true;
        }
        if (cp == 0x06E7 || cp == 0x06E8) {
            return true;
        }
        if (cp >= 0x06EA && cp <= 0x06ED) {
            return true;
        }
        if (cp >= 0x08D3 && cp <= 0x08FF) {
            return true;
        }
        return false;
    }

    // -------------------------------------------------------------- helpers

    private static Cell nextBase(Cell[] cells, int count, int index) {
        for (int i = index + 1; i < count; i++) {
            if (cells[i].base != -1) {
                return cells[i];
            }
        }
        return null;
    }

    private static int indexOf(Cell[] cells, int count, Cell wanted) {
        for (int i = 0; i < count; i++) {
            if (cells[i] == wanted) {
                return i;
            }
        }
        return -1;
    }

    private static void removeCell(Cell[] cells, int count, int index) {
        if (index < 0) {
            return;
        }
        for (int i = index; i < count - 1; i++) {
            cells[i] = cells[i + 1];
        }
        cells[count - 1] = null;
    }

    private static Cell[] reverse(Cell[] cells, int count) {
        Cell[] visual = new Cell[count];
        for (int i = 0; i < count; i++) {
            visual[i] = cells[count - 1 - i];
        }
        // Numbers and ASCII punctuation keep their own left-to-right order, so an
        // ayah marker reads "(12)" rather than ")12(". Only Arabic runs mirror.
        int i = 0;
        while (i < count) {
            if (isRightToLeft(visual[i].base)) {
                i++;
                continue;
            }
            int start = i;
            while (i < count && !isRightToLeft(visual[i].base)) {
                i++;
            }
            for (int a = start, b = i - 1; a < b; a++, b--) {
                Cell swap = visual[a];
                visual[a] = visual[b];
                visual[b] = swap;
            }
        }
        return visual;
    }

    private static boolean isRightToLeft(int cp) {
        if (cp == ' ') {
            return true;
        }
        if (cp >= 0x0660 && cp <= 0x0669) {
            return false;   // Arabic-Indic digits still read left to right
        }
        return (cp >= 0x0600 && cp <= 0x06FF)
                || (cp >= 0xFB50 && cp <= 0xFEFF);
    }
}
