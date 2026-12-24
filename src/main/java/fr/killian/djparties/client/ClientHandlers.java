package fr.killian.djparties.client;

import fr.killian.djparties.net.Packets;

/** Reception cote client (appele uniquement sur le client). */
public final class ClientHandlers {
    public static void onLibrary(Packets.LibrarySync msg) {
        ClientState.library = new ClientState.Library(msg.usbId(), msg.tracks(), msg.cues(), msg.maxTracks(), msg.maxMinutes(), msg.playlists());
    }

    public static void onDownloadStatus(Packets.DownloadStatus msg) {
        ClientState.status = new ClientState.Status(msg.key(), msg.error(), msg.done(), System.currentTimeMillis(), msg.percent());
    }

    public static void onMixSync(Packets.MixSync msg) {
        var mc=net.minecraft.client.Minecraft.getInstance();
        if(mc.screen instanceof fr.killian.djparties.client.ui.TurntableScreen screen && screen.receiveSync(msg))return;
        fr.killian.djparties.client.audio.ClientTurntables.onSync(msg.pos(), msg.state());
    }

    public static void onWave(Packets.WaveData msg) {
        ClientState.WAVES.put(msg.trackId(), msg.peaks());
        ClientState.BANDS.put(msg.trackId(),msg.bands());
    }

    public static void onAudioChunk(Packets.AudioChunk msg) {
        AudioCache.onChunk(msg);
    }

    private ClientHandlers() {}

    public static void onRegie(fr.killian.djparties.regie.RegieSnapshot snapshot) {
        ClientState.regie = snapshot;
        ClientState.regieAt = System.currentTimeMillis();
    }
}
