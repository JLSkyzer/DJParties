package fr.killian.djparties.download;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Trouve (ou installe) les deux programmes externes.
 * <ul>
 *   <li>yt-dlp : dossier du mod, sinon PATH, sinon telecharge depuis les versions officielles de GitHub.
 *       Mis a jour (yt-dlp -U) s'il a plus de 7 jours, car il casse des que les sites changent.</li>
 *   <li>ffmpeg : dossier du mod, sinon PATH, sinon telecharge (binaire statique .gz d'environ 29 Mo, depuis les versions GitHub
 *       de eugeneware/ffmpeg-static) : un serveur heberge ne permet pas d'installer quoi que ce soit.</li>
 * </ul>
 */
public final class ToolLocator {
    /** {@code ytDlp} est null quand un relais est configure. */
    public record Tools(Path ytDlp, Path ffmpeg) {}

    private static final Duration UPDATE_AFTER = Duration.ofDays(7);
    private static final String BASE_URL = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/";
    private static final String FFMPEG_URL = "https://github.com/eugeneware/ffmpeg-static/releases/download/b6.0/";

    private final Path toolsDir;
    private Tools cached;

    public ToolLocator(Path toolsDir) {
        this.toolsDir = toolsDir;
    }

    public synchronized Tools ensure() throws DownloadException {
        boolean viaRelay = relay() != null;
        if (cached != null && (cached.ytDlp() == null) == viaRelay && (viaRelay || Files.isRegularFile(cached.ytDlp()))
                && Files.isRegularFile(cached.ffmpeg())) {
            return cached;
        }
        Path ffmpeg = findUsable("ffmpeg", "-version");
        if (ffmpeg == null) {
            ffmpeg = installFfmpeg();
        }
        if (viaRelay) {
            // Les telechargements passent par le relais de l'hebergeur : pas besoin de yt-dlp ici.
            cached = new Tools(null, ffmpeg);
            return cached;
        }
        Path ytDlp = findUsable("yt-dlp", "--version");
        if (ytDlp == null) {
            ytDlp = install();
        } else if (ytDlp.startsWith(toolsDir) && isOlderThan(ytDlp, UPDATE_AFTER)) {
            updateYtDlp(ytDlp);
        }
        cached = new Tools(ytDlp, ffmpeg);
        return cached;
    }

    /** Relais de telechargement configure par l'hebergeur ({@code relay.txt}), ou null. */
    public RelayClient.Config relay() {
        return RelayClient.read(toolsDir.resolve("relay.txt"));
    }

    /**
     * Options facultatives de yt-dlp posees par l'hebergeur dans le dossier du mod : {@code cookies.txt} (format Netscape,
     * exporte d'un navigateur connecte) et {@code proxy.txt} (une ligne, ex. http://utilisateur:mdp@hote:port).
     * YouTube refuse souvent les adresses de centres de donnees (HTTP 403) ; ce sont les deux remedes usuels.
     */
    public List<String> extraArgs() {
        List<String> args = new java.util.ArrayList<>();
        Path cookies = toolsDir.resolve("cookies.txt");
        if (Files.isRegularFile(cookies)) {
            args.add("--cookies");
            args.add(cookies.toString());
        }
        Path proxy = toolsDir.resolve("proxy.txt");
        if (Files.isRegularFile(proxy)) {
            try {
                String line = Files.readString(proxy).strip();
                if (!line.isEmpty() && !line.contains("\n")) {
                    args.add("--proxy");
                    args.add(line);
                }
            } catch (IOException ignored) {
                // fichier illisible : on continue sans proxy
            }
        }
        return args;
    }

    /** Appele apres un echec de yt-dlp : un site qui a change se corrige souvent par une mise a jour. */
    public synchronized boolean updateAfterFailure() {
        if (cached == null || cached.ytDlp() == null || !cached.ytDlp().startsWith(toolsDir)) {
            return false;
        }
        try {
            updateYtDlp(cached.ytDlp());
            return true;
        } catch (DownloadException e) {
            return false;
        }
    }

    private void updateYtDlp(Path ytDlp) throws DownloadException {
        ProcessRunner.run(List.of(ytDlp.toString(), "-U"), Duration.ofMinutes(2), 1 << 16);
        try {
            Files.setLastModifiedTime(ytDlp, java.nio.file.attribute.FileTime.from(Instant.now()));
        } catch (IOException ignored) {
            // l'horodatage sert seulement a ne pas remettre a jour a chaque lancement
        }
    }

