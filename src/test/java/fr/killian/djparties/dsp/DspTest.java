package fr.killian.djparties.dsp;

import static org.junit.jupiter.api.Assertions.*;

import fr.killian.djparties.dj.DeckState;
import fr.killian.djparties.dj.MixState;
import org.junit.jupiter.api.Test;

class DspTest {
    private static final int RATE = MixerCore.RATE;

    private static PcmTrack tone(double freq, double seconds, double amp) {
        int n = (int) (RATE * seconds);
        short[] d = new short[n * 2];
        for (int i = 0; i < n; i++) {
            short v = (short) (Math.sin(2 * Math.PI * freq * i / RATE) * amp * 32767);
            d[2 * i] = v;
            d[2 * i + 1] = v;
        }
        return new PcmTrack(d, RATE);
    }

    private static double rms(float[] x, int from, int to) {
        double s = 0;
        for (int i = from; i < to; i++) {
            s += x[i] * x[i];
        }
        return Math.sqrt(s / (to - from));
    }

    /** Joue la piste A seule et rend l'energie (RMS) apres une phase d'etablissement. */
    private static double playRms(PcmTrack t, java.util.function.Consumer<DeckState> setup) {
        MixerCore core = new MixerCore();
        MixState s = new MixState();
        s.crossfader = -1;
        s.master = 1;
        s.a.trackId = "x";
        s.a.durationMs = t.durationMs();
        s.a.playing = true;
        s.a.gain = 1;
        setup.accept(s.a);
        core.voice(0).setTrack("x", t);
        core.setState(s);
        float[] out = new float[2 * 4096];
        double energy = 0;
        int blocks = 0;
        for (int b = 0; b < 12; b++) {
            core.render(out, 4096, 1f);
            if (b >= 4) {
                float[] mono = new float[4096];
                for (int i = 0; i < 4096; i++) {
                    mono[i] = out[2 * i];
                }
                energy += rms(mono, 0, 4096);
                blocks++;
            }
        }
        return energy / blocks;
    }

    private static double db(double a, double b) {
        return 20 * Math.log10(a / b);
    }

    @Test
    void eqLowKillRemovesBassButKeepsTreble() {
        double bassFlat = playRms(tone(80, 5, 0.5), s -> {});
        double bassKilled = playRms(tone(80, 5, 0.5), s -> s.low = -1);
        double trebleFlat = playRms(tone(8000, 5, 0.5), s -> {});
        double trebleLowKilled = playRms(tone(8000, 5, 0.5), s -> s.low = -1);
        assertTrue(db(bassKilled, bassFlat) < -20, "graves coupes : " + db(bassKilled, bassFlat) + " dB");
        assertEquals(0, db(trebleLowKilled, trebleFlat), 1.0, "aigus inchanges");
    }

    @Test
    void eqHighKillRemovesTreble() {
        double flat = playRms(tone(10000, 5, 0.5), s -> {});
        double killed = playRms(tone(10000, 5, 0.5), s -> s.high = -1);
        assertTrue(db(killed, flat) < -20, db(killed, flat) + " dB");
    }

    @Test
    void lowPassFilterClosesTheTop() {
        double flat = playRms(tone(6000, 5, 0.5), s -> {});
        double lp = playRms(tone(6000, 5, 0.5), s -> s.filter = -0.8f);
        double bassLp = playRms(tone(100, 5, 0.5), s -> s.filter = -0.8f);
        double bassFlat = playRms(tone(100, 5, 0.5), s -> {});
        assertTrue(db(lp, flat) < -15, "passe-bas coupe 6 kHz : " + db(lp, flat));
        assertEquals(0, db(bassLp, bassFlat), 3.0, "graves gardes");
    }

    @Test
    void highPassFilterClosesTheBottom() {
        double flat = playRms(tone(80, 5, 0.5), s -> {});
        double hp = playRms(tone(80, 5, 0.5), s -> s.filter = 0.8f);
        assertTrue(db(hp, flat) < -15, db(hp, flat) + " dB");
    }

