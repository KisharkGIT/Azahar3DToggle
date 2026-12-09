package dev.mmrock9.azahar3dtoggle;

import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Instant replay: encodes the screen (and optionally game audio and the mic) all the time, keeps
 * only the last few seconds of encoded video and audio in memory, and writes them to an MP4 when
 * asked. Nothing touches storage until a clip is saved.
 */
final class ReplayRecorder {

    static final class Settings {
        int seconds = 30;
        boolean gameAudio = true;
        boolean mic = false;
        int width = 1920, height = 1080, dpi = 320;
        int bitrate = 8_000_000;
        int fps = 30;
    }

    private static final class Sample {
        final byte[] data;
        final long ptsUs;
        final int flags;

        Sample(ByteBuffer src, MediaCodec.BufferInfo info) {
            data = new byte[info.size];
            src.position(info.offset);
            src.limit(info.offset + info.size);
            src.get(data);
            ptsUs = info.presentationTimeUs;
            flags = info.flags;
        }

        boolean key() { return (flags & MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0; }
    }

    private static final int SAMPLE_RATE = 48000;

    private final Settings settings;
    private final MediaProjection projection;
    private final ArrayDeque<Sample> video = new ArrayDeque<>();
    private final ArrayDeque<Sample> audio = new ArrayDeque<>();
    private volatile MediaFormat videoFormat, audioFormat;
    private MediaCodec videoCodec, audioCodec;
    private VirtualDisplay display;
    private Surface inputSurface;
    private HandlerThread codecThread;
    private Thread audioThread;
    private volatile boolean running;
    private AudioRecord gameRecord, micRecord;
    /** What went wrong starting audio, if anything (video keeps going without it). */
    volatile String audioProblem;

    ReplayRecorder(MediaProjection projection, Settings settings) {
        this.projection = projection;
        this.settings = settings;
    }

