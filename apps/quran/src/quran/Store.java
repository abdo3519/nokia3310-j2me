package quran;

import javax.microedition.rms.RecordStore;
import javax.microedition.rms.RecordStoreException;

/**
 * What the reader remembers between launches: which script, where the reader
 * was, and the bookmarks.
 *
 * One record store with two records: the small settings record and the bookmark
 * record. Bookmarks are three shorts each (surah, ayah, line), so a hundred of
 * them still fit in a few hundred bytes, which matters on a handset where RMS
 * is scarce and every write costs flash wear.
 */
final class Store {

    static final int UTHMANI = 0;
    static final int SIMPLE = 1;

    private static final String NAME = "quran";
    private static final int SETTINGS = 1;
    private static final int BOOKMARKS = 2;
    private static final int VERSION = 1;

    int script = UTHMANI;
    int surah = 1;
    int line = 0;

    private int[] bookmarks = new int[0];

    void load() {
        try {
            RecordStore store = RecordStore.openRecordStore(NAME, true);
            try {
                byte[] settings = read(store, SETTINGS);
                if (settings != null && settings.length >= 8 && settings[0] == VERSION) {
                    script = settings[1] == SIMPLE ? SIMPLE : UTHMANI;
                    surah = clamp(surahOf(settings), 1, Surahs.COUNT);
                    line = Math.max(0, ((settings[4] & 0xFF) << 8) | (settings[5] & 0xFF));
                }
                byte[] saved = read(store, BOOKMARKS);
                if (saved != null && saved.length >= 2) {
                    int count = ((saved[0] & 0xFF) << 8) | (saved[1] & 0xFF);
                    int[] loaded = new int[count * 3];
                    int at = 2;
                    for (int i = 0; i < loaded.length && at + 1 < saved.length; i += 3) {
                        loaded[i] = ((saved[at] & 0xFF) << 8) | (saved[at + 1] & 0xFF);
                        loaded[i + 1] = ((saved[at + 2] & 0xFF) << 8) | (saved[at + 3] & 0xFF);
                        loaded[i + 2] = ((saved[at + 4] & 0xFF) << 8) | (saved[at + 5] & 0xFF);
                        at += 6;
                    }
                    bookmarks = loaded;
                }
            } finally {
                store.closeRecordStore();
            }
        } catch (RecordStoreException e) {
            // A device that refuses to persist is still usable; start fresh.
        }
    }

    void save() {
        try {
            RecordStore store = RecordStore.openRecordStore(NAME, true);
            try {
                byte[] settings = new byte[]{
                    (byte) VERSION, (byte) script, (byte) (surah >> 8), (byte) surah,
                    (byte) (line >> 8), (byte) line, 0, 0};
                write(store, SETTINGS, settings);
                byte[] blob = new byte[2 + bookmarks.length * 2];
                blob[0] = (byte) (bookmarks.length / 3 >> 8);
                blob[1] = (byte) (bookmarks.length / 3);
                for (int i = 0; i < bookmarks.length; i++) {
                    blob[2 + i * 2] = (byte) (bookmarks[i] >> 8);
                    blob[3 + i * 2] = (byte) bookmarks[i];
                }
                write(store, BOOKMARKS, blob);
            } finally {
                store.closeRecordStore();
            }
        } catch (RecordStoreException e) {
        }
    }

    int bookmarkCount() {
        return bookmarks.length / 3;
    }

    int bookmarkSurah(int index) {
        return bookmarks[index * 3];
    }

    int bookmarkAyah(int index) {
        return bookmarks[index * 3 + 1];
    }

    int bookmarkLine(int index) {
        return bookmarks[index * 3 + 2];
    }

    /** Adds a bookmark, or removes the one already sitting on this ayah. */
    void toggleBookmark(int surahNumber, int ayah, int lineNumber) {
        for (int i = 0; i < bookmarks.length; i += 3) {
            if (bookmarks[i] == surahNumber && bookmarks[i + 1] == ayah) {
                int[] fewer = new int[bookmarks.length - 3];
                System.arraycopy(bookmarks, 0, fewer, 0, i);
                System.arraycopy(bookmarks, i + 3, fewer, i, bookmarks.length - i - 3);
                bookmarks = fewer;
                return;
            }
        }
        int[] more = new int[bookmarks.length + 3];
        System.arraycopy(bookmarks, 0, more, 0, bookmarks.length);
        more[bookmarks.length] = surahNumber;
        more[bookmarks.length + 1] = ayah;
        more[bookmarks.length + 2] = lineNumber;
        bookmarks = more;
    }

    boolean hasBookmark(int surahNumber, int ayah) {
        for (int i = 0; i < bookmarks.length; i += 3) {
            if (bookmarks[i] == surahNumber && bookmarks[i + 1] == ayah) {
                return true;
            }
        }
        return false;
    }

    void removeBookmark(int index) {
        int at = index * 3;
        int[] fewer = new int[bookmarks.length - 3];
        System.arraycopy(bookmarks, 0, fewer, 0, at);
        System.arraycopy(bookmarks, at + 3, fewer, at, bookmarks.length - at - 3);
        bookmarks = fewer;
    }

    private static int surahOf(byte[] settings) {
        return ((settings[2] & 0xFF) << 8) | (settings[3] & 0xFF);
    }

    private static int clamp(int value, int low, int high) {
        if (value < low) {
            return low;
        }
        return value > high ? high : value;
    }

    private static byte[] read(RecordStore store, int id) throws RecordStoreException {
        if (store.getNumRecords() < id) {
            return null;
        }
        try {
            return store.getRecord(id);
        } catch (RecordStoreException e) {
            return null;    // record ids are not dense until first written
        }
    }

    private static void write(RecordStore store, int id, byte[] data)
            throws RecordStoreException {
        if (store.getNumRecords() < id) {
            store.addRecord(data, 0, data.length);
            return;
        }
        store.setRecord(id, data, 0, data.length);
    }
}
