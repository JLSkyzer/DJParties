package fr.killian.djparties.client.audio;

import com.mojang.logging.LogUtils;
import fr.killian.djparties.client.AudioCache;
import fr.killian.djparties.dsp.PcmTrack;
import java.nio.ShortBuffer;
import java.util.ArrayDeque;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.slf4j.Logger;

/**
 * Ecoute d'un son depuis l'ordinateur, pour choisir ses reperes a l'oreille. Une seule source OpenAL en flux, lue a la
 * position demandee, sans effet ni distance (c'est un casque, pas la fete). Rien ne passe par le reseau : le son vient du cache
 * du client, demande au serveur la premiere fois.
 *
 * <p>Fil principal : {@link #tick}, {@link #play}, {@link #pause}, {@link #seek}, {@link #positionMs}. Le fil
 * {@code djparties-preview} lit et envoie les echantillons. Sans peripherique audio, la position avance quand meme au rythme
 * de l'horloge (comme {@link MixSession}), ce qui permet de tout verifier sur une machine sans carte son.
 */
public final class TrackPreview {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int FRAMES = 2048;
    private static final int BUFFERS = 3;

    private String id = "";
    private CompletableFuture<PcmTrack> loading;
    private boolean wantPlay;
    private long wantFromMs;
    private boolean failed;

    private volatile PcmTrack pcm;
    private volatile boolean playing;
    private volatile boolean ended;
    private volatile long seekFrame = -1;
    private volatile long shownFrame;
    private volatile float gain = 1f;
    private volatile boolean running = true;
    private Thread thread;

    // ------------------------------------------------------------------ fil principal

    /** A appeler a chaque image avec le son choisi (ou null). Un autre son arrete l'ecoute. */
    public void tick(String selectedId) {
        String now = selectedId == null ? "" : selectedId;
        if (!now.equals(id)) {
            reset(now);
        }
        updateGain();
        if (id.isEmpty() || !wantPlay) {
            return;
        }
        if (pcm == null) {
            if (loading == null) {
                loading = TrackLoader.get(id);
                if (loading == null) {
                    AudioCache.request(id);   // pas encore dans le cache du client : le serveur l'envoie
                }
            }
            if (loading != null && loading.isDone()) {
                if (loading.isCompletedExceptionally()) {
                    failed = true;
                    wantPlay = false;
                } else {
                    pcm = loading.join();
                }
                loading = null;
            }
        }
        if (pcm != null) {
            begin(wantFromMs);
        }
    }

    private void reset(String newId) {
        playing = false;
        wantPlay = false;
        failed = false;
        loading = null;
        pcm = null;
        ended = false;
        seekFrame = -1;
        shownFrame = 0;
        id = newId;
    }

    private void begin(long fromMs) {
        wantPlay = false;
        ended = false;
        PcmTrack t = pcm;
        long frame = Math.max(0, Math.min(t.frames - 1, fromMs * t.sampleRate / 1000));
        shownFrame = frame;
        seekFrame = frame;
        playing = true;
        startThread();
    }

    /** Lance l'ecoute a {@code fromMs}. Si le son n'est pas encore pret, elle demarre toute seule des qu'il l'est. */
    public void play(long fromMs) {
        if (id.isEmpty()) {
            return;
        }
        failed = false;
        wantPlay = true;
        wantFromMs = Math.max(0, fromMs);
    }

    public void pause() {
        wantPlay = false;
        playing = false;
    }

    /** Saute a {@code ms} sans interrompre l'ecoute. */
    public void seek(long ms) {
        PcmTrack t = pcm;
        if (t != null) {
            long frame = Math.max(0, Math.min(t.frames - 1, ms * t.sampleRate / 1000));
            shownFrame = frame;
            seekFrame = frame;
        }
    }

    /** Vrai si le son est en train de jouer. */
    public boolean isPlaying() {
        return playing;
    }

    /** Vrai tant qu'on attend le son (telechargement, decodage) pour demarrer. */
    public boolean isLoading() {
        return wantPlay;
    }

    public boolean failed() {
        return failed;
    }

    /** Position entendue, en ms (0 si rien n'est charge). */
    public long positionMs() {
        PcmTrack t = pcm;
        return t == null ? 0 : shownFrame * 1000 / t.sampleRate;
    }

    /** Vrai une fois, quand le son est arrive au bout. */
    public boolean pollEnded() {
        boolean e = ended;
        ended = false;
        return e;
    }

    public void close() {
        running = false;
        playing = false;
        wantPlay = false;
    }

