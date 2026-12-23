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

    /**
     * Avancement : l'etape et un pourcentage GLOBAL de 0 a 100. Repartition : verification 0-10, telechargement 10-60,
     * conversion 60-88, analyse 88-99, fini 100.
     */
    @FunctionalInterface
    public interface Progress {
        void update(Stage stage, int percent);
    }

    static final int DOWNLOAD_FROM = 10, DOWNLOAD_TO = 60, CONVERT_TO = 88, ANALYZE_TO = 99;

    static int between(int from, int to, double fraction) {
        return from + (int) Math.round((to - from) * Math.max(0, Math.min(1, fraction)));
    }

    /** Avancement du telechargement d'apres une ligne {@code DJP:<octets recus>:<total>:<total estime>} de yt-dlp ; -1 si illisible. */
    static double parseYtDlpProgress(String line) {
        if (!line.startsWith("DJP:")) {
            return -1;
        }
        String[] p = line.split(":");
        try {
            double done = Double.parseDouble(p[1].trim());
            for (int i = 2; i <= 3 && i < p.length; i++) {
                String t = p[i].trim();
                if (!t.equals("NA") && !t.equals("None") && !t.isEmpty()) {
                    double total = Double.parseDouble(t);
                    if (total > 0) {
                        return Math.min(1, done / total);
                    }
                }
            }
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException ignored) {
            // ligne d'un autre format : sans importance
        }
        return -1;
    }

    /** Avancement de la conversion d'apres une ligne {@code out_time_us=...} de {@code ffmpeg -progress} ; -1 sinon. */
    static double parseFfmpegProgress(String line, long totalSeconds) {
        if (totalSeconds <= 0 || !line.startsWith("out_time_us=")) {
            return -1;
        }
        try {
            return Math.min(1, Long.parseLong(line.substring(12).trim()) / 1e6 / totalSeconds);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static final Duration INFO_TIMEOUT = Duration.ofSeconds(60);
    private static final Duration DOWNLOAD_TIMEOUT = Duration.ofMinutes(4);
    private static final Duration ENCODE_TIMEOUT = Duration.ofMinutes(3);
    /** Tolerance sur la duree mesuree apres decodage (un "5:00" annonce peut durer quelques centiemes de plus). */
    private static final long DURATION_TOLERANCE_MS = 1500;

    private final ToolLocator locator;
    private final Path workDir;

    public TrackDownloader(ToolLocator locator, Path workDir) {
        this.locator = locator;
        this.workDir = workDir;
    }

    /** Local import limited to files placed by the administrator in djparties/imports. */
    public TrackInfo importLocal(String name,UsbLibrary library,Progress progress) throws DownloadException {
        String id=UsbLibrary.newTrackId();
        try{
            if(name.isBlank()||name.contains("/")||name.contains("\\")||name.contains(":")||name.contains("..")
                ||!name.toLowerCase(java.util.Locale.ROOT).matches(".*\\.(ogg|mp3|wav|flac|m4a|aac)$"))
                throw new DownloadException(DownloadException.BAD_URL,"Nom de fichier invalide");
            Path imports=workDir.getParent().resolve("imports");
            Path source=imports.resolve(name);
            if(!Files.isRegularFile(source,java.nio.file.LinkOption.NOFOLLOW_LINKS)||!source.toRealPath().getParent().equals(imports.toRealPath())||Files.size(source)>100L*1024*1024)
                throw new DownloadException(DownloadException.BAD_URL,"Import absent ou trop volumineux");
            Tools tools=locator.ensure();
            Path target=library.stagingPath(id);Files.createDirectories(target.getParent());
            progress.update(Stage.CONVERTING,60);
            // Local input only: ffmpeg must not follow network URLs embedded in a file.
            var result=ProcessRunner.run(List.of(tools.ffmpeg().toString(),"-hide_banner","-loglevel","error","-nostdin","-y",
                "-protocol_whitelist","file,pipe","-i",source.toString(),"-vn","-t",Long.toString(Limits.maxDurationMs()/1000+5),
                "-ac","2","-ar","44100","-c:a","libvorbis","-q:a","4","-f","ogg",target.toString()),ENCODE_TIMEOUT,1<<16);
            if(result.exitCode()!=0)throw new DownloadException(DownloadException.FAILED,"Import conversion failed");
            progress.update(Stage.ANALYZING,88);
            short[] pcm=decodePcm(tools,target);long duration=pcm.length*1000L/AudioAnalysis.SAMPLE_RATE;
            if(duration<=0||duration>Limits.maxDurationMs()+DURATION_TOLERANCE_MS)throw new DownloadException(DownloadException.TOO_LONG,"Durée import");
            double bpm=AudioAnalysis.estimateBpm(pcm);
            TrackInfo track=library.commit(id,name.substring(0,name.lastIndexOf('.')),Math.min(duration,Limits.maxDurationMs()),bpm,
                AudioAnalysis.wavePeaks(pcm),AudioAnalysis.estimateBeatOffset(pcm,bpm),MusicAnalysis.analyze(pcm));
            progress.update(Stage.DONE,100);return track;
        }catch(IOException e){throw new DownloadException(DownloadException.FAILED,"Import",e);}
        catch(LibraryException e){throw DownloadException.of(e);}
        finally{try{Files.deleteIfExists(library.stagingPath(id));}catch(Exception ignored){}}
    }

    public TrackInfo download(String rawUrl, UsbLibrary library, Progress progress) throws DownloadException {
        URI url = UrlPolicy.validate(rawUrl);
        Tools tools = locator.ensure();
        progress.update(Stage.CHECKING, 2);
        RelayClient relay = tools.ytDlp() == null && locator.relay() != null ? new RelayClient(locator.relay()) : null;
        VideoInfo info = relay != null ? relay.info(url) : fetchInfo(tools, url);
        if (info.durationSeconds() <= 0) {
            throw new DownloadException(DownloadException.NO_DURATION, "duree inconnue ou direct");
        }
        if (info.durationSeconds() * 1000 > Limits.maxDurationMs()) {
            throw new DownloadException(DownloadException.TOO_LONG, info.durationSeconds() + " s");
        }

        String trackId = UsbLibrary.newTrackId();
        Path tmp = null;
        try {
            Files.createDirectories(workDir);
            tmp = Files.createTempDirectory(workDir, "dl-");
            progress.update(Stage.DOWNLOADING, DOWNLOAD_FROM);
            Path source = relay != null
                    ? relay.download(url, tmp, f -> progress.update(Stage.DOWNLOADING, between(DOWNLOAD_FROM, DOWNLOAD_TO, f)))
                    : downloadAudio(tools, url, tmp, f -> progress.update(Stage.DOWNLOADING, between(DOWNLOAD_FROM, DOWNLOAD_TO, f)));

            progress.update(Stage.CONVERTING, DOWNLOAD_TO);
            Path staging = library.stagingPath(trackId);
            Files.createDirectories(staging.getParent());
            encode(tools, source, staging, info.durationSeconds(), f -> progress.update(Stage.CONVERTING, between(DOWNLOAD_TO, CONVERT_TO, f)));

            progress.update(Stage.ANALYZING, CONVERT_TO);
            short[] pcm = decodePcm(tools, staging);
            progress.update(Stage.ANALYZING, between(CONVERT_TO, ANALYZE_TO, 0.5));
            long durationMs = pcm.length * 1000L / AudioAnalysis.SAMPLE_RATE;
            if (durationMs > Limits.maxDurationMs() + DURATION_TOLERANCE_MS) {
                throw new DownloadException(DownloadException.TOO_LONG, durationMs + " ms mesures");
            }
            durationMs = Math.min(durationMs, Limits.maxDurationMs());
            double bpm = AudioAnalysis.estimateBpm(pcm);
            TrackInfo track = library.commit(trackId, info.title(), durationMs,
                    bpm, AudioAnalysis.wavePeaks(pcm), AudioAnalysis.estimateBeatOffset(pcm, bpm), MusicAnalysis.analyze(pcm));
            progress.update(Stage.DONE, 100);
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

    private Path downloadAudio(Tools tools, URI url, Path tmp, java.util.function.DoubleConsumer onFraction) throws DownloadException, IOException {
        List<String> cmd = withExtras(List.of(tools.ytDlp().toString(), "--ignore-config", "--no-playlist", "--playlist-items", "1",
                "--no-warnings", "-f", "bestaudio/best", "--max-filesize", "100M", "--no-mtime",
                "--newline", "--progress-template", "download:DJP:%(progress.downloaded_bytes)s:%(progress.total_bytes)s:%(progress.total_bytes_estimate)s",
                "-o", tmp.resolve("source.%(ext)s").toString()), url);
        ProcessRunner.Result r = ProcessRunner.run(cmd, DOWNLOAD_TIMEOUT, 1 << 20, line -> {
            double f = parseYtDlpProgress(line);
            if (f >= 0) {
                onFraction.accept(f);
            }
        });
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

    private void encode(Tools tools, Path source, Path target, long totalSeconds, java.util.function.DoubleConsumer onFraction) throws DownloadException {
        // -t : un peu plus que la limite, pour pouvoir detecter un depassement sans encoder un son interminable.
        long cap = Limits.maxDurationMs() / 1000 + 5;
        List<String> cmd = List.of(tools.ffmpeg().toString(), "-hide_banner", "-loglevel", "error", "-nostdin", "-y",
                "-progress", "pipe:1", "-nostats",
                "-i", source.toString(), "-vn", "-map_metadata", "-1", "-t", Long.toString(cap),
                "-ac", "2", "-ar", "44100", "-c:a", "libvorbis", "-q:a", "4", "-f", "ogg", target.toString());
        long expected = Math.min(totalSeconds, cap);
        ProcessRunner.Result r = ProcessRunner.run(cmd, ENCODE_TIMEOUT, 1 << 20, line -> {
            double f = parseFfmpegProgress(line, expected);
            if (f >= 0) {
                onFraction.accept(f);
            }
        });
        if (r.exitCode() != 0) {
            throw new DownloadException(DownloadException.FAILED, "ffmpeg : " + r.stderrTail());
        }
    }

    private short[] decodePcm(Tools tools, Path ogg) throws DownloadException {
        List<String> cmd = List.of(tools.ffmpeg().toString(), "-hide_banner", "-loglevel", "error", "-nostdin",
                "-i", ogg.toString(), "-vn", "-ac", "1", "-ar", Integer.toString(AudioAnalysis.SAMPLE_RATE), "-f", "s16le", "-");
        ProcessRunner.Result r = ProcessRunner.run(cmd, ENCODE_TIMEOUT, (int) ((Limits.maxDurationMs() / 1000 + 5) * AudioAnalysis.SAMPLE_RATE * 2));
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
