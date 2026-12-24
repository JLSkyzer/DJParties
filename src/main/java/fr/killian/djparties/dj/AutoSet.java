package fr.killian.djparties.dj;

import fr.killian.djparties.storage.TrackInfo;
import java.util.List;

/** Playlist autonome, autoritaire serveur. Deux decks : charge la piste suivante avant la transition. */
public final class AutoSet {
    private List<TrackInfo> tracks = List.of();
    private int next;
    private int active;
    private int fadeMs;
    private long fadeProgress, fadeLength;
    private boolean fading;

    public void start(MixState mix, List<TrackInfo> queue, int durationMs) {
        mix.autoPro=false;mix.autoStatus="";
        tracks = List.copyOf(queue);
        next = 0; fading = false; fadeMs = Math.max(1000, Math.min(30000, durationMs));
        if (tracks.isEmpty()) { mix.autoPlay = false; return; }
        active = mix.crossfader <= 0 ? 0 : 1;
        DeckState first = mix.deck(active);
        // Keep the live song if it is in the chosen playlist, otherwise load the head.
        int found = -1;
        for (int i = 0; i < tracks.size(); i++) if (first.playing && first.trackId.equals(tracks.get(i).id())) { found = i; break; }
        if (found >= 0) { next = found + 1; first.loop = false; first.scratch = false; }
        else { load(first, tracks.get(next++)); first.playing = true; }
        mix.crossfader = active == 0 ? -1 : 1;
        mix.autoPlay = true;
        preload(mix);
    }
    private void preload(MixState mix) {
        DeckState standby = mix.deck(1-active);
        standby.playing = false;
        standby.scratch = false;
        standby.loop = false;
        mix.queuedTracks=Math.max(0,tracks.size()-next);
        mix.nextTitle=next<tracks.size()?tracks.get(next).title():"";
        if (next < tracks.size()) load(standby, tracks.get(next));
        else { standby.trackId = ""; standby.seekSerial++; standby.durationMs = 0; }
    }
    private static void load(DeckState d, TrackInfo t) {
        d.trackId = t.id(); d.bpm = t.bpm(); d.durationMs = t.durationMs(); d.beatOffsetMs = t.beatOffsetMs();
        d.positionMs = 0; d.seekSerial++; d.playing = false; d.scratch = false; d.loop = false;
        d.tempo = 1; d.low = d.mid = d.high = d.filter = d.echo = d.flanger = d.reverb = d.fxAmount = 0;
        d.gain = 0.8f; d.trim = 1; d.keyLock = true;
    }
    public void stop(MixState mix) { mix.autoPlay = false; mix.autoPro=false;mix.autoStatus=""; mix.queuedTracks=0;mix.nextTitle="";fading = false; tracks = List.of(); }
    public void tick(MixState mix, long dt) {
        if (!mix.autoPlay) return;
        DeckState out = mix.deck(active), in = mix.deck(1-active);
        if (!fading) {
            double remaining = (out.durationMs - out.positionMs) / Math.max(0.01, out.tempo);
            if (next >= tracks.size()) {
                if (!out.playing) stop(mix);
                return;
            }
            double beat=BeatGrid.period(out.bpm);
            long startAt=beat==0?out.durationMs-Math.round(fadeMs*out.tempo):
                Math.max(0,Math.round(out.beatOffsetMs+Math.floor((out.durationMs-fadeMs*out.tempo-out.beatOffsetMs)/(4*beat))*4*beat));
            if(out.positionMs<startAt&&out.playing)return;
            if (out.bpm >= 40 && in.bpm >= 40) {
                double tempo = out.bpm * out.tempo / in.bpm;
                if (tempo >= DeckState.TEMPO_MIN && tempo <= DeckState.TEMPO_MAX) {
                    in.tempo = (float) tempo;
                    in.positionMs = BeatGrid.matchPhase(0, in.bpm, in.beatOffsetMs, out.positionMs, out.bpm, out.beatOffsetMs);
                    in.seekSerial++;
                }
            }
            in.playing = true;
            fadeProgress = 0;
            double bar=BeatGrid.period(out.bpm*out.tempo)*4;
            long preferred=bar==0?fadeMs:Math.round(Math.max(1,Math.round(fadeMs/bar))*bar);
            fadeLength = Math.max(200, Math.min(preferred, (long)Math.max(200, remaining)));
            fading = true;
        }
        fadeProgress += dt;
        double t = Math.min(1, fadeProgress / (double)fadeLength);
        t = t * t * (3 - 2 * t);
        mix.crossfader = (float)(active == 0 ? -1 + 2*t : 1 - 2*t);
        if (fadeProgress >= fadeLength || !out.playing) {
            out.playing = false;
            active = 1-active; next++; fading = false;
            mix.crossfader = active == 0 ? -1 : 1;
            preload(mix);
        }
    }
}
