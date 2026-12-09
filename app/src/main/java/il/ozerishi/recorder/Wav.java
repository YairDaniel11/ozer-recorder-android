package il.ozerishi.recorder;

/**
 * כותרת WAV של PCM (44 בתים). באותו פורמט שהעוזר קורא ב-Wav.read16 (16 ביט מונו) ומתמלל ב-16kHz
 * (Recognizer.transcribe בעוזר מקבל רק WAV מונו 16kHz).
 */
final class Wav {
    private Wav() {}

    static final int HEADER = 44;
    /** גודל מרבי של נתונים ב-WAV (שדה של 32 ביט), עם מרווח. */
    static final long MAX_DATA = 0xFFFFFFFFL - 1024 * 1024;

    static byte[] header(int sampleRate, int channels, int bits, long dataBytes) {
        if (dataBytes < 0) dataBytes = 0;
        if (dataBytes > 0xFFFFFFFFL - 36) dataBytes = 0xFFFFFFFFL - 36;
        int blockAlign = channels * bits / 8;
        byte[] b = new byte[HEADER];
        put(b, 0, "RIFF");
        le32(b, 4, 36 + dataBytes);
        put(b, 8, "WAVE");
        put(b, 12, "fmt ");
        le32(b, 16, 16);
        le16(b, 20, 1); // PCM
        le16(b, 22, channels);
        le32(b, 24, sampleRate);
        le32(b, 28, (long) sampleRate * blockAlign);
        le16(b, 32, blockAlign);
        le16(b, 34, bits);
        put(b, 36, "data");
        le32(b, 40, dataBytes);
        return b;
    }

    /** משך במילישניות לפי גודל הקובץ (כשהכותרת היא 44 בתים). */
    static long durationMs(long fileBytes, int sampleRate, int channels, int bits) {
        long data = Math.max(0, fileBytes - HEADER);
        long perSec = (long) sampleRate * channels * bits / 8;
        return perSec == 0 ? 0 : data * 1000 / perSec;
    }

    /** הגבוה מבין הדגימות (ערך מוחלט) ב-PCM של 16 ביט little-endian. */
    static int peak16(byte[] pcm, int len) {
        int max = 0;
        for (int i = 0; i + 1 < len; i += 2) {
            int v = (short) ((pcm[i] & 0xff) | (pcm[i + 1] << 8));
            if (v < 0) v = -v;
            if (v > max) max = v;
        }
        return Math.min(max, 32767);
    }

    private static void put(byte[] b, int o, String s) {
        for (int i = 0; i < 4; i++) b[o + i] = (byte) s.charAt(i);
    }

    private static void le16(byte[] b, int o, int v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >> 8);
    }

    private static void le32(byte[] b, int o, long v) {
        b[o] = (byte) v;
        b[o + 1] = (byte) (v >> 8);
        b[o + 2] = (byte) (v >> 16);
        b[o + 3] = (byte) (v >> 24);
    }
}
