package fr.killian.djparties.download;

import fr.killian.djparties.download.ToolLocator.Tools;
import fr.killian.djparties.storage.LibraryException;
import fr.killian.djparties.storage.Limits;
import fr.killian.djparties.storage.TrackInfo;
import fr.killian.djparties.storage.UsbLibrary;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Telecharge l'audio d'une adresse vers une cle USB : verifie l'adresse, lit la duree AVANT de telecharger,
 * telecharge (yt-dlp), convertit en Ogg Vorbis (ffmpeg), mesure forme d'onde et tempo, puis ajoute a la bibliotheque.
 * Bloquant : a lancer hors du fil du serveur.
 */
public final class TrackDownloader {
    public enum Stage { CHECKING, DOWNLOADING, CONVERTING, ANALYZING, DONE }

    private static final Duration INFO_TIMEOUT = Duration.ofSeconds(60);
    private static final Duration DOWNLOAD_TIMEOUT = Duration.ofMinutes(4);
    private static final Duration ENCODE_TIMEOUT = Duration.ofMinutes(3);
    /** Tolerance sur la duree mesuree apres decodage (un "5:00" annonce peut durer quelques centiemes de plus). */
    private static final long DURATION_TOLERANCE_MS = 1500;
    private static final int MAX_PCM_BYTES = (int) ((Limits.MAX_DURATION_MS / 1000 + 5) * AudioAnalysis.SAMPLE_RATE * 2);

    private final ToolLocator locator;
    private final Path workDir;

    public TrackDownloader(ToolLocator locator, Path workDir) {
        this.locator = locator;
        this.workDir = workDir;
    }

    public TrackInfo download(String rawUrl, UsbLibrary library, Consumer<Stage> progress) throws DownloadException {
        URI url = UrlPolicy.validate(rawUrl);
        Tools tools = locator.ensure();
        progress.accept(Stage.CHECKING);
        RelayClient relay = tools.ytDlp() == null && locator.relay() != null ? new RelayClient(locator.relay()) : null;
        VideoInfo info = relay != null ? relay.info(url) : fetchInfo(tools, url);
        if (info.durationSeconds() <= 0) {
            throw new DownloadException(DownloadException.NO_DURATION, "duree inconnue ou direct");
        }
        if (info.durationSeconds() * 1000 > Limits.MAX_DURATION_MS) {
            throw new DownloadException(DownloadException.TOO_LONG, info.durationSeconds() + " s");
        }

        String trackId = UsbLibrary.newTrackId();
        Path tmp = null;
        try {
            Files.createDirectories(workDir);
            tmp = Files.createTempDirectory(workDir, "dl-");
            progress.accept(Stage.DOWNLOADING);
            Path source = relay != null ? relay.download(url, tmp) : downloadAudio(tools, url, tmp);

            progress.accept(Stage.CONVERTING);
            Path staging = library.stagingPath(trackId);
            Files.createDirectories(staging.getParent());
            encode(tools, source, staging);

            progress.accept(Stage.ANALYZING);
            short[] pcm = decodePcm(tools, staging);
            long durationMs = pcm.length * 1000L / AudioAnalysis.SAMPLE_RATE;
            if (durationMs > Limits.MAX_DURATION_MS + DURATION_TOLERANCE_MS) {
                throw new DownloadException(DownloadException.TOO_LONG, durationMs + " ms mesures");
            }
            durationMs = Math.min(durationMs, Limits.MAX_DURATION_MS);
            TrackInfo track = library.commit(trackId, info.title(), durationMs,
                    AudioAnalysis.estimateBpm(pcm), AudioAnalysis.wavePeaks(pcm));
            progress.accept(Stage.DONE);
            return track;
        } catch (LibraryException e) {
            throw DownloadException.of(e);
        } catch (IOException e) {
            throw new DownloadException(DownloadException.FAILED, "fichiers", e);
        } finally {
            deleteQuietly(tmp);
            try {
                Files.deleteIfExists(library.stagingPath(trackId));
            } catch (IOException | LibraryException ignored) {
                // nettoyage au mieux
            }
        }
    }

    record VideoInfo(String title, long durationSeconds) {}

    /** Options de base + cookies/proxy poses par l'hebergeur + l'adresse. */
    private List<String> withExtras(List<String> base, URI url) {
        List<String> all = new java.util.ArrayList<>(base);
        all.addAll(locator.extraArgs());
        all.add("--");
        all.add(url.toString());
        return all;
    }