    @Test
    void gainScalesLinearly() {
        double full = playRms(tone(440, 5, 0.5), s -> s.gain = 1);
        double half = playRms(tone(440, 5, 0.5), s -> s.gain = 0.5f);
        assertEquals(-6.02, db(half, full), 0.3);
    }

    @Test
    void crossfaderIsEqualPowerAndSilencesTheOtherDeck() {
        MixState s = new MixState();
        s.crossfader = -1;
        assertEquals(1, s.crossGain(0), 1e-6);
        assertEquals(0, s.crossGain(1), 1e-6);
        s.crossfader = 1;
        assertEquals(0, s.crossGain(0), 1e-6);
        assertEquals(1, s.crossGain(1), 1e-6);
        s.crossfader = 0;
        assertEquals(1.0, s.crossGain(0) * s.crossGain(0) + s.crossGain(1) * s.crossGain(1), 1e-6, "puissance constante");
    }

    @Test
    void previousTrackCannotPlayUnderNewId() {
        MixerCore core = new MixerCore();
        MixState s = new MixState();
        s.a.trackId = "new";
        s.a.playing = true;
        core.voice(0).setTrack("old", tone(440, 2, 0.6));
        core.setState(s);
        float[] out = new float[2048];
        core.render(out, 1024, 1f);
        assertEquals(0, rms(out, 0, out.length), 1e-8);
    }

    @Test
    void clockCorrectionGraduallyChangesPlaybackRate() {
        MixerCore core = new MixerCore();
        MixState s = new MixState();
        s.a.trackId = "x"; s.a.playing = true;
        core.voice(0).setTrack("x", tone(440, 3, 0.3));
        core.voice(0).setClockCorrection(1.03f);
        core.setState(s);
        core.render(new float[RATE * 2], RATE, 1f);
        assertEquals(RATE * 1.03, core.voice(0).positionFrames(), 2);
    }

    @Test
    void tempoChangesPlaybackSpeed() {
        PcmTrack t = tone(440, 20, 0.3);
        for (float tempo : new float[]{1.0f, 1.1f, 0.9f}) {
            MixerCore core = new MixerCore();
            MixState s = new MixState();
            s.a.trackId = "x";
            s.a.durationMs = t.durationMs();
            s.a.playing = true;
            s.a.tempo = tempo;
            core.voice(0).setTrack("x", t);
            core.setState(s);
            float[] out = new float[2 * 4410];
            for (int b = 0; b < 10; b++) {
                core.render(out, 4410, 1f);
            }
            // 10 blocs de 0,1 s = 1 s de sortie
            assertEquals(RATE * tempo, core.voice(0).positionFrames(), 2.0, "tempo " + tempo);
        }
    }

    @Test
    void loopKeepsPlaybackInsideTheLoop() {
        PcmTrack t = tone(440, 20, 0.3);
        MixerCore core = new MixerCore();
        MixState s = new MixState();
        s.a.trackId = "x";
        s.a.durationMs = t.durationMs();
        s.a.playing = true;
        s.a.loop = true;
        s.a.loopStartMs = 2000;
        s.a.loopEndMs = 3000;
        s.a.positionMs = 2000;
        s.a.seekSerial = 1;
        core.voice(0).setTrack("x", t);
        core.setState(s);
        float[] out = new float[2 * 4410];
        for (int b = 0; b < 100; b++) {   // 10 s dans une boucle d'1 s
            core.render(out, 4410, 1f);
            long p = core.voice(0).positionMs();
            assertTrue(p >= 2000 && p <= 3050, "hors boucle : " + p);
        }
    }

    @Test
    void seekSerialJumpsOnlyOnce() {
        PcmTrack t = tone(440, 20, 0.3);
        MixerCore core = new MixerCore();
        MixState s = new MixState();
        s.a.trackId = "x";
        s.a.durationMs = t.durationMs();
        s.a.playing = true;
        s.a.positionMs = 10_000;
        s.a.seekSerial = 5;
        core.voice(0).setTrack("x", t);
        core.setState(s);
        float[] out = new float[2 * 4410];
        core.render(out, 4410, 1f);
        long p1 = core.voice(0).positionMs();
        core.render(out, 4410, 1f);
        long p2 = core.voice(0).positionMs();
        assertEquals(10_100, p1, 5);
        assertEquals(10_200, p2, 5, "le saut ne se rejoue pas");
    }

