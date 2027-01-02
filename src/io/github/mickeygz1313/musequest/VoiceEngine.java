package io.github.mickeygz1313.musequest;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Voz offline con Vosk (Apache-2.0), v2.2: wake word «Ei, Musse» por
 * gramática restringida (activa la LLAMADA de voz web, no dicta), vigilancia
 * de frase de colgar durante la llamada y dictado de texto aparte solo
 * cuando se toca su botón. Todo en el visor. El modelo pequeño en español
 * (~40 MB) se descarga una sola vez en el primer uso y queda en caché.
 * Nada de audio sale del dispositivo; solo el texto que el usuario envíe.
 */
public class VoiceEngine {

    public static final int MODE_OFF = 0;
    public static final int MODE_WAKE = 1;     // espera «Ei, Musse» -> llamada
    public static final int MODE_DICTATE = 2;  // dictado de texto (botón 🎙)
    public static final int MODE_HANGUP = 3;   // vigila «cuelga» en llamada
    public static final int MODE_QUESTION = 4; // pregunta en modo cámara: transcribe + silencio

    public interface Listener {
        void onModelProgress(String msg, int percent); // percent -1 = indeterminado
        void onListeningState(String state);           // waiting|dictating|open|paused|off
        void onWake();
        void onHangupPhrase();
        void onCameraPhrase();
        void onPartial(String text);
        void onFinal(String text);
        void onLevel(float level);
        void onError(String msg);
    }

    private static final String MODEL_URL =
            "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip";
    private static final String MODEL_ASSET = "vosk-model-small-en-us-0.15.zip";
    private static final int SAMPLE_RATE = 16000;
    private static final long SILENCE_MS = 2500;
    private static final long MAX_DICTATE_MS = 20000;
    private static final long MAX_QUESTION_MS = 60000;
    private static final long QUESTION_SILENCE_MS = 2800;
    private static final long NO_SPEECH_MS = 8000;
    // Beta8: wake/hangup grammars are built from the user's Muse name
    // ("Hey, <name>"), with "hey muse" always kept as a fallback.
    // Beta10: decoy phrases for other assistants ("hey meta", "hey alexa", …)
    // are in the grammar so Vosk can recognize them as themselves instead of
    // mapping them onto the nearest wake phrase ("hey muse"). Decoys are
    // explicitly ignored in isWake()/the wake loop and never wake the app.
    // The loose "hey musse"/"hey moose" variants are gone: they sat closest
    // to "hey meta" phonetically and were the main false-trigger path.
    private static final String[] DECOY_PHRASES = {
        "hey meta", "hey meta ai", "hey meta a i", "hi meta", "okay meta",
        "yo meta", "hey met a", "hey meadow",
        "hey alexa", "hi alexa", "hey google", "okay google", "hi google",
        "hey siri", "hi siri", "hey bixby", "hey cortana"
    };
    // Words that mark an utterance as aimed at another assistant. If one
    // appears, the whole utterance is suppressed (see decoyLatch).
    private static final String[] DECOY_WORDS = {
        "meta", "alexa", "google", "siri", "bixby", "cortana"
    };
    // Minimum average word confidence for the "hey muse" fallback, which is
    // only accepted on the endpoint (final) result, never on a partial.
    // "Hey, <typed name>" is not confidence-gated, so it cannot break it.
    private static final double MUSE_FALLBACK_MIN_CONF = 0.55;

    // 1.2 Beta1 wake sensitivity (Settings slider, default 50).
    // 50 = exactly the pre-1.2 behavior. Lower = stricter (fewer
    // false triggers): higher confidence bar, and the typed name
    // must arrive on the endpoint result instead of a partial.
    // Higher = looser confidence bar for the "hey muse" fallback.
    private int wakeSensitivity() {
        try {
            int v = ctx.getSharedPreferences("musse", Context.MODE_PRIVATE)
                    .getInt("wakeSensitivity", 50);
            return Math.max(0, Math.min(100, v));
        } catch (Exception e) { return 50; }
    }
    private double fallbackMinConf() {
        int sens = wakeSensitivity();
        if (sens == 50) return MUSE_FALLBACK_MIN_CONF;
        // 0 -> 0.85, 50 -> 0.55, 100 -> 0.30 (piecewise linear)
        return sens < 50 ? 0.85 - (sens / 50.0) * 0.30
                : 0.55 - ((sens - 50) / 50.0) * 0.25;
    }