    private static boolean isOlderThan(Path file, Duration age) {
        try {
            return Files.getLastModifiedTime(file).toInstant().isBefore(Instant.now().minus(age));
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Comme {@link #find}, mais l'outil doit se lancer pour de vrai. Un fichier depose par FTP ou par le panneau de l'hebergeur perd
     * son droit d'execution (ou peut etre le mauvais binaire, ex. un .exe) : on essaie de lui rendre ce droit, et s'il ne se lance toujours
     * pas on l'ignore, ce qui declenche l'installation d'un bon exemplaire par-dessus.
     */
    Path findUsable(String name, String versionArg) {
        Path found = find(name);
        if (found == null || runs(found, versionArg)) {
            return found;
        }
        if (!found.toFile().canExecute() && found.toFile().setExecutable(true) && runs(found, versionArg)) {
            return found;
        }
        return null;   // inutilisable : l'appelant installe un bon exemplaire dans le dossier du mod (par-dessus le mauvais fichier)
    }

    private static boolean runs(Path tool, String versionArg) {
        try {
            return ProcessRunner.run(List.of(tool.toString(), versionArg), Duration.ofSeconds(20), 1 << 16).exitCode() == 0;
        } catch (DownloadException e) {
            return false;
        }
    }

    private Path find(String name) {
        List<String> names = isWindows() ? List.of(name + ".exe") : List.of(name);
        for (String n : names) {
            Path local = toolsDir.resolve(n);
            if (Files.isRegularFile(local)) {
                return local;
            }
        }
        String path = System.getenv("PATH");
        if (path != null) {
            for (String dir : path.split(java.io.File.pathSeparator)) {
                for (String n : names) {
                    try {
                        Path candidate = Path.of(dir.trim()).resolve(n);
                        if (Files.isRegularFile(candidate)) {
                            return candidate;
                        }
                    } catch (RuntimeException ignored) {
                        // entree de PATH invalide
                    }
                }
            }
        }
        return null;
    }

    private Path installFfmpeg() throws DownloadException {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        boolean arm = arch.contains("aarch64") || arch.contains("arm64");
        String asset;
        if (os.contains("win")) {
            asset = "ffmpeg-win32-x64.gz";
        } else if (os.contains("mac")) {
            asset = arm ? "ffmpeg-darwin-arm64.gz" : "ffmpeg-darwin-x64.gz";
        } else {
            asset = arm ? "ffmpeg-linux-arm64.gz" : "ffmpeg-linux-x64.gz";
        }
        Path target = toolsDir.resolve(isWindows() ? "ffmpeg.exe" : "ffmpeg");
        Path tmp = toolsDir.resolve(target.getFileName() + ".download");
        try {
            Files.createDirectories(toolsDir);
            HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(20)).build();
            HttpResponse<InputStream> response = client.send(
                    HttpRequest.newBuilder(URI.create(FFMPEG_URL + asset)).timeout(Duration.ofMinutes(10)).build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                throw new DownloadException(DownloadException.TOOL_MISSING, "ffmpeg : HTTP " + response.statusCode());
            }
            try (InputStream in = new java.util.zip.GZIPInputStream(response.body())) {
                Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            }
            if (Files.size(tmp) < 10_000_000) {
                throw new DownloadException(DownloadException.TOOL_MISSING, "ffmpeg : fichier trop petit");
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            target.toFile().setExecutable(true);
            return target;
        } catch (IOException e) {
            throw new DownloadException(DownloadException.TOOL_MISSING, "installation de ffmpeg dans " + toolsDir
                    + " (le serveur n'a peut-etre pas acces a github.com, ou le dossier n'est pas inscriptible)", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DownloadException(DownloadException.TOOL_MISSING, "interrompu", e);
        } finally {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
                // nettoyage au mieux
            }
        }
    }

    private Path install() throws DownloadException {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        String asset;
        if (os.contains("win")) {
            asset = "yt-dlp.exe";
        } else if (os.contains("mac")) {
            asset = "yt-dlp_macos";
        } else {
            asset = arch.contains("aarch64") || arch.contains("arm64") ? "yt-dlp_linux_aarch64" : "yt-dlp_linux";
        }
        Path target = toolsDir.resolve(isWindows() ? "yt-dlp.exe" : "yt-dlp");
        Path tmp = toolsDir.resolve(target.getFileName() + ".download");
        try {
            Files.createDirectories(toolsDir);
            HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(20)).build();
            HttpResponse<InputStream> response = client.send(
                    HttpRequest.newBuilder(URI.create(BASE_URL + asset)).timeout(Duration.ofMinutes(5)).build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() != 200) {
                throw new DownloadException(DownloadException.TOOL_MISSING, "yt-dlp : HTTP " + response.statusCode());
            }
            try (InputStream in = response.body()) {
                Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
            }
            if (Files.size(tmp) < 1_000_000) {
                throw new DownloadException(DownloadException.TOOL_MISSING, "yt-dlp : fichier trop petit");
            }
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            target.toFile().setExecutable(true);
            return target;
        } catch (IOException e) {
            throw new DownloadException(DownloadException.TOOL_MISSING, "installation de yt-dlp", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DownloadException(DownloadException.TOOL_MISSING, "interrompu", e);
        } finally {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
                // nettoyage au mieux
            }
        }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }
}