    @Test
    void endOfTrackIsReportedAndSilent() {
        PcmTrack t = tone(440, 0.5, 0.5);
        MixerCore core = new MixerCore();
        MixState s = new MixState();
        s.a.trackId = "x";
        s.a.durationMs = t.durationMs();
        s.a.playing = true;
        core.voice(0).setTrack("x", t);
        core.setState(s);
        float[] out = new float[2 * 4410];
        boolean ended = false;
        for (int b = 0; b < 10; b++) {
            core.render(out, 4410, 1f);
            ended |= core.voice(0).pollEnded();
        }
        assertTrue(ended);
        assertEquals(0, rms(out, 0, out.length), 1e-4, "silence apres la fin");
    }

    @Test
    void effectsAddEnergyAfterTheSourceStopsAndNeverProduceNaN() {
        PcmTrack t = tone(440, 0.3, 0.6);
        for (int fx = 0; fx < 3; fx++) {
            MixerCore core = new MixerCore();
            MixState s = new MixState();
            s.a.trackId = "x";
            s.a.durationMs = t.durationMs();
            s.a.bpm = 120;
            s.a.playing = true;
            s.a.echo = fx == 0 ? 0.8f : 0;
            s.a.reverb = fx == 1 ? 0.8f : 0;
            s.a.flanger = fx == 2 ? 0.8f : 0;
            core.voice(0).setTrack("x", t);
            core.setState(s);
            float[] out = new float[2 * 4410];
            double tail = 0;
            for (int b = 0; b < 12; b++) {
                core.render(out, 4410, 1f);
                for (float v : out) {
                    assertFalse(Float.isNaN(v) || Float.isInfinite(v) || Math.abs(v) > 1.0001f, "valeur invalide");
                }
                if (b >= 5) {
                    tail += rms(out, 0, out.length);
                }
            }
            if (fx != 2) {
                assertTrue(tail > 0.01, "effet " + fx + " : la queue de l'effet doit se faire entendre (" + tail + ")");
            }
        }
    }

    @Test
    void scratchFollowsTheHandBackwardsEvenWhenPaused() {
        PcmTrack t = tone(440, 20, 0.3);
        MixerCore core = new MixerCore();
        MixState s = new MixState();
        s.a.trackId = "x";
        s.a.durationMs = t.durationMs();
        s.a.playing = false;
        s.a.scratch = true;
        s.a.scratchRate = -1f;
        s.a.positionMs = 5000;
        s.a.seekSerial = 1;
        core.voice(0).setTrack("x", t);
        core.setState(s);
        float[] out = new float[2 * 4410];
        double energy = 0;
        for (int b = 0; b < 10; b++) {
            core.render(out, 4410, 1f);
            energy += rms(out, 0, out.length);
        }
        assertEquals(4000, core.voice(0).positionMs(), 30, "recule d'une seconde");
        assertTrue(energy > 1.0, "on entend le scratch");
    }

    @Test
    void vinylBrakeStopsSmoothlyAfterPause() {
        PcmTrack t = tone(440, 20, 0.3);
        MixerCore core = new MixerCore();
        MixState s = new MixState();
        s.a.trackId = "x";
        s.a.durationMs = t.durationMs();
        s.a.playing = true;
        core.voice(0).setTrack("x", t);
        core.setState(s);
        float[] out = new float[2 * 4410];
        core.render(out, 4410, 1f);
        s.a.playing = false;
        core.render(out, 4410, 1f);
        long afterBrake = core.voice(0).positionMs();
        assertTrue(afterBrake > 100 && afterBrake < 200, "le plateau glisse un peu : " + afterBrake);
        for (int b = 0; b < 6; b++) {
            core.render(out, 4410, 1f);   // 0,6 s : le frein (constante de 70 ms) a fini
        }
        long later = core.voice(0).positionMs();
        core.render(out, 4410, 1f);
        assertEquals(later, core.voice(0).positionMs(), "ensuite il est arrete");
        assertTrue(later < 260, "le plateau n'a pas continue indefiniment : " + later);
    }

