package fr.killian.djparties.client.audio;

import com.mojang.logging.LogUtils;
import fr.killian.djparties.client.AudioCache;
import fr.killian.djparties.dj.DeckState;
import fr.killian.djparties.dj.MixState;
import fr.killian.djparties.dsp.MixerCore;
import fr.killian.djparties.dsp.PcmTrack;
import java.nio.ShortBuffer;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import org.lwjgl.BufferUtils;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC10;
import org.slf4j.Logger;

/**
 * Le son d'une platine entendu par ce joueur : un mixeur logiciel ({@link MixerCore}) rend le melange en blocs de 2048 images
 * dans un fil a part et les envoie a une source OpenAL en flux. Tout le melange est fait ici, sur chaque client :
 * le reseau n'envoie que des reglages.
 */
public final class MixSession {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int FRAMES = 1024;
    private static final int BUFFERS = 4;

    public final BlockPos pos;
    private final MixerCore core = new MixerCore();
    private final CompletableFuture<PcmTrack>[] loading = new CompletableFuture[2];
    private final String[] wantedTrack = {"", ""};
    private final String[] loadingTrack = {"", ""};
    private final String[] queuedTrack = {"", ""};
    private final int[] bump = new int[2];
    private volatile boolean local;
    private volatile float listenerGain;
    private float occlusion,room;
    private volatile float volume = 1f;
    private volatile boolean running = true;
    private volatile boolean audible;
    private volatile String problem = "";
    private long lastSyncMs = System.currentTimeMillis();
    private Thread thread;
    /** Image d'etat (positions, vu-metres) lue par l'ecran du DJ. */
    private volatile long lastBlockNanos;
    private volatile long framesRendered;
    /** Optional passive instrumentation: receives exactly the PCM sent to OpenAL. No effect unless a QA recorder attaches. */
    @FunctionalInterface public interface PcmTap {void accept(long renderNanos,ShortBuffer samples);}
    private volatile PcmTap pcmTap;
    public void setPcmTap(PcmTap tap){pcmTap=tap;}

    public MixSession(BlockPos pos, boolean local) {
        this.pos = pos;
        this.local = local;
        thread = new Thread(this::run, "djparties-mixer-" + pos.toShortString());
        thread.setDaemon(true);
        thread.start();
    }

    public boolean isLocal() {
        return local;
    }

    public long lastSyncMs() {
        return lastSyncMs;
    }

    public MixerCore core() {
        return core;
    }

    public boolean audible() {
        return audible;
    }

    public String problem() {
        return problem;
    }

    public long framesRendered() {
        return framesRendered;
    }

    public float listenerGain() {
        return listenerGain;
    }

    public void setRoom(float blocked,float wet){
        occlusion=blocked;room=wet;core.setRoom(wet,blocked);
    }
    public float occlusion(){return occlusion;}
    public void setListenerGain(float g) {
        listenerGain = g;
    }

    public void setVolume(float v) {
        volume = v;
    }

    /** Nouvel etat (venu du serveur, ou du DJ lui-meme). Fil principal. */
    public void update(MixState incoming, boolean fromServer) {
        lastSyncMs = System.currentTimeMillis();
        MixState s = incoming.copy();
        for (int i = 0; i < 2; i++) {
            DeckState d = s.deck(i);
            var voice = core.voice(i);
            if (!d.trackId.equals(wantedTrack[i])) {
                wantedTrack[i] = d.trackId;
                loading[i] = null;
                loadingTrack[i] = "";
                queuedTrack[i] = "";
                voice.queueTrack("", null);
                if (d.hasTrack()) request(d.trackId);
            }
            // L'horloge auditeur se recale en douceur sur les petits ecarts.
            float correction = 1f;
            if (fromServer && d.playing && !d.scratch && voice.hasAudio() && voice.loadedId().equals(d.trackId)) {
                long error = d.positionMs - voice.positionMs();
                if (d.loop && d.loopEndMs > d.loopStartMs) {
                    long length = d.loopEndMs - d.loopStartMs;
                    error = Math.floorMod(error + length / 2, length) - length / 2;
                }
                if (Math.abs(error) > 1500) bump[i]++;
                else if (Math.abs(error) > 60) correction = 1f + Math.max(-0.035f, Math.min(0.035f, error / 4000f));
            }
            voice.setClockCorrection(correction);
            d.seekSerial = d.seekSerial * 64 + (bump[i] & 63);
        }
        core.setState(s);
        pollLoading();
    }

    /** Appele a chaque tick client : lance ou termine les chargements de pistes. */
    public void tick() {
        pollLoading();
    }

