package com.livingschool.os;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;
import org.vosk.android.StorageService;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Instant, grammar-restricted offline Vosk command recognizer with live audio-level checks.
 * - Restricts Vosk to robot movement phrases for high accuracy in echoey classrooms/hallways.
 * - Inspects partial results every ~100 ms so commands trigger immediately without waiting for silence.
 * - Reports whether real microphone energy was heard so silent/muted external USB mics are caught.
 */
final class OfflineCommands {
    private static final String TAG = "RobotSpeech";
    private static final String COMMAND_GRAMMAR = "["
            + "\"turn left\", \"left\", \"turn right\", \"right\", "
            + "\"turn around\", \"turn one eighty\", \"turn three sixty\", \"full spin\", "
            + "\"move forward\", \"go forward\", \"go straight\", \"forward\", "
            + "\"move back\", \"go back\", \"backward\", \"backwards\", \"reverse\", "
            + "\"stop\", \"emergency stop\", \"robot stop\", \"please\", \"[unk]\""
            + "]";
    private static final long LISTEN_WINDOW_MS = 6000L;
    private static final int SILENCE_PEAK_THRESHOLD = 140;
    private static final int SPEECH_PEAK_THRESHOLD = 650;

    interface Listener {
        void ready();
        void result(String phrase, boolean heardAudio, boolean micSilent);
        void failed(String why);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile int epoch;
    private Model model;
    private boolean loading, closed;
    private Listener pending;

    void listen(Context context, Listener listener) {
        if (closed) return;
        int id = ++epoch;
        if (model != null) {
            worker.execute(() -> capture(id, listener));
            return;
        }
        pending = listener;
        if (loading) return;
        loading = true;
        StorageService.unpack(context.getApplicationContext(), "vosk-model-small-en-us-0.15", "commands", m -> {
            loading = false;
            if (closed) { m.close(); return; }
            model = m;
            Listener next = pending;
            pending = null;
            if (next != null) listen(context, next);
        }, e -> {
            loading = false;
            String detail = e == null ? "unpack failed" : (e.getClass().getSimpleName() + ": " + e.getMessage());
            Log.e(TAG, "Vosk model unpack failed: " + detail);
            Listener next = pending;
            pending = null;
            if (next != null) next.failed("Could not load offline speech model (" + detail + ")");
        });
    }

    private Recognizer createRecognizer() throws IOException {
        try {
            return new Recognizer(model, 16000f, COMMAND_GRAMMAR);
        } catch (Exception grammarErr) {
            Log.w(TAG, "Vosk grammar init fallback to open vocab: " + grammarErr.getMessage());
            return new Recognizer(model, 16000f);
        }
    }

    private void capture(int id, Listener l) {
        if (epoch != id) return;
        AudioRecord mic = null;
        String phrase = "", problem = null;
        int maxPeak = 0;
        try (Recognizer decoder = createRecognizer()) {
            int mono = AudioFormat.CHANNEL_IN_MONO, pcm = AudioFormat.ENCODING_PCM_16BIT;
            int bufSize = Math.max(16000, AudioRecord.getMinBufferSize(16000, mono, pcm));
            mic = new AudioRecord(MediaRecorder.AudioSource.MIC, 16000, mono, pcm, bufSize);
            if (epoch != id) return;
            if (mic.getState() != AudioRecord.STATE_INITIALIZED) {
                throw new IllegalStateException("AudioRecord not initialized");
            }
            mic.startRecording();
            if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                throw new IllegalStateException("Microphone busy or unavailable");
            }
            main.post(() -> { if (epoch == id) l.ready(); });

            short[] samples = new short[1600]; // 100 ms chunks at 16 kHz
            long until = SystemClock.elapsedRealtime() + LISTEN_WINDOW_MS;
            while (epoch == id && SystemClock.elapsedRealtime() < until) {
                int n = mic.read(samples, 0, samples.length);
                if (n <= 0) throw new IllegalStateException("Microphone read returned " + n);
                for (int i = 0; i < n; i++) {
                    int a = Math.abs((int) samples[i]);
                    if (a > maxPeak) maxPeak = a;
                }
                if (decoder.acceptWaveForm(samples, n)) {
                    String text = clean(new JSONObject(decoder.getResult()).optString("text"));
                    if (!VoicePhrase.parse(text).isEmpty()) {
                        phrase = text;
                        break;
                    }
                    if (!text.isEmpty()) phrase = text;
                } else {
                    // Instant partial match: trigger immediately as soon as a valid command is heard!
                    String partial = clean(new JSONObject(decoder.getPartialResult()).optString("partial"));
                    if (!VoicePhrase.parse(partial).isEmpty()) {
                        phrase = partial;
                        break;
                    }
                }
            }
            if (epoch == id && VoicePhrase.parse(phrase).isEmpty()) {
                String fin = clean(new JSONObject(decoder.getFinalResult()).optString("text"));
                if (!fin.isEmpty()) phrase = fin;
            }
        } catch (Exception | LinkageError e) {
            String msg = e.getMessage();
            problem = "Offline mic error - " + e.getClass().getSimpleName() + (msg == null ? "" : ": " + msg);
            Log.e(TAG, problem, e);
        } finally {
            if (mic != null) {
                try { mic.stop(); } catch (Exception ignored) {}
                mic.release();
            }
        }

        final String text = phrase;
        final String error = problem;
        final boolean heardAudio = maxPeak >= SPEECH_PEAK_THRESHOLD;
        final boolean micSilent = maxPeak < SILENCE_PEAK_THRESHOLD;
        Log.i(TAG, "offline capture done text='" + text + "' peak=" + maxPeak + " err=" + error);
        main.post(() -> {
            if (epoch != id) return;
            if (error != null) l.failed(error);
            else l.result(text, heardAudio, micSilent);
        });
    }

    private static String clean(String raw) {
        if (raw == null) return "";
        return raw.replace("[unk]", " ").trim().replaceAll("\\s+", " ");
    }

    void cancel() { epoch++; pending = null; }

    void close() {
        cancel();
        closed = true;
        worker.execute(() -> { if (model != null) model.close(); });
        worker.shutdown();
    }
}
