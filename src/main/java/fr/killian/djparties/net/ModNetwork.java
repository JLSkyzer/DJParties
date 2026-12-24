package fr.killian.djparties.net;

import fr.killian.djparties.DJParties;
import fr.killian.djparties.client.ClientHandlers;
import fr.killian.djparties.net.Packets.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class ModNetwork {
    private static final String PROTOCOL = "5";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(DJParties.MOD_ID, "main"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    public static void register() {
        int id = 0;
        CHANNEL.messageBuilder(RequestLibrary.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(RequestLibrary::encode).decoder(RequestLibrary::decode)
                .consumerMainThread(ServerHandlers::onRequestLibrary).add();
        CHANNEL.messageBuilder(EditTrack.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(EditTrack::encode).decoder(EditTrack::decode)
                .consumerMainThread(ServerHandlers::onEditTrack).add();
        CHANNEL.messageBuilder(StartDownload.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(StartDownload::encode).decoder(StartDownload::decode)
                .consumerMainThread(ServerHandlers::onStartDownload).add();
        CHANNEL.messageBuilder(SetCue.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(SetCue::encode).decoder(SetCue::decode)
                .consumerMainThread(ServerHandlers::onSetCue).add();
        CHANNEL.messageBuilder(EjectUsb.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(EjectUsb::encode).decoder(EjectUsb::decode)
                .consumerMainThread(ServerHandlers::onEjectUsb).add();
        CHANNEL.messageBuilder(RequestWave.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(RequestWave::encode).decoder(RequestWave::decode)
                .consumerMainThread(ServerHandlers::onRequestWave).add();
        CHANNEL.messageBuilder(RequestAudio.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(RequestAudio::encode).decoder(RequestAudio::decode)
                .consumerMainThread(ServerHandlers::onRequestAudio).add();

        CHANNEL.messageBuilder(RegiePackets.Command.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(RegiePackets.Command::encode).decoder(RegiePackets.Command::decode)
                .consumerMainThread(RegiePackets::onCommand).add();
        CHANNEL.messageBuilder(RegiePackets.State.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(RegiePackets.State::encode).decoder(RegiePackets.State::decode)
                .consumerMainThread((m, c) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandlers.onRegie(m.snapshot()))).add();
        CHANNEL.messageBuilder(AutoPlay.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(AutoPlay::encode).decoder(AutoPlay::decode)
                .consumerMainThread(ServerHandlers::onAutoPlay).add();
        CHANNEL.messageBuilder(MixUpdate.class, id++, NetworkDirection.PLAY_TO_SERVER)
                .encoder(MixUpdate::encode).decoder(MixUpdate::decode)
                .consumerMainThread(ServerHandlers::onMixUpdate).add();
        CHANNEL.messageBuilder(MixSync.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(MixSync::encode).decoder(MixSync::decode)
                .consumerMainThread((m, c) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandlers.onMixSync(m))).add();

        CHANNEL.messageBuilder(LibrarySync.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(LibrarySync::encode).decoder(LibrarySync::decode)
                .consumerMainThread((m, c) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandlers.onLibrary(m))).add();
        CHANNEL.messageBuilder(DownloadStatus.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(DownloadStatus::encode).decoder(DownloadStatus::decode)
                .consumerMainThread((m, c) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandlers.onDownloadStatus(m))).add();
        CHANNEL.messageBuilder(WaveData.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(WaveData::encode).decoder(WaveData::decode)
                .consumerMainThread((m, c) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandlers.onWave(m))).add();
        CHANNEL.messageBuilder(AudioChunk.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(AudioChunk::encode).decoder(AudioChunk::decode)
                .consumerMainThread((m, c) -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHandlers.onAudioChunk(m))).add();
    }

    private ModNetwork() {}
}