    private void updateGain() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null) {
            gain = mc.options.getSoundSourceVolume(SoundSource.MASTER) * mc.options.getSoundSourceVolume(SoundSource.RECORDS);
        }
    }

    /** Pour les essais : donne directement le son decode, sans passer par le cache ni le reseau. */
    public void setTrackForTest(String trackId, PcmTrack track) {
        reset(trackId);
        pcm = track;
    }

    private void startThread() {
        if (thread == null) {
            thread = new Thread(this::run, "djparties-preview");
            thread.setDaemon(true);
            thread.start();
        }
    }

    // ------------------------------------------------------------------ fil de lecture

    private void run() {
        int source = 0;
        int[] buffers = new int[BUFFERS];
        boolean alOk = false;
        try {
            if (ALC10.alcGetCurrentContext() != 0) {
                AL10.alGetError();
                source = AL10.alGenSources();
                AL10.alGenBuffers(buffers);
                AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
                AL10.alSource3f(source, AL10.AL_POSITION, 0, 0, 0);
                alOk = AL10.alGetError() == AL10.AL_NO_ERROR;
            }
        } catch (Throwable t) {
            LOGGER.warn("[DJParties] ecoute : OpenAL indisponible : {}", t.toString());
        }
        ShortBuffer chunk = BufferUtils.createShortBuffer(FRAMES * 2);
        ArrayDeque<Integer> free = new ArrayDeque<>();
        ArrayDeque<Integer> sizes = new ArrayDeque<>();
        for (int b : buffers) {
            free.add(b);
        }
        long cursor = 0;      // prochain echantillon a envoyer
        long base = 0;        // echantillon par lequel la file en cours a commence
        long processed = 0;   // echantillons deja joues (buffers rendus) depuis base
        boolean active = false;
        long last = System.nanoTime();
        try {
            while (running) {
                long nowNs = System.nanoTime();
                double dt = (nowNs - last) / 1e9;
                last = nowNs;
                PcmTrack t = pcm;
                long want = seekFrame;
                if (want >= 0) {
                    seekFrame = -1;
                    if (active) {
                        flush(source, buffers, free, sizes);
                        active = false;
                    }
                    shownFrame = want;
                }
                if (!playing || t == null) {
                    if (active) {
                        flush(source, buffers, free, sizes);
                        active = false;
                    }
                    sleep(15);
                    continue;
                }
                if (!alOk) {
                    shownFrame += (long) (dt * t.sampleRate);
                    if (shownFrame >= t.frames) {
                        finish(t);
                    }
                    sleep(10);
                    continue;
                }
                AL10.alSourcef(source, AL10.AL_GAIN, gain);
                if (!active) {
                    cursor = shownFrame;
                    base = shownFrame;
                    processed = 0;
                    active = true;
                }
                int done = AL10.alGetSourcei(source, AL10.AL_BUFFERS_PROCESSED);
                while (done-- > 0) {
                    free.add(AL10.alSourceUnqueueBuffers(source));
                    processed += sizes.poll();
                }
                while (!free.isEmpty() && cursor < t.frames) {
                    int b = free.poll();
                    int n = (int) Math.min(FRAMES, t.frames - cursor);
                    chunk.clear();
                    chunk.put(t.data, (int) cursor * 2, n * 2);
                    chunk.flip();
                    AL10.alBufferData(b, AL10.AL_FORMAT_STEREO16, chunk, t.sampleRate);
                    AL10.alSourceQueueBuffers(source, b);
                    sizes.add(n);
                    cursor += n;
                }
                if (!sizes.isEmpty() && AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING) {
                    AL10.alSourcePlay(source);   // depart, ou sous-alimentation
                }
                shownFrame = Math.min(t.frames, base + processed + AL10.alGetSourcei(source, AL11.AL_SAMPLE_OFFSET));
                if (cursor >= t.frames && sizes.isEmpty()) {
                    flush(source, buffers, free, sizes);
                    active = false;
                    finish(t);
                }
                sleep(8);
            }
        } catch (Throwable t) {
            LOGGER.warn("[DJParties] ecoute arretee : {}", t.toString());
            playing = false;
        } finally {
            if (alOk) {
                try {
                    AL10.alSourceStop(source);
                    AL10.alDeleteSources(source);
                    AL10.alDeleteBuffers(buffers);
                } catch (Throwable ignored) {
                    // le contexte a pu disparaitre avec le moteur de son
                }
            }
        }
    }

    private void finish(PcmTrack t) {
        shownFrame = t.frames;
        playing = false;
        ended = true;
    }

    private static void flush(int source, int[] buffers, ArrayDeque<Integer> free, ArrayDeque<Integer> sizes) {
        AL10.alSourceStop(source);
        int queued = AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED);
        while (queued-- > 0) {
            AL10.alSourceUnqueueBuffers(source);
        }
        free.clear();
        for (int b : buffers) {
            free.add(b);
        }
        sizes.clear();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
