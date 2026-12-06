package ar;

import java.io.IOException;
import java.io.InputStream;

/**
 * Range decoder for the compact Quran text streams in the JAR.
 *
 * The streams are produced by tools/quran_data.py with an order-1 adaptive
 * model over a small alphabet (Arabic letters, marks, digits, and two control
 * characters). Nothing is stored about the model: encoder and decoder both
 * start every context at frequency 1 and rescale at the same threshold, so the
 * probabilities stay in step. That is why 700k characters of Uthmani text take
 * 276 KB instead of 1.34 MB of UTF-8.
 *
 * The streams are per surah, which gives random access without a seekable file:
 * open the entry for the surah you want and decode forward. Scrolling back just
 * re-opens and re-decodes, which costs milliseconds for a whole surah.
 */
public final class TextCodec {

    /** Marks the end of an ayah; the ayah number follows as ordinary digits. */
    public static final char AYAH = '\u0000';
    /** Marks the end of the surah stream. */
    public static final char END = '\u0001';

    private static final long TOP = 1 << 24;
    private static final long BOT = 1 << 16;
    private static final long MASK = 0xFFFFFFFFL;
    private static final int MAX_TOTAL = 1 << 13;

    private final char[] alphabet;
    private final int size;
    private final int[] freq;
    private final int[] total;
    private final InputStream in;
    private final byte[] buffer = new byte[256];

    private int bufferPos;
    private int bufferLen;
    private int context;
    private long low;
    private long range = MASK;
    private long code;
    private boolean finished;

    private TextCodec(char[] alphabet, InputStream stream) throws IOException {
        this.alphabet = alphabet;
        this.size = alphabet.length;
        this.freq = new int[(size + 1) * size];
        this.total = new int[size + 1];
        for (int i = 0; i < this.freq.length; i++) {
            this.freq[i] = 1;
        }
        for (int i = 0; i <= size; i++) {
            this.total[i] = size;
        }
        this.context = size; // start-of-stream context
        this.in = stream;
        for (int i = 0; i < 4; i++) {
            code = ((code << 8) | readByte()) & MASK;
        }
    }

    /**
     * Open a coded stream.
     *
     * The alphabet resource is one length byte followed by the characters as
     * big-endian UTF-16 units, so no charset decoding is involved anywhere.
     */
    public static TextCodec open(InputStream alphabetStream, InputStream stream) throws IOException {
        int count = alphabetStream.read();
        if (count <= 0) {
            throw new IOException("empty alphabet");
        }
        char[] alphabet = new char[count];
        for (int i = 0; i < count; i++) {
            int high = alphabetStream.read();
            int lowByte = alphabetStream.read();
            if (lowByte < 0) {
                throw new IOException("truncated alphabet");
            }
            alphabet[i] = (char) (((high & 0xFF) << 8) | (lowByte & 0xFF));
        }
        alphabetStream.close();
        return new TextCodec(alphabet, stream);
    }

    /** Next character, {@link #AYAH} at an ayah break, or -1 at the end. */
    public int read() throws IOException {
        if (finished) {
            return -1;
        }
        int contextTotal = total[context];
        long unit = range / contextTotal;
        int target = (int) (((code - low) & MASK) / unit);

        int base = context * size;
        int cumulative = 0;
        int symbol = size - 1;
        int frequency = 1;
        for (int i = 0; i < size; i++) {
            frequency = freq[base + i];
            if (target < cumulative + frequency) {
                symbol = i;
                break;
            }
            cumulative += frequency;
        }

        low = (low + cumulative * unit) & MASK;
        range = unit * frequency;
        normalise();

        freq[base + symbol] = frequency + 1;
        contextTotal++;
        total[context] = contextTotal;
        if (contextTotal >= MAX_TOTAL) {
            rescale();
        }
        context = symbol;

        char value = alphabet[symbol];
        if (value == END) {
            finished = true;
            return -1;
        }
        return value;
    }

    public void close() {
        try {
            in.close();
        } catch (IOException ignored) {
            // nothing useful to do on a handset when closing a JAR entry
        }
    }

    private void normalise() throws IOException {
        while (true) {
            if (((low ^ (low + range)) & MASK) >= TOP) {
                if (range >= BOT) {
                    break;
                }
                range = (BOT - (low & 0xFFFF)) & 0xFFFF;
            }
            code = ((code << 8) | readByte()) & MASK;
            low = (low << 8) & MASK;
            range = (range << 8) & MASK;
        }
    }

    private void rescale() {
        for (int c = 0; c <= size; c++) {
            int base = c * size;
            int sum = 0;
            for (int i = 0; i < size; i++) {
                int value = (freq[base + i] + 1) >> 1;
                freq[base + i] = value;
                sum += value;
            }
            total[c] = sum;
        }
    }

    private int readByte() throws IOException {
        if (bufferPos >= bufferLen) {
            bufferLen = in.read(buffer, 0, buffer.length);
            bufferPos = 0;
            if (bufferLen <= 0) {
                bufferLen = 0;
                return 0; // encoder pads its tail, so ran-out means zero
            }
        }
        return buffer[bufferPos++] & 0xFF;
    }
}
