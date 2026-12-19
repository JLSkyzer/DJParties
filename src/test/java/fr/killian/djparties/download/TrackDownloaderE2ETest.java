package fr.killian.djparties.download;

import static org.junit.jupiter.api.Assertions.*;

import fr.killian.djparties.storage.LibraryException;
import fr.killian.djparties.storage.Limits;
import fr.killian.djparties.storage.TrackInfo;
import fr.killian.djparties.storage.UsbLibrary;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

/** Essai reel (reseau, yt-dlp, ffmpeg). Lance seulement avec la variable d'environnement DJ_E2E=1. */
@EnabledIfEnvironmentVariable(named = "DJ_E2E", matches = ".+")
class TrackDownloaderE2ETest {
    @TempDir
    Path tmp;

    @Test
    void realDownloadEndsInTheLibrary() throws Exception {
        String toolsDir = System.getenv().getOrDefault("DJ_TOOLS", tmp.resolve("tools").toString());
        TrackDownloader dl = new TrackDownloader(new ToolLocator(Path.of(toolsDir)), tmp.resolve("work"));
        UsbLibrary lib = new UsbLibrary(tmp.resolve("usb"));
        List<TrackDownloader.Stage> stages = new ArrayList<>();
        List<Integer> percents = new ArrayList<>();
        TrackInfo t = dl.download(System.getenv().getOrDefault("DJ_E2E_URL", "https://www.youtube.com/watch?v=jNQXAC9IVRw"), lib, (st, pc) -> {
            if (stages.isEmpty() || stages.get(stages.size() - 1) != st) {
                stages.add(st);
            }
            percents.add(pc);
        });
        System.out.println("AVANCEMENT : " + percents);
        for (int i = 1; i < percents.size(); i++) {
            assertTrue(percents.get(i) >= percents.get(i - 1), "l'avancement ne recule jamais : " + percents);
        }
        assertEquals(100, percents.get(percents.size() - 1));
        assertTrue(percents.stream().anyMatch(p -> p > TrackDownloader.DOWNLOAD_FROM && p < TrackDownloader.DOWNLOAD_TO),
                "yt-dlp a donne au moins une valeur intermediaire : " + percents);
        System.out.println("PISTE : " + t + " etapes " + stages);
        assertTrue(t.durationMs() > 1000 && t.durationMs() <= Limits.maxDurationMs());
        assertFalse(t.title().isBlank());
        assertTrue(Files.size(lib.audioPath(t.id())) > 10_000);
        assertEquals(t.durationMs() / 100, lib.readWave(t.id()).length, 2);
        assertEquals(1, lib.list().size());
        assertTrue(Files.readAllBytes(lib.audioPath(t.id()))[0] == 'O', "fichier Ogg");
    }

    @Test
    void tooLongVideoIsRefusedBeforeDownloading() {
        String toolsDir = System.getenv().getOrDefault("DJ_TOOLS", tmp.resolve("tools").toString());
        TrackDownloader dl = new TrackDownloader(new ToolLocator(Path.of(toolsDir)), tmp.resolve("work"));
        UsbLibrary lib = new UsbLibrary(tmp.resolve("usb2"));
        // Big Buck Bunny (~10 min) : doit etre refuse pour sa duree, sans rien telecharger.
        DownloadException e = assertThrows(DownloadException.class,
                () -> dl.download("https://www.youtube.com/watch?v=aqz-KE-bpKQ", lib, (st, pc) -> {}));
        assertEquals(DownloadException.TOO_LONG, e.translationKey);
        assertFalse(Files.exists(tmp.resolve("work")), "rien n'a ete telecharge");
    }
}
