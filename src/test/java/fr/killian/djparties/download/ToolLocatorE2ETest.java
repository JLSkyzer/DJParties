package fr.killian.djparties.download;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Essai reel (reseau, ~30 Mo) : un dossier vide, aucun ffmpeg dans le PATH necessaire, le mod doit l'installer et le lancer. */
class ToolLocatorE2ETest {
    /** Le cas de l'hebergeur : un "ffmpeg" depose a la main qui ne se lance pas est remplace par un vrai (telecharge). */
    @Test
    void replacesABrokenFfmpegFileThatWasDroppedByHand(@TempDir Path dir) throws Exception {
        Path broken = dir.resolve(System.getProperty("os.name", "").toLowerCase().contains("win") ? "ffmpeg.exe" : "ffmpeg");
        Files.write(broken, new byte[2_000_000]);
        var tools = new ToolLocator(dir).ensure();
        assertEquals(broken, tools.ffmpeg());
        assertTrue(Files.size(broken) > 10_000_000, "le fichier casse a ete remplace");
        var r = ProcessRunner.run(java.util.List.of(tools.ffmpeg().toString(), "-version"), java.time.Duration.ofSeconds(20), 1 << 14);
        assertEquals(0, r.exitCode());
    }

    @Test
    void installsFfmpegIntoAnEmptyToolsFolder(@TempDir Path dir) throws Exception {
        Assumptions.assumeTrue(System.getenv("DJ_E2E") != null, "DJ_E2E non defini");
        Files.createDirectories(dir);
        var tools = new ToolLocator(dir).ensure();
        assertTrue(Files.isRegularFile(dir.resolve(System.getProperty("os.name").toLowerCase().contains("win") ? "ffmpeg.exe" : "ffmpeg"))
                || !tools.ffmpeg().startsWith(dir), "ffmpeg installe ou trouve ailleurs");
        var r = ProcessRunner.run(java.util.List.of(tools.ffmpeg().toString(), "-version"), java.time.Duration.ofSeconds(20), 1 << 14);
        assertEquals(0, r.exitCode());
    }
}
