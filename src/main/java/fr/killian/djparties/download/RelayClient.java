package fr.killian.djparties.download;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/**
 * Client du relais de telechargement (dossier {@code relais/} du depot) : un petit service que l'hebergeur fait tourner chez lui,
 * qui lance yt-dlp avec son adresse IP personnelle. Utilise quand {@code djparties/tools/relay.txt} existe
 * (ligne 1 : adresse du relais, ligne 2 : jeton). La conversion (ffmpeg) reste faite ici, sur le serveur Minecraft.
 */
public final class RelayClient {
    public record Config(URI base, String token) {}

    private static final long MAX_BYTES = 100L << 20;
    private static final HttpClient HTTP = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(15)).build();

    private final Config config;

    public RelayClient(Config config) {
        this.config = config;
    }

    /** Lit {@code relay.txt} ; null s'il n'existe pas ou s'il est mal forme. */
    public static Config read(Path file) {
        try {
            if (!Files.isRegularFile(file)) {
                return null;
            }
            var lines = Files.readAllLines(file, StandardCharsets.UTF_8).stream().map(String::strip).filter(l -> !l.isEmpty()).toList();
            if (lines.size() < 2) {
                return null;
            }
            URI base = URI.create(lines.get(0).replaceAll("/+$", ""));
            boolean local = "localhost".equals(base.getHost()) || "127.0.0.1".equals(base.getHost());
            if (base.getHost() == null || !("https".equals(base.getScheme()) || local && "http".equals(base.getScheme()))) {
                return null; // le jeton ne doit jamais circuler en clair sur Internet
            }
            return new Config(base, lines.get(1));
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }

    private HttpRequest request(String path, URI url, Duration timeout) {
        URI target = URI.create(config.base() + path + "?url=" + URLEncoder.encode(url.toString(), StandardCharsets.UTF_8));
        return HttpRequest.newBuilder(target).timeout(timeout).header("Authorization", "Bearer " + config.token()).GET().build();
    }

    TrackDownloader.VideoInfo info(URI url) throws DownloadException {
        try {
            HttpResponse<String> r = HTTP.send(request("/api/info", url, Duration.ofSeconds(90)), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() != 200) {
                throw failure(r.statusCode(), r.body());
            }
            JsonObject o = JsonParser.parseString(r.body()).getAsJsonObject();
            String title = o.has("title") && !o.get("title").getAsString().isBlank() ? o.get("title").getAsString() : "Sans titre";
            boolean live = o.has("live") && o.get("live").getAsBoolean();
            long seconds = live ? 0 : (long) Math.ceil(o.has("duration") ? o.get("duration").getAsDouble() : 0);
            return new TrackDownloader.VideoInfo(title, seconds);
        } catch (IOException | RuntimeException e) {
            throw new DownloadException(DownloadException.FAILED, "relais injoignable ou reponse illisible : " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DownloadException(DownloadException.TIMEOUT, "interrompu", e);
        }
    }

    /** Telecharge l'audio dans {@code tmp} (fichier {@code source.<ext>}) et le rend. */
    Path download(URI url, Path tmp, java.util.function.DoubleConsumer onFraction) throws DownloadException, IOException {
        try {
            HttpResponse<InputStream> r = HTTP.send(request("/api/audio", url, Duration.ofMinutes(5)), HttpResponse.BodyHandlers.ofInputStream());
            if (r.statusCode() != 200) {
                try (InputStream in = r.body()) {
                    throw failure(r.statusCode(), new String(in.readNBytes(2000), StandardCharsets.UTF_8));
                }
            }
            String ext = r.headers().firstValue("X-Ext").orElse("bin").replaceAll("[^A-Za-z0-9]", "");
            Path target = tmp.resolve("source." + (ext.isEmpty() ? "bin" : ext));
            // Le relais plafonne deja a 100 Mo : on ne lui fait pas confiance pour autant.
            long expected = r.headers().firstValueAsLong("Content-Length").orElse(-1);
            try (InputStream in = r.body(); java.io.OutputStream out = Files.newOutputStream(target)) {
                byte[] buffer = new byte[1 << 16];
                long total = 0;
                for (int n; (n = in.read(buffer)) > 0; ) {
                    total += n;
                    if (total > MAX_BYTES) {
                        throw new DownloadException(DownloadException.FAILED, "fichier du relais trop gros");
                    }
                    out.write(buffer, 0, n);
                    if (expected > 0) {
                        onFraction.accept((double) total / expected);
                    }
                }
            }
            return target;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DownloadException(DownloadException.TIMEOUT, "interrompu", e);
        }
    }

    private static DownloadException failure(int status, String body) {
        String detail = body == null ? "" : body.replaceAll("\\s+", " ").strip();
        String key = status == 401 ? DownloadException.TOOL_MISSING : status == 429 ? DownloadException.BUSY : DownloadException.FAILED;
        return new DownloadException(key, "relais HTTP " + status + (status == 401 ? " (jeton refuse)" : "") + " : " + detail);
    }
}