    private VideoInfo fetchInfo(Tools tools, URI url) throws DownloadException {
        List<String> cmd = withExtras(List.of(tools.ytDlp().toString(), "--ignore-config", "--no-playlist", "--playlist-items", "1",
                "--no-warnings", "--skip-download", "--print", "%(duration)s\t%(title)s\t%(is_live)s"), url);
        ProcessRunner.Result r = ProcessRunner.run(cmd, INFO_TIMEOUT, 1 << 16);
        if (r.exitCode() != 0) {
            // yt-dlp se corrige souvent par une mise a jour quand un site change : un essai de plus apres mise a jour.
            if (locator.updateAfterFailure()) {
                r = ProcessRunner.run(cmd, INFO_TIMEOUT, 1 << 16);
            }
            if (r.exitCode() != 0) {
                throw new DownloadException(DownloadException.FAILED, "yt-dlp : " + r.stderrTail());
            }
        }
        String line = r.stdoutText().lines().filter(l -> !l.isBlank()).findFirst().orElse("");
        String[] parts = line.split("\t", 3);
        if (parts.length < 3 || "True".equalsIgnoreCase(parts[2].trim())) {
            return new VideoInfo(parts.length > 1 ? parts[1] : "", 0);
        }
        long seconds;
        try {
            seconds = (long) Math.ceil(Double.parseDouble(parts[0].trim()));
        } catch (NumberFormatException e) {
            seconds = 0;
        }
        String title = parts[1].isBlank() ? "Sans titre" : parts[1];
        return new VideoInfo(title, seconds);
    }

    private Path downloadAudio(Tools tools, URI url, Path tmp) throws DownloadException, IOException {
        List<String> cmd = withExtras(List.of(tools.ytDlp().toString(), "--ignore-config", "--no-playlist", "--playlist-items", "1",
                "--no-warnings", "-f", "bestaudio/best", "--max-filesize", "100M", "--no-mtime",
                "-o", tmp.resolve("source.%(ext)s").toString()), url);
        ProcessRunner.Result r = ProcessRunner.run(cmd, DOWNLOAD_TIMEOUT, 1 << 16);
        if (r.exitCode() != 0) {
            throw new DownloadException(DownloadException.FAILED, "yt-dlp : " + r.stderrTail());
        }
        try (Stream<Path> files = Files.list(tmp)) {
            return files.filter(p -> p.getFileName().toString().startsWith("source.")
                            && !p.getFileName().toString().endsWith(".part")
                            && !p.getFileName().toString().endsWith(".ytdl"))
                    .max(Comparator.comparingLong(p -> p.toFile().length()))
                    .orElseThrow(() -> new DownloadException(DownloadException.FAILED, "aucun fichier recu"));
        }
    }

    private void encode(Tools tools, Path source, Path target) throws DownloadException {
        // -t : un peu plus que la limite, pour pouvoir detecter un depassement sans encoder un son interminable.
        long cap = Limits.MAX_DURATION_MS / 1000 + 5;
        List<String> cmd = List.of(tools.ffmpeg().toString(), "-hide_banner", "-loglevel", "error", "-nostdin", "-y",
                "-i", source.toString(), "-vn", "-map_metadata", "-1", "-t", Long.toString(cap),
                "-ac", "2", "-ar", "44100", "-c:a", "libvorbis", "-q:a", "4", "-f", "ogg", target.toString());
        ProcessRunner.Result r = ProcessRunner.run(cmd, ENCODE_TIMEOUT, 1 << 16);
        if (r.exitCode() != 0) {
            throw new DownloadException(DownloadException.FAILED, "ffmpeg : " + r.stderrTail());
        }
    }

    private short[] decodePcm(Tools tools, Path ogg) throws DownloadException {
        List<String> cmd = List.of(tools.ffmpeg().toString(), "-hide_banner", "-loglevel", "error", "-nostdin",
                "-i", ogg.toString(), "-vn", "-ac", "1", "-ar", Integer.toString(AudioAnalysis.SAMPLE_RATE), "-f", "s16le", "-");
        ProcessRunner.Result r = ProcessRunner.run(cmd, ENCODE_TIMEOUT, MAX_PCM_BYTES);
        if (r.exitCode() != 0 || r.stdout().length == 0) {
            throw new DownloadException(DownloadException.FAILED, "ffmpeg (analyse) : " + r.stderrTail());
        }
        short[] pcm = new short[r.stdout().length / 2];
        ByteBuffer.wrap(r.stdout()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(pcm);
        return pcm;
    }

    private static void deleteQuietly(Path dir) {
        if (dir == null) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException ignored) {
            // nettoyage au mieux
        }
    }
}