    private java.util.Set<String> wakePhrases() {
        String n = MuseName.spokenOrDefault(ctx);
        java.util.Set<String> s = new java.util.HashSet<>();
        s.add("hey " + n); s.add("hi " + n);
        s.add("okay " + n); s.add("yo " + n);
        s.add("hey muse"); s.add("hi muse");
        return s;
    }

    private String wakeGrammar() {
        java.util.Set<String> wake = wakePhrases();
        StringBuilder g = new StringBuilder("[");
        for (String p : wake) g.append('"').append(p).append("\",");
        for (String d : DECOY_PHRASES) {
            if (!wake.contains(d)) g.append('"').append(d).append("\",");
        }
        g.append("\"what am i seeing\",\"what do you see\",\"what are you seeing\",\"[unk]\"]");
        return g.toString();
    }

    private String hangupGrammar() {
        String n = MuseName.spokenOrDefault(ctx);
        StringBuilder g = new StringBuilder(
            "[\"hang up\",\"end the call\",\"end call\",\"stop the call\","
            + "\"cancel the call\",\"goodbye\",");
        g.append("\"goodbye ").append(n).append("\",");
        if (!"muse".equals(n)) g.append("\"goodbye muse\",");
        g.append("\"what am i seeing\",\"what do you see\",\"what are you seeing\",\"[unk]\"]");
        return g.toString();
    }

    private final Context ctx;
    private final Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private volatile int mode = MODE_OFF;
    private volatile boolean paused = false;
    private volatile boolean running = false;
    private volatile boolean finishDictation = false;
    private Thread thread;
    private Model model;
    private volatile File questionWav;
    private FileOutputStream wavOut;
    private long wavBytes;

    /** En MODE_QUESTION, graba también el PCM en este WAV (la pregunta). */
    public void setQuestionWav(File f) { questionWav = f; }

    public VoiceEngine(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
    }

    public int getMode() { return mode; }
    public boolean isPaused() { return paused; }

    /** Termina el dictado en curso y entrega el texto reconocido. */
    public void finishDictation() { finishDictation = true; }

    public synchronized void setMode(int newMode) {
        mode = newMode;
        if (newMode == MODE_OFF) {
            stopThread();
            emitState("off");
        } else if (!paused) {
            restartThread();
        } else {
            emitState("paused");
        }
    }

    /** Pausa la escucha nativa (p. ej. cuando la web usa el micro). */
    public synchronized void setPaused(boolean p) {
        if (paused == p) return;
        paused = p;
        if (p) {
            stopThread();
            if (mode != MODE_OFF) emitState("paused");
        } else if (mode != MODE_OFF) {
            restartThread();
        }
    }

    public synchronized void shutdown() {
        mode = MODE_OFF;
        stopThread();
        if (model != null) {
            try { model.close(); } catch (Exception ignored) {}
            model = null;
        }
    }

    private void restartThread() {
        stopThread();
        running = true;
        thread = new Thread(this::runLoop, "musse-voice");
        thread.setDaemon(true);
        thread.start();
    }

    private void stopThread() {
        running = false;
        Thread t = thread;
        thread = null;
        if (t != null && t != Thread.currentThread()) {
            t.interrupt();
            try { t.join(600); } catch (InterruptedException ignored) {}
        }
    }

    private void emitState(String s) {
        ui.post(() -> listener.onListeningState(s));
    }

    private void emitError(String m) {
        ui.post(() -> listener.onError(m));
    }

    // ---------------------------------------------------------------- modelo

    private File modelDir() {
        return new File(ctx.getFilesDir(), "vosk-model-small-en-us-0.15");
    }

