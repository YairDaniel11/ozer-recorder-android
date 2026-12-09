package il.ozerishi.recorder;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** כותרת WAV - בדיוק מה שהעוזר קורא ב-Wav.read16 (מונו, 16 ביט, 16kHz). */
public class WavTest {

    private static int le16(byte[] b, int o) { return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8); }

    private static long le32(byte[] b, int o) {
        return (b[o] & 0xffL) | ((b[o + 1] & 0xffL) << 8) | ((b[o + 2] & 0xffL) << 16) | ((b[o + 3] & 0xffL) << 24);
    }

    @Test
    public void header16kMono() {
        byte[] h = Wav.header(16000, 1, 16, 32000);
        assertEquals(44, h.length);
        assertEquals("RIFF", new String(h, 0, 4));
        assertEquals(36 + 32000, le32(h, 4));
        assertEquals("WAVE", new String(h, 8, 4));
        assertEquals("fmt ", new String(h, 12, 4));
        assertEquals(16, le32(h, 16));
        assertEquals(1, le16(h, 20));
        assertEquals(1, le16(h, 22));
        assertEquals(16000, le32(h, 24));
        assertEquals(32000, le32(h, 28));
        assertEquals(2, le16(h, 32));
        assertEquals(16, le16(h, 34));
        assertEquals("data", new String(h, 36, 4));
        assertEquals(32000, le32(h, 40));
    }

    @Test
    public void bigSizesDoNotOverflow() {
        byte[] h = Wav.header(16000, 1, 16, 0xFFFFFFF0L);
        assertEquals(0xFFFFFFFFL - 36, le32(h, 40));
        assertEquals(0xFFFFFFFFL, le32(h, 4));
        assertEquals(0, le32(Wav.header(16000, 1, 16, -5), 40));
    }

    @Test
    public void durationAndPeak() {
        assertEquals(1000, Wav.durationMs(44 + 32000, 16000, 1, 16));
        assertEquals(0, Wav.durationMs(10, 16000, 1, 16));
        byte[] pcm = {0, 0, (byte) 0x00, (byte) 0x80, 10, 0, (byte) 0xff, (byte) 0x7f};
        assertEquals(32767, Wav.peak16(pcm, pcm.length)); // -32768 -> 32767
        assertEquals(10, Wav.peak16(new byte[]{10, 0, (byte) 0xf6, (byte) 0xff}, 4));
    }
}
