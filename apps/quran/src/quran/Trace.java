package quran;

/**
 * Remembers how far startup got.
 *
 * When the phone shows its own "application error" dialog we learn nothing: no
 * class, no line, no step. This keeps the last landmark so the failure screen
 * can say "died while decoding surah 1" instead of just "died".
 */
final class Trace {

    private static String step = "start";

    private Trace() {
    }

    static void mark(String name) {
        step = name;
    }

    static String step() {
        return step;
    }
}
