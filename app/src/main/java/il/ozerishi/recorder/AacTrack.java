package il.ozerishi.recorder;

import android.media.MediaRecorder;
import android.os.Build;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * הקלטת AAC בקובץ m4a (MediaRecorder, כמו Capture בעוזר).
 * השהיה: מאנדרואיד 7 - pause/resume של MediaRecorder. מתחת לזה אין השהיה במערכת, ולכן כל קטע נשמר לקובץ
 * נסתר (Store.segment) ובסוף הם מחוברים לקובץ אחד בלי קידוד מחדש (Mp4Join).
 */
final class AacTrack implements Engine.Track {
    private final Store.Target target;
    private final int rate, bitrate;
    private final long maxBytes;
    private final Engine.Limit limit;
    /** מתחת לאנדרואיד 7 (ותמיד עם קובץ - MediaStore מתחיל באנדרואיד 10). */
    private final boolean segmented;
    private final List<File> segs = new ArrayList<>();
    private MediaRecorder rec;

    AacTrack(Store.Target target, int quality, long maxBytes, Engine.Limit limit) {
        this.target = target;
        this.rate = Prefs.QUALITY_RATE[quality];
        this.bitrate = Prefs.QUALITY_BITRATE[quality];
        this.maxBytes = maxBytes;
        this.limit = limit;
        this.segmented = Build.VERSION.SDK_INT < 24 && target.file != null;
    }

    @Override public void start() throws Exception {
        rec = open(segmented ? nextSegment() : null);
    }

    private File nextSegment() {
        File f = Store.segment(target.file, segs.size() + 1);
        f.delete();
        segs.add(f);
        return f;
    }

    private long usedBytes() {
        long n = 0;
        for (File f : segs) n += f.length();
        return n;
    }

    private MediaRecorder open(File seg) throws Exception {
        MediaRecorder r = new MediaRecorder();
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC);
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            r.setAudioChannels(1);
            r.setAudioSamplingRate(rate);
            r.setAudioEncodingBitRate(bitrate);
            long max = maxBytes - usedBytes();
            if (max < 64 * 1024) throw new IllegalStateException("אין מקום");
            r.setMaxFileSize(max);
            if (seg != null) r.setOutputFile(seg.getAbsolutePath());
            else if (target.pfd != null) r.setOutputFile(target.pfd.getFileDescriptor());
            else r.setOutputFile(target.file.getAbsolutePath());
            r.setOnInfoListener(new MediaRecorder.OnInfoListener() {
                @Override public void onInfo(MediaRecorder mr, int what, int extra) {
                    if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) limit.onLimit(true);
                }
            });
            r.setOnErrorListener(new MediaRecorder.OnErrorListener() {
                @Override public void onError(MediaRecorder mr, int what, int extra) {
                    Files.log("MediaRecorder שגיאה " + what + "/" + extra);
                    limit.onLimit(false);
                }
            });
            r.prepare();
            r.start();
        } catch (Exception e) {
            r.release();
            if (seg != null) {
                seg.delete();
                segs.remove(seg);
            }
            throw e;
        }
        return r;
    }

    @Override public void pause() throws Exception {
        if (segmented) closeSegment();
        else rec.pause();
    }

    @Override public void resume() throws Exception {
        if (segmented) rec = open(nextSegment());
        else rec.resume();
    }

    /** סוגר את הקטע הנוכחי. קטע קצר מדי (MediaRecorder זורק ב-stop) - נמחק. */
    private void closeSegment() {
        if (rec == null) return;
        File cur = segs.isEmpty() ? null : segs.get(segs.size() - 1);
        try {
            rec.stop();
        } catch (RuntimeException e) {
            // קצר מדי - או שכבר נעצר לבד כשהגיע לגודל המרבי (ואז הקובץ תקין)
            if (cur != null && cur.length() < 2000) {
                cur.delete();
                segs.remove(cur);
            }
        }
        rec.release();
        rec = null;
    }

    @Override public boolean stop() {
        if (segmented) {
            closeSegment();
            if (segs.isEmpty()) return false;
            if (segs.size() == 1) {
                File only = segs.get(0);
                target.file.delete();
                boolean ok = only.renameTo(target.file);
                if (!ok) only.delete();
                return ok;
            }
            long us = Mp4Join.join(segs, target.file);
            for (File f : segs) f.delete();
            return us > 0;
        }
        boolean ok;
        try {
            rec.stop();
            ok = true;
        } catch (RuntimeException e) {
            ok = outputLength() > 2000;
        }
        rec.release();
        rec = null;
        return ok;
    }

    private long outputLength() {
        try {
            if (target.pfd != null) return target.pfd.getStatSize();
            return target.file.length();
        } catch (Throwable t) {
            return 0;
        }
    }

    @Override public int amplitude() {
        try {
            return rec == null ? 0 : rec.getMaxAmplitude();
        } catch (Throwable t) {
            return 0;
        }
    }
}