    void start() throws Exception {
        running = true;
        codecThread = new HandlerThread("replay-video");
        codecThread.start();
        Handler h = new Handler(codecThread.getLooper());

        MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, settings.width, settings.height);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        f.setInteger(MediaFormat.KEY_BIT_RATE, settings.bitrate);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, settings.fps);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        // Keep sending frames when the picture doesn't change, so clips have a steady frame rate
        f.setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 1_000_000L / settings.fps);
        videoCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        videoCodec.setCallback(new MediaCodec.Callback() {
            @Override public void onInputBufferAvailable(MediaCodec c, int i) {}

            @Override public void onOutputBufferAvailable(MediaCodec c, int i, MediaCodec.BufferInfo info) {
                try {
                    if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        ByteBuffer b = c.getOutputBuffer(i);
                        if (b != null) add(video, new Sample(b, info));
                    }
                    c.releaseOutputBuffer(i, false);
                } catch (Exception ignored) {
                }
            }

            @Override public void onError(MediaCodec c, MediaCodec.CodecException e) {}

            @Override public void onOutputFormatChanged(MediaCodec c, MediaFormat format) {
                videoFormat = format;
            }
        }, h);
        videoCodec.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        inputSurface = videoCodec.createInputSurface();
        videoCodec.start();
        display = projection.createVirtualDisplay("Replay", settings.width, settings.height, settings.dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, inputSurface, null, h);

        if (settings.gameAudio || settings.mic) startAudio();
    }

    private void startAudio() {
        try {
            AudioFormat pcm = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                    .build();
            int min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT);
            int bufBytes = Math.max(min * 2, 16384);
            if (settings.gameAudio && Build.VERSION.SDK_INT >= 29) {
                AudioPlaybackCaptureConfiguration cfg = new AudioPlaybackCaptureConfiguration.Builder(projection)
                        .addMatchingUsage(AudioAttributes.USAGE_GAME)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                        .build();
                gameRecord = new AudioRecord.Builder()
                        .setAudioFormat(pcm)
                        .setBufferSizeInBytes(bufBytes)
                        .setAudioPlaybackCaptureConfig(cfg)
                        .build();
            }
            if (settings.mic) {
                micRecord = new AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT, bufBytes);
            }
            MediaFormat af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 2);
            af.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            af.setInteger(MediaFormat.KEY_BIT_RATE, 160_000);
            af.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
            audioCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            audioCodec.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            audioCodec.start();
            if (gameRecord != null) gameRecord.startRecording();
            if (micRecord != null) micRecord.startRecording();
        } catch (Exception e) {
            audioProblem = e.getMessage() == null ? e.toString() : e.getMessage();
            releaseAudio();
            return;
        }
        audioThread = new Thread(new Runnable() {
            @Override public void run() { audioLoop(); }
        }, "replay-audio");
        audioThread.start();
    }

    private void audioLoop() {
        final int frames = 1024;
        byte[] game = new byte[frames * 4];
        byte[] mic = new byte[frames * 4];
        long start = System.nanoTime() / 1000;
        long written = 0;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (running) {
            int n;
            if (gameRecord != null) {
                n = gameRecord.read(game, 0, game.length);
                if (micRecord != null) {
                    int m = micRecord.read(mic, 0, n > 0 ? n : mic.length, AudioRecord.READ_NON_BLOCKING);
                    mix(game, mic, Math.max(0, Math.min(n, m)));
                }
            } else {
                n = micRecord.read(game, 0, game.length);
            }
            if (n <= 0) continue;
            try {
                int in = audioCodec.dequeueInputBuffer(10_000);
                if (in >= 0) {
                    ByteBuffer b = audioCodec.getInputBuffer(in);
                    b.clear();
                    int len = Math.min(n, b.remaining());
                    b.put(game, 0, len);
                    long pts = start + written * 1_000_000L / SAMPLE_RATE;
                    written += len / 4;
                    audioCodec.queueInputBuffer(in, 0, len, pts, 0);
                }
                int out;
                while ((out = audioCodec.dequeueOutputBuffer(info, 0)) != MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        audioFormat = audioCodec.getOutputFormat();
                    } else if (out >= 0) {
                        if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            add(audio, new Sample(audioCodec.getOutputBuffer(out), info));
                        }
                        audioCodec.releaseOutputBuffer(out, false);
                    }
                }
            } catch (Exception e) {
                audioProblem = e.toString();
                return;
            }
        }
    }

    /** Adds the mic into the game audio (16-bit stereo), clipping instead of wrapping. */
    private static void mix(byte[] into, byte[] add, int bytes) {
        for (int i = 0; i + 1 < bytes; i += 2) {
            int a = (short) ((into[i] & 0xFF) | (into[i + 1] << 8));
            int b = (short) ((add[i] & 0xFF) | (add[i + 1] << 8));
            int s = Math.max(-32768, Math.min(32767, a + b));
            into[i] = (byte) s;
            into[i + 1] = (byte) (s >> 8);
        }
    }

    /** Appends, then drops what's older than the window (video always starts on a key frame). */
    private void add(ArrayDeque<Sample> q, Sample s) {
        synchronized (q) {
            q.addLast(s);
            long cutoff = s.ptsUs - settings.seconds * 1_000_000L;
            if (q == video) {
                // Drop everything before the newest key frame that's still older than the cutoff
                Sample lastOldKey = null;
                for (Sample x : q) {
                    if (x.ptsUs > cutoff) break;
                    if (x.key()) lastOldKey = x;
                }
                if (lastOldKey != null) {
                    while (q.peekFirst() != lastOldKey) q.pollFirst();
                }
            } else {
                while (!q.isEmpty() && q.peekFirst().ptsUs < cutoff - 1_000_000L) q.pollFirst();
            }
        }
    }

    /** Seconds of video currently held. */
    float bufferedSeconds() {
        synchronized (video) {
            if (video.size() < 2) return 0;
            return (video.peekLast().ptsUs - video.peekFirst().ptsUs) / 1e6f;
        }
    }

    /** Writes what's buffered to an MP4. Returns its length in seconds. */
    float save(File out) throws Exception {
        List<Sample> v, a;
        synchronized (video) { v = new ArrayList<>(video); }
        synchronized (audio) { a = new ArrayList<>(audio); }
        while (!v.isEmpty() && !v.get(0).key()) v.remove(0);
        if (v.isEmpty() || videoFormat == null) throw new IllegalStateException("Nothing recorded yet");
        long start = v.get(0).ptsUs;
        MediaMuxer mux = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        int vt = mux.addTrack(videoFormat);
        int at = -1;
        if (audioFormat != null && !a.isEmpty()) at = mux.addTrack(audioFormat);
        mux.start();
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long last = start;
        for (Sample s : v) {
            info.set(0, s.data.length, s.ptsUs - start, s.flags);
            mux.writeSampleData(vt, ByteBuffer.wrap(s.data), info);
            last = s.ptsUs;
        }
        if (at >= 0) {
            for (Sample s : a) {
                if (s.ptsUs < start || s.ptsUs > last) continue;
                info.set(0, s.data.length, s.ptsUs - start, s.flags);
                mux.writeSampleData(at, ByteBuffer.wrap(s.data), info);
            }
        }
        mux.stop();
        mux.release();
        return (last - start) / 1e6f;
    }

    private void releaseAudio() {
        try { if (gameRecord != null) { gameRecord.stop(); gameRecord.release(); } } catch (Exception ignored) {}
        try { if (micRecord != null) { micRecord.stop(); micRecord.release(); } } catch (Exception ignored) {}
        try { if (audioCodec != null) { audioCodec.stop(); audioCodec.release(); } } catch (Exception ignored) {}
        gameRecord = null;
        micRecord = null;
        audioCodec = null;
    }

    void stop() {
        running = false;
        try { if (audioThread != null) audioThread.join(500); } catch (InterruptedException ignored) {}
        releaseAudio();
        try { if (display != null) display.release(); } catch (Exception ignored) {}
        try { if (videoCodec != null) { videoCodec.stop(); videoCodec.release(); } } catch (Exception ignored) {}
        try { if (inputSurface != null) inputSurface.release(); } catch (Exception ignored) {}
        if (codecThread != null) codecThread.quitSafely();
        synchronized (video) { video.clear(); }
        synchronized (audio) { audio.clear(); }
    }
}