    private boolean ensureModel() {
        File dir = modelDir();
        if (new File(dir, ".ready").exists()) return true;
        // Bundled model first: extract from assets, no network needed.
        try {
            ui.post(() -> listener.onModelProgress("Preparing voice model…", -1));
            try (InputStream in = new BufferedInputStream(
                    ctx.getAssets().open(MODEL_ASSET))) {
                unzipStripTop(in, dir);
            }
            if (!running) return false;
            //noinspection ResultOfMethodCallIgnored
            new File(dir, ".ready").createNewFile();
            ui.post(() -> listener.onModelProgress("", 100));
            return true;
        } catch (Exception bundledFailed) {
            // Fall through to the network download as a fallback.
        }
        ui.post(() -> listener.onModelProgress(
                "Downloading the English voice model (~40 MB, one time only)…", -1));
        File zip = new File(ctx.getCacheDir(), "vosk-model.zip");
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(MODEL_URL).openConnection();
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(60000);
            long total = conn.getContentLengthLong();
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 FileOutputStream out = new FileOutputStream(zip)) {
                byte[] buf = new byte[65536];
                long done = 0;
                int n, lastPct = -1;
                while ((n = in.read(buf)) > 0) {
                    if (!running) return false;
                    out.write(buf, 0, n);
                    done += n;
                    if (total > 0) {
                        int pct = (int) (done * 100 / total);
                        if (pct != lastPct) {
                            lastPct = pct;
                            ui.post(() -> listener.onModelProgress(
                                    "Downloading voice model… " + pct + "%", pct));
                        }
                    }
                }
            }
            ui.post(() -> listener.onModelProgress("Preparing voice model…", -1));
            unzipStripTop(zip, dir);
            //noinspection ResultOfMethodCallIgnored
            new File(dir, ".ready").createNewFile();
            //noinspection ResultOfMethodCallIgnored
            zip.delete();
            ui.post(() -> listener.onModelProgress("", 100));
            return true;
        } catch (Exception e) {
            emitError("Couldn't download the voice model. "
                    + "Check the Wi-Fi and turn the mic on again.");
            return false;
        }
    }

    private void unzipStripTop(File zip, File dest) throws Exception {
        try (InputStream in = new BufferedInputStream(
                new java.io.FileInputStream(zip))) {
            unzipStripTop(in, dest);
        }
    }

    private void unzipStripTop(InputStream zipIn, File dest) throws Exception {
        String destPath = dest.getCanonicalPath();
        try (ZipInputStream zis = new ZipInputStream(zipIn)) {
            ZipEntry entry;
            byte[] buf = new byte[65536];
            while ((entry = zis.getNextEntry()) != null) {
                String name = entry.getName();
                int slash = name.indexOf('/');
                if (slash >= 0) name = name.substring(slash + 1);
                if (name.isEmpty()) continue;
                File out = new File(dest, name);
                if (!out.getCanonicalPath().startsWith(destPath)) continue; // zip-slip
                if (entry.isDirectory()) {
                    //noinspection ResultOfMethodCallIgnored
                    out.mkdirs();
                } else {
                    //noinspection ResultOfMethodCallIgnored
                    out.getParentFile().mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        int n;
                        while ((n = zis.read(buf)) > 0) fos.write(buf, 0, n);
                    }
                }
            }
        }
    }

    // ----------------------------------------------------------------- bucle

    private void runLoop() {
        if (!ensureModel()) return;
        try {
            if (model == null) model = new Model(modelDir().getAbsolutePath());
        } catch (Exception e) {
            emitError("The voice model couldn't load.");
            return;
        }
        int minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord recorder;
        try {
            recorder = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(minBuf, SAMPLE_RATE));
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
                throw new IllegalStateException("AudioRecord not initialized");
            }
        } catch (Exception e) {
            if (mode != MODE_HANGUP) emitError("Couldn't open the headset microphone.");
            else emitState("hangup-unavailable");
            return;
        }

        Recognizer recognizer = null;
        try {
            finishDictation = false;
            recognizer = newRecognizer();
            emitState(mode == MODE_DICTATE || mode == MODE_QUESTION ? "dictating"
                    : mode == MODE_HANGUP ? "hangup-watch" : "waiting");
            recorder.startRecording();
            if (mode == MODE_QUESTION && questionWav != null) {
                try {
                    wavOut = new FileOutputStream(questionWav);
                    wavOut.write(new byte[44]); // cabecera, se rellena al cerrar
                    wavBytes = 0;
                } catch (Exception ignored) { wavOut = null; }
            }
            short[] buf = new short[2048];
            String lastPartial = "";
            long lastChange = System.currentTimeMillis();
            long dictateStart = lastChange;
            boolean heardSpeech = false;

            while (running && mode != MODE_OFF) {
                int read = recorder.read(buf, 0, buf.length);
                if (read <= 0) {
                    Thread.sleep(20);
                    continue;
                }
                long sum = 0;
                for (int i = 0; i < read; i++) sum += (long) buf[i] * buf[i];
                float rms = (float) Math.sqrt(sum / (double) read) / 9000f;
                ui.post(() -> listener.onLevel(rms));
                if (wavOut != null) {
                    try {
                        byte[] pcm = new byte[read * 2];
                        for (int i = 0; i < read; i++) {
                            pcm[i * 2] = (byte) (buf[i] & 0xff);
                            pcm[i * 2 + 1] = (byte) ((buf[i] >> 8) & 0xff);
                        }
                        wavOut.write(pcm);
                        wavBytes += pcm.length;
                    } catch (Exception ignored) {}
                }

                boolean endpoint = recognizer.acceptWaveForm(buf, read);
                long now = System.currentTimeMillis();

                if (mode == MODE_WAKE || mode == MODE_HANGUP) {
                    // Gramática restringida: wake word o frase de colgar.
                    // Ojo: durante la llamada web el micro lo manda WebRTC
                    // (VOICE_COMMUNICATION tiene prioridad en Android); esta
                    // escucha puede recibir silencio. El botón de colgar es
                    // la vía segura; la frase es mejor esfuerzo.
                    String partial = parse(recognizer.getPartialResult(), "partial");
                    String resultJson = endpoint ? recognizer.getResult() : "";
                    String result = endpoint ? parse(resultJson, "text") : "";
                    if (isCamera(partial) || isCamera(result)) {
                        ui.post(listener::onCameraPhrase);
                        return;
                    }
                    if (mode == MODE_WAKE && partial != null
                            && !partial.isEmpty()
                            && !partial.equals(lastPartial)) {
                        lastPartial = partial;
                        String pp = partial;
                        ui.post(() -> listener.onPartial(pp));
                    }
                    boolean hit;
                    if (mode == MODE_WAKE) {
                        // Decoy latch: once this utterance names another
                        // assistant ("hey meta…"), suppress wake for the
                        // rest of it, even if a later partial morphs toward
                        // a wake phrase. Clears at the endpoint / silence.
                        if (isDecoy(partial) || isDecoy(result)) decoyLatch = true;
                        hit = !decoyLatch && (isWake(partial, false)
                                || isWake(result, true, avgWordConf(resultJson)));
                        if (endpoint || partial.isEmpty()) decoyLatch = false;
                    } else {
                        hit = isHangup(partial) || isHangup(result);
                    }
                    if (hit) {
                        if (mode == MODE_WAKE) ui.post(listener::onWake);
                        else ui.post(listener::onHangupPhrase);
                        return; // MainActivity decide el siguiente modo
                    }
                    continue;
                }

                // MODE_DICTATE: dictado de texto de una frase (botón 🎙)
                String partial = parse(recognizer.getPartialResult(), "partial");
                if (!partial.equals(lastPartial)) {
                    lastPartial = partial;
                    lastChange = now;
                    if (!partial.isEmpty()) {
                        heardSpeech = true;
                        String pp = partial;
                        ui.post(() -> listener.onPartial(pp));
                    }
                }
                String finalText = null;
                if (finishDictation) {
                    finalText = parse(recognizer.getFinalResult(), "text");
                    if (finalText.isEmpty()) finalText = lastPartial;
                } else if (endpoint) {
                    String r = parse(recognizer.getResult(), "text");
                    if (!r.isEmpty()) finalText = r;
                    else if (heardSpeech) finalText = lastPartial;
                } else if (heardSpeech && now - lastChange >
                        (mode == MODE_QUESTION ? QUESTION_SILENCE_MS : SILENCE_MS)) {
                    finalText = parse(recognizer.getFinalResult(), "text");
                    if (finalText.isEmpty()) finalText = lastPartial;
                } else if (now - dictateStart >
                        (mode == MODE_QUESTION ? MAX_QUESTION_MS : MAX_DICTATE_MS)) {
                    finalText = parse(recognizer.getFinalResult(), "text");
                    if (finalText.isEmpty()) finalText = lastPartial;
                } else if (mode != MODE_QUESTION && !heardSpeech
                        && now - dictateStart > NO_SPEECH_MS) {
                    finalText = "";
                }
                if (finalText != null) {
                    String text = finalText.trim();
                    ui.post(() -> listener.onFinal(text));
                    return; // MainActivity restaura wake o silencio
                }
            }
        } catch (InterruptedException ignored) {
        } catch (Exception e) {
            if (running && mode != MODE_HANGUP)
                emitError("Voice listening stopped because of an error.");
        } finally {
            closeWav();
            try { recorder.stop(); } catch (Exception ignored) {}
            recorder.release();
            if (recognizer != null) {
                try { recognizer.close(); } catch (Exception ignored) {}
            }
        }
    }

    private void closeWav() {
        if (wavOut == null) return;
        try {
            wavOut.close();
            // Rellena la cabecera WAV (PCM16 mono 16 kHz)
            java.io.RandomAccessFile raf = new java.io.RandomAccessFile(questionWav, "rw");
            long data = wavBytes;
            raf.seek(0);
            raf.writeBytes("RIFF");
            writeLe32(raf, 36 + data);
            raf.writeBytes("WAVEfmt ");
            writeLe32(raf, 16);
            writeLe16(raf, 1);      // PCM
            writeLe16(raf, 1);      // mono
            writeLe32(raf, SAMPLE_RATE);
            writeLe32(raf, SAMPLE_RATE * 2);
            writeLe16(raf, 2);      // block align
            writeLe16(raf, 16);     // bits
            raf.writeBytes("data");
            writeLe32(raf, data);
            raf.close();
        } catch (Exception ignored) {}
        wavOut = null;
    }

    private void writeLe32(java.io.RandomAccessFile raf, long v) throws Exception {
        raf.write((int) (v & 0xff));
        raf.write((int) ((v >> 8) & 0xff));
        raf.write((int) ((v >> 16) & 0xff));
        raf.write((int) ((v >> 24) & 0xff));
    }

    private void writeLe16(java.io.RandomAccessFile raf, int v) throws Exception {
        raf.write(v & 0xff);
        raf.write((v >> 8) & 0xff);
    }

    private Recognizer newRecognizer() throws Exception {
        Recognizer r = (mode == MODE_DICTATE || mode == MODE_QUESTION)
                ? new Recognizer(model, SAMPLE_RATE)
                : new Recognizer(model, SAMPLE_RATE,
                        mode == MODE_HANGUP ? hangupGrammar() : wakeGrammar());
        // Word timings/confidence in wake mode feed the beta10 fallback gate.
        r.setWords(mode == MODE_WAKE);
        return r;
    }

    private boolean isHangup(String text) {
        if (text == null) return false;
        String t = text.toLowerCase();
        return t.contains("hang up") || t.contains("end the call")
                || t.contains("end call") || t.contains("stop the call")
                || t.contains("cancel the call") || t.contains("goodbye");
    }

    private boolean isCamera(String text) {
        if (text == null) return false;
        String t = text.toLowerCase();
        return t.contains("what am i seeing") || t.contains("what are you seeing")
                || t.contains("what do you see");
    }

    // True while the current utterance has named another assistant.
    private boolean decoyLatch = false;

    private boolean isDecoy(String text) {
        if (text == null || text.isEmpty()) return false;
        String t = normalize(text);
        if (wakePhrases().contains(t)) return false; // user named their Muse e.g. "Meta"
        for (String d : DECOY_PHRASES) if (t.equals(d) || t.startsWith(d + " ")) return true;
        for (String w : DECOY_WORDS) {
            if ((" " + t + " ").contains(" " + w + " ")) return true;
        }
        return false;
    }

    private static String normalize(String text) {
        return text.toLowerCase().replaceAll("[^a-z ]", " ")
                .replaceAll("\\s+", " ").trim();
    }

    /**
     * Exact-phrase wake match only (beta10; was loose "contains muse").
     * "Hey, <typed name>" fires on a partial immediately. The "hey/hi muse"
     * fallback — the phrase "hey meta" used to be misheard as — fires only
     * on the endpoint result and only with enough word confidence, by which
     * point a real "hey meta" has resolved to the decoy and been latched out.
     * If the typed name IS "muse", it is treated as the fallback class.
     */
    private boolean isWake(String text, boolean endpoint) {
        return isWake(text, endpoint, -1);
    }

    private boolean isWake(String text, boolean endpoint, double avgConf) {
        if (text == null || text.isEmpty()) return false;
        String t = normalize(text);
        if (isDecoy(t)) return false;
        String n = MuseName.spokenOrDefault(ctx);
        if (!"muse".equals(n)) {
            if (t.equals("hey " + n) || t.equals("hi " + n)
                    || t.equals("okay " + n) || t.equals("yo " + n)) {
                // Strict end of the slider: wait for the finished
                // utterance + confidence, like the fallback always did.
                if (wakeSensitivity() < 35) {
                    return endpoint
                            && (avgConf < 0 || avgConf >= fallbackMinConf());
                }
                return true;
            }
        }
        if (t.equals("hey muse") || t.equals("hi muse")) {
            if (!endpoint) return false;
            return avgConf < 0 || avgConf >= fallbackMinConf();
        }
        return false;
    }

    /** Average per-word confidence from a Vosk result JSON, or -1 if absent. */
    private double avgWordConf(String resultJson) {
        try {
            org.json.JSONArray words =
                    new JSONObject(resultJson).optJSONArray("result");
            if (words == null || words.length() == 0) return -1;
            double sum = 0;
            for (int i = 0; i < words.length(); i++) {
                sum += words.getJSONObject(i).optDouble("conf", -1);
            }
            return sum / words.length();
        } catch (Exception e) {
            return -1;
        }
    }

    private String parse(String json, String key) {
        try {
            return new JSONObject(json).optString(key, "").trim();
        } catch (Exception e) {
            return "";
        }
    }
}