    @Test
    void softClipNeverExceedsOne() {
        for (float x = -50; x <= 50; x += 0.37f) {
            assertTrue(Math.abs(MixerCore.softClip(x)) <= 1.0f);
        }
        assertEquals(0.5f, MixerCore.softClip(0.5f), 1e-6);
    }

    @Test
    void stateClampRejectsNonsense() {
        DeckState d = new DeckState();
        d.trackId = "abc";
        d.tempo = 5f;
        d.gain = Float.NaN;
        d.low = -9f;
        d.positionMs = 999_999;
        d.durationMs = 60_000;
        d.loop = true;
        d.loopStartMs = 100;
        d.loopEndMs = 110;
        d.bpm = Double.NaN;
        d.clamp(60_000);
        assertEquals(DeckState.TEMPO_MAX, d.tempo);
        assertEquals(0.8f, d.gain);
        assertEquals(-1f, d.low);
        assertEquals(60_000, d.positionMs);
        assertFalse(d.loop, "boucle trop courte refusee");
        assertEquals(0, d.bpm);
        MixState m = new MixState();
        m.radius = 9999;
        m.crossfader = 7;
        m.clamp();
        assertEquals(MixState.RADIUS_MAX, m.radius);
        assertEquals(1f, m.crossfader);
    }

    /** Voie A coupee au crossfader : on ne l'entend pas, sauf au casque ; relacher le casque rend le melange general. */
    @Test
    void cueLetsTheDjHearADeckThatTheAudienceDoesNot() {
        MixerCore core = new MixerCore();
        MixState s = new MixState();
        s.crossfader = 1;   // tout sur B : A est coupee
        s.master = 1;
        s.a.trackId = "x";
        s.a.durationMs = 5000;
        s.a.playing = true;
        s.a.gain = 1;
        core.voice(0).setTrack("x", tone(440, 5, 0.6));
        core.setState(s);
        float[] out = new float[2 * 4096];
        for (int b = 0; b < 6; b++) {
            core.render(out, 4096, 1f);
        }
        double silent = rms(out, 0, out.length);
        assertTrue(silent < 0.01, "A est coupee : rien dans le melange (" + silent + ")");
        core.setCue(0, true);
        for (int b = 0; b < 4; b++) {
            core.render(out, 4096, 1f);
        }
        double heard = rms(out, 0, out.length);
        assertTrue(heard > 0.2, "au casque la voie A s'entend (" + heard + ")");
        core.render(out, 4096, 0f, 0.5f);   // plus loin que le rayon : le melange est a zero, le casque ne depend pas de la distance
        assertTrue(rms(out, 0, out.length) > 0.05, "le casque ne suit pas l'attenuation de distance");
        core.setCue(0, false);
        for (int b = 0; b < 4; b++) {
            core.render(out, 4096, 1f);
        }
        assertTrue(rms(out, 0, out.length) < 0.01, "casque relache : retour au melange general");
    }

    @Test
    void cueBlendsWithoutClicks() {
        MixerCore core = new MixerCore();
        MixState s = new MixState();
        s.crossfader = 1;
        s.master = 1;
        s.a.trackId = "x";
        s.a.durationMs = 5000;
        s.a.playing = true;
        s.a.gain = 1;
        core.voice(0).setTrack("x", tone(200, 5, 0.5));
        core.setState(s);
        float[] out = new float[2 * 2048];
        for (int b = 0; b < 4; b++) {
            core.render(out, 2048, 1f);
        }
        core.setCue(0, true);
        core.render(out, 2048, 1f);
        double maxJump = 0;
        for (int i = 1; i < 2048; i++) {
            maxJump = Math.max(maxJump, Math.abs(out[2 * i] - out[2 * (i - 1)]));
        }
        // une sinusoide de 200 Hz a 0,5 varie d'au plus ~0,03 par echantillon ; un clic ferait un saut bien plus grand
        assertTrue(maxJump < 0.06, "pas de clic a l'enclenchement du casque : " + maxJump);
    }
}
