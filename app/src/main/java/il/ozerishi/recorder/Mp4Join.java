package il.ozerishi.recorder;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.List;

/**
 * חיבור קטעי AAC (m4a) לקובץ אחד בלי קידוד מחדש: MediaExtractor (API 16) קורא את הדגימות, MediaMuxer (API 18)
 * כותב אותן ברצף. משמש להשהיה מתחת לאנדרואיד 7, שבו ל-MediaRecorder אין pause/resume: כל המשך הוא קטע חדש.
 * כל הקטעים הוקלטו באותן הגדרות, ולכן אותו MediaFormat (כולל csd-0) מתאים לכולם.
 */
final class Mp4Join {
    private Mp4Join() {}

    /** מחזיר את המשך הכולל במיקרו-שניות, או 0 בכישלון (ואז out נמחק). קטע לא קריא - מדלגים עליו. */
    @SuppressWarnings("deprecation")
    static long join(List<File> parts, File out) {
        MediaMuxer mux = null;
        int dst = -1;
        long offset = 0;
        try {
            mux = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            ByteBuffer buf = ByteBuffer.allocate(256 * 1024);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            for (File p : parts) {
                MediaExtractor ex = new MediaExtractor();
                try {
                    ex.setDataSource(p.getAbsolutePath());
                    int tr = -1;
                    MediaFormat f = null;
                    for (int i = 0; i < ex.getTrackCount(); i++) {
                        MediaFormat tf = ex.getTrackFormat(i);
                        String mime = tf.getString(MediaFormat.KEY_MIME);
                        if (mime != null && mime.startsWith("audio/")) {
                            tr = i;
                            f = tf;
                            break;
                        }
                    }
                    if (tr < 0) continue;
                    ex.selectTrack(tr);
                    if (dst < 0) {
                        dst = mux.addTrack(f);
                        mux.start();
                    }
                    int rate = f.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? f.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 44100;
                    long frameUs = 1024L * 1000000L / Math.max(8000, rate);
                    long last = -1;
                    while (true) {
                        buf.clear();
                        int n = ex.readSampleData(buf, 0);
                        if (n < 0) break;
                        long t = ex.getSampleTime();
                        info.set(0, n, offset + t, MediaCodec.BUFFER_FLAG_SYNC_FRAME);
                        mux.writeSampleData(dst, buf, info);
                        last = t;
                        ex.advance();
                    }
                    if (last >= 0) offset += last + frameUs;
                } catch (Throwable t) {
                    Files.log("קטע לא קריא, מדלג: " + p.getName() + " - " + t);
                } finally {
                    ex.release();
                }
            }
            if (dst < 0) {
                mux.release();
                mux = null;
                out.delete();
                return 0;
            }
            mux.stop();
            mux.release();
            mux = null;
            return Math.max(1, offset);
        } catch (Throwable t) {
            Files.log("חיבור הקטעים נכשל: " + t);
            if (mux != null) {
                try {
                    mux.release();
                } catch (Throwable ignored) {
                }
            }
            out.delete();
            return 0;
        }
    }
}
