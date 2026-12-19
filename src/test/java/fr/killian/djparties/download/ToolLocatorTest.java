package fr.killian.djparties.download;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ToolLocatorTest {
    private static boolean windows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    @Test
    void aToolFileThatCannotRunIsIgnoredSoItGetsReplaced(@TempDir Path dir) throws Exception {
        // le cas de l'hebergeur : un fichier "ffmpeg" depose par FTP, de la bonne taille mais qui ne se lance pas
        Files.write(dir.resolve(windows() ? "ffmpeg.exe" : "ffmpeg"), new byte[2_000_000]);
        assertNull(new ToolLocator(dir).findUsable("ffmpeg", "-version"));
    }

    @Test
    void aFileWithoutTheExecutableBitGetsItBack(@TempDir Path dir) throws Exception {
        assumeFalse(windows());
        Path tool = dir.resolve("ffmpeg");
        Files.writeString(tool, "#!/bin/sh\necho ffmpeg version test\n");
        assertTrue(tool.toFile().setExecutable(false));
        assertEquals(tool, new ToolLocator(dir).findUsable("ffmpeg", "-version"));
        assertTrue(tool.toFile().canExecute());
    }

    @Test
    void noFileMeansNothingFound(@TempDir Path dir) {
        assertNull(new ToolLocator(dir).findUsable("outil-qui-nexiste-pas", "-version"));
    }
}
