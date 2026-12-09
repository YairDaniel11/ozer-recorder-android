package il.ozerishi.recorder;

import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

/**
 * הקלטת WAV מונו 16kHz של 16 ביט ("להקלטה לתמלול": בדיוק הפורמט שמנוע ההכתבה של העוזר מקבל).
 * AudioRecord בתהליכון משלו. בהשהיה המיקרופון משתחרר (חשוב בשיחה נכנסת).
 * הכותרת מתעדכנת כל 5 שניות, כך שגם אחרי קריסה הקובץ נשאר קריא עד אותה נקודה.
 */
final class WavTrack implements Engine.Track {
    static final int RATE = 16000;
    /** בתים לשנייה (לחישוב זמן שנשאר). */
    static final int BYTES_PER_SEC = RATE * 2;

    private final Store.Target target;
    private final long maxBytes;
    private final Engine.Limit limit;
    private final Object lock = new Object();
    private AudioRecord ar;
    private FileChannel ch;
    private Thread th;
    private volatile boolean running, paused;
    private volatile int peak;
    private long data;

    WavTrack(Store.Target target, long maxBytes, Engine.Limit limit) {
        this.target = target;
        this.maxBytes = Math.min(maxBytes, Wav.MAX_DATA);
        this.limit = limit;
    }

    @SuppressWarnings("resource")
    @Override public void start() throws Exception {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) throw new IllegalStateException("AudioRecord לא נתמך");
        final int chunk = Math.max(min, RATE / 5 * 2); // 0.2 שניות
        ar = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, chunk * 4);
        if (ar.getState() != AudioRecord.STATE_INITIALIZED) {
            ar.release();
            ar = null;
            throw new IllegalStateException("המיקרופון לא נפתח");
        }
        try {
            ch = target.pfd != null ? new FileOutputStream(target.pfd.getFileDescriptor()).getChannel()
                    : new RandomAccessFile(target.file, "rw").getChannel();
            ch.truncate(0);
            ch.write(ByteBuffer.wrap(Wav.header(RATE, 1, 16, 0)), 0);
            ch.position(Wav.HEADER);
            ar.startRecording();
            if (ar.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IllegalStateException("המיקרופון תפוס");
        } catch (Exception e) {
            ar.release();
            ar = null;
            if (ch != null) ch.close();
            throw e;
        }
        running = true;
        th = new Thread(new Runnable() {
            @Override public void run() { loop(chunk); }
        }, "wav-record");
        th.start();
    }

    private void loop(int chunk) {
        byte[] b = new byte[chunk];
        long lastHeader = System.currentTimeMillis();
        int errors = 0;
        try {
            while (running) {
                if (paused) {
                    synchronized (lock) {
                        while (paused && running) {
                            try {
                                lock.wait(500);
                            } catch (InterruptedException ignored) {
                            }
                        }
                    }
                    continue;
                }
                int n = ar.read(b, 0, b.length);
                if (n <= 0) {
                    if (paused || !running) continue;
                    if (++errors > 50) {
                        limit.onLimit(false);
                        return;
                    }
                    Thread.sleep(20);
                    continue;
                }
                errors = 0;
                int p = Wav.peak16(b, n);
                if (p > peak) peak = p;
                if (paused) continue; // נקרא רגע אחרי ההשהיה - לא נכנס להקלטה
                if (data + n > maxBytes) {
                    limit.onLimit(true);
                    return;
                }
                ch.write(ByteBuffer.wrap(b, 0, n));
                data += n;
                long now = System.currentTimeMillis();
                if (now - lastHeader > 5000) {
                    writeHeader();
                    lastHeader = now;
                }
            }
        } catch (IOException e) {
            Files.log("כתיבת WAV: " + e);
            String m = String.valueOf(e.getMessage());
            limit.onLimit(m.contains("ENOSPC") || m.contains("space"));
        } catch (InterruptedException ignored) {
        }
    }

    private void writeHeader() throws IOException {
        ch.write(ByteBuffer.wrap(Wav.header(RATE, 1, 16, data)), 0);
    }

    @Override public void pause() {
        paused = true;
        try {
            ar.stop();
        } catch (Throwable ignored) {
        }
    }

    @Override public void resume() throws Exception {
        ar.startRecording();
        if (ar.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IllegalStateException("המיקרופון תפוס");
        synchronized (lock) {
            paused = false;
            lock.notifyAll();
        }
    }

    @Override public boolean stop() {
        running = false;
        synchronized (lock) {
            paused = false;
            lock.notifyAll();
        }
        try {
            ar.stop();
        } catch (Throwable ignored) {
        }
        try {
            if (th != null) th.join(3000);
        } catch (InterruptedException ignored) {
        }
        ar.release();
        ar = null;
        try {
            writeHeader();
            ch.close();
        } catch (IOException e) {
            Files.log("סגירת WAV: " + e);
        }
        return data > 0;
    }

    @Override public int amplitude() {
        int p = peak;
        peak = 0;
        return p;
    }
}
