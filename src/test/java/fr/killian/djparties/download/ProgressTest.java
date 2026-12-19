package fr.killian.djparties.download;

import static org.junit.jupiter.api.Assertions.*;

import fr.killian.djparties.storage.Limits;
import org.junit.jupiter.api.Test;

class ProgressTest {
    @Test
    void ytDlpLinesGiveAFraction() {
        assertEquals(0.5, TrackDownloader.parseYtDlpProgress("DJP:500:1000:NA"), 1e-9);
        assertEquals(0.25, TrackDownloader.parseYtDlpProgress("DJP:250:NA:1000"), 1e-9, "total estime si le total exact manque");
        assertEquals(1.0, TrackDownloader.parseYtDlpProgress("DJP:1200:1000:NA"), 1e-9, "borne a 1");
        assertEquals(-1, TrackDownloader.parseYtDlpProgress("DJP:500:NA:NA"));
        assertEquals(-1, TrackDownloader.parseYtDlpProgress("[download] 45.0% of 3MiB"));
        assertEquals(-1, TrackDownloader.parseYtDlpProgress("DJP:abc:1:2"));
        assertEquals(-1, TrackDownloader.parseYtDlpProgress("DJP:5"));
    }

    @Test
    void ffmpegLinesGiveAFraction() {
        assertEquals(0.5, TrackDownloader.parseFfmpegProgress("out_time_us=30000000", 60), 1e-9);
        assertEquals(1.0, TrackDownloader.parseFfmpegProgress("out_time_us=90000000", 60), 1e-9);
        assertEquals(-1, TrackDownloader.parseFfmpegProgress("out_time_us=N/A", 60));
        assertEquals(-1, TrackDownloader.parseFfmpegProgress("bitrate=128kbits/s", 60));
        assertEquals(-1, TrackDownloader.parseFfmpegProgress("out_time_us=1000", 0), "duree inconnue");
    }

    @Test
    void theStagesShareTheBarWithoutOverlapOrGap() {
        assertEquals(TrackDownloader.DOWNLOAD_FROM, TrackDownloader.between(TrackDownloader.DOWNLOAD_FROM, TrackDownloader.DOWNLOAD_TO, 0));
        assertEquals(TrackDownloader.DOWNLOAD_TO, TrackDownloader.between(TrackDownloader.DOWNLOAD_FROM, TrackDownloader.DOWNLOAD_TO, 1));
        assertEquals(TrackDownloader.DOWNLOAD_TO, TrackDownloader.between(TrackDownloader.DOWNLOAD_FROM, TrackDownloader.DOWNLOAD_TO, 9), "borne");
        assertEquals(TrackDownloader.DOWNLOAD_FROM, TrackDownloader.between(TrackDownloader.DOWNLOAD_FROM, TrackDownloader.DOWNLOAD_TO, -3), "borne");
        assertTrue(TrackDownloader.DOWNLOAD_FROM < TrackDownloader.DOWNLOAD_TO && TrackDownloader.DOWNLOAD_TO < TrackDownloader.CONVERT_TO
                && TrackDownloader.CONVERT_TO < TrackDownloader.ANALYZE_TO && TrackDownloader.ANALYZE_TO < 100);
    }

    @Test
    void processRunnerGivesLinesAsTheyAreWritten() throws Exception {
        java.util.List<String> lines = new java.util.ArrayList<>();
        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        var cmd = windows ? java.util.List.of("cmd", "/c", "echo one&& echo two") : java.util.List.of("sh", "-c", "echo one; echo two");
        var r = ProcessRunner.run(cmd, java.time.Duration.ofSeconds(10), 1 << 16, lines::add);
        assertEquals(0, r.exitCode());
        assertEquals(java.util.List.of("one", "two"), lines);
    }

    @Test
    void limitsAreClampedWhateverTheConfigSays() {
        try {
            Limits.set(-5, 0);
            assertEquals(1, Limits.maxTracksPerUsb());
            assertEquals(60_000, Limits.maxDurationMs());
            Limits.set(999_999, 999);
            assertEquals(Limits.ABSOLUTE_MAX_TRACKS, Limits.maxTracksPerUsb());
            assertEquals(Limits.ABSOLUTE_MAX_MINUTES * 60_000L, Limits.maxDurationMs());
            assertTrue(Limits.maxFileBytes() >= 16L * 1024 * 1024);
            Limits.reset();
            assertEquals(30, Limits.maxTracksPerUsb());
            assertEquals(5 * 60_000L, Limits.maxDurationMs());
        } finally {
            Limits.reset();
        }
    }
}