    private void pollLoading() {
        for (int i = 0; i < 2; i++) {
            String want = wantedTrack[i];
            if (want.isEmpty() || want.equals(core.voice(i).loadedId()) || want.equals(queuedTrack[i])) {
                continue;
            }
            CompletableFuture<PcmTrack> f = loading[i];
            if (f == null || !want.equals(loadingTrack[i])) {
                f = TrackLoader.get(want);
                loading[i] = f;
                loadingTrack[i] = want;
            }
            if (f != null && f.isDone()) {
                String decodedId = loadingTrack[i];
                loading[i] = null;
                loadingTrack[i] = "";
                if (!f.isCompletedExceptionally() && want.equals(decodedId)) {
                    queuedTrack[i]=decodedId;
                    core.voice(i).queueTrack(decodedId, f.join());
                    problem = "";
                } else {
                    problem = "decodage";
                }
            } else if (f == null) {
                request(want);
            }
        }
    }

    /** Le DJ passe par son menu ouvert ; un auditeur, par la platine proche. */
    private void request(String trackId) {
        if (local) {
            AudioCache.request(trackId);
        } else {
            AudioCache.requestNear(trackId, pos);
        }
    }

    /**
     * Le DJ ouvre son ecran : cette session, deja audible comme celle d'un auditeur, devient la sienne. Meme mixeur, meme source
     * OpenAL, meme position : le son ne bronche pas (la recreer coupait le son un instant, le temps de tout rouvrir).
     */
    public void promote() {
        local = true;
        core.voice(0).setClockCorrection(1f);
        core.voice(1).setClockCorrection(1f);
        lastSyncMs = System.currentTimeMillis();
    }

    /** Le DJ ferme son ecran : la session continue comme celle d'un auditeur (et s'eteindra si le serveur n'envoie plus rien). */
    public void demote() {
        local = false;
        core.setCue(0, false);   // plus d'ecran : plus de casque
        core.setCue(1, false);
        lastSyncMs = System.currentTimeMillis();
    }

    public void close() {
        running = false;
    }

    // ------------------------------------------------------------------ fil du mixeur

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
                AL10.alSourcef(source, AL10.AL_GAIN, 1f);
                alOk = AL10.alGetError() == AL10.AL_NO_ERROR;
                if (!alOk) {
                    problem = "openal";
                }
            } else {
                problem = "pas de peripherique audio";
            }
        } catch (Throwable t) {
            LOGGER.warn("[DJParties] OpenAL indisponible : {}", t.toString());
            problem = "openal";
        }
        float[] mix = new float[FRAMES * 2];
        ShortBuffer pcm = BufferUtils.createShortBuffer(FRAMES * 2);
        try {
            if (alOk) {
                for (int b : buffers) {
                    fill(b, mix, pcm);
                    AL10.alSourceQueueBuffers(source, b);
                }
                AL10.alSourcePlay(source);
            }
            long next = System.nanoTime();
            while (running) {
                if (alOk) {
                    int done = AL10.alGetSourcei(source, AL10.AL_BUFFERS_PROCESSED);
                    while (done-- > 0) {
                        int b = AL10.alSourceUnqueueBuffers(source);
                        fill(b, mix, pcm);
                        AL10.alSourceQueueBuffers(source, b);
                    }
                    if (AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) != AL10.AL_PLAYING) {
                        AL10.alSourcePlay(source); // sous-alimentation : on repart
                    }
                    audible = true;
                    sleepMs(6);
                } else {
                    // Sans peripherique audio le mixeur tourne quand meme, en temps reel : positions et vu-metres restent vrais.
                    core.render(mix, FRAMES, listenerGain * volume, volume);
                    framesRendered += FRAMES;
                    next += (long) (FRAMES * 1e9 / MixerCore.RATE);
                    long wait = (next - System.nanoTime()) / 1_000_000;
                    if (wait > 0) {
                        sleepMs(wait);
                    } else {
                        next = System.nanoTime();
                    }
                }
            }
        } catch (Throwable t) {
            LOGGER.warn("[DJParties] mixeur arrete : {}", t.toString());
            problem = "erreur";
        } finally {
            if (alOk) {
                try {
                    AL10.alSourceStop(source);
                    int queued = AL10.alGetSourcei(source, AL10.AL_BUFFERS_QUEUED);
                    while (queued-- > 0) {
                        AL10.alSourceUnqueueBuffers(source);
                    }
                    AL10.alDeleteSources(source);
                    AL10.alDeleteBuffers(buffers);
                } catch (Throwable ignored) {
                    // le contexte a pu disparaitre avec le moteur de son
                }
            }
        }
    }

    private void fill(int buffer, float[] mix, ShortBuffer pcm) {
        core.render(mix, FRAMES, listenerGain * volume, volume);
        framesRendered += FRAMES;
        pcm.clear();
        for (float v : mix) {
            pcm.put((short) Math.max(-32768, Math.min(32767, Math.round(v * 32767f))));
        }
        pcm.flip();
        PcmTap tap=pcmTap;if(tap!=null){try{tap.accept(System.nanoTime(),pcm.asReadOnlyBuffer());}catch(RuntimeException e){pcmTap=null;LOGGER.warn("[DJParties] PCM tap failed",e);}}
        AL10.alBufferData(buffer, AL10.AL_FORMAT_STEREO16, pcm, MixerCore.RATE);
    }

    private static void sleepMs(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
