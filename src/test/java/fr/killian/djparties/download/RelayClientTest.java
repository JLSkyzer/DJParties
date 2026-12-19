package fr.killian.djparties.download;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RelayClientTest {
    @TempDir
    Path dir;

    private HttpServer server;
    private final AtomicReference<String> lastAuth = new AtomicReference<>();
    private final AtomicReference<String> lastQuery = new AtomicReference<>();
    private RelayClient client;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/info", ex -> {
            lastAuth.set(ex.getRequestHeaders().getFirst("Authorization"));
            lastQuery.set(ex.getRequestURI().getRawQuery());
            boolean ok = "Bearer secret-token".equals(lastAuth.get());
            byte[] body = (ok ? "{\"title\":\"Titre accentué é\",\"duration\":163.0,\"live\":false}" : "{\"error\":\"jeton\"}").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(ok ? 200 : 401, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.createContext("/api/audio", ex -> {
            byte[] body = "OggS-fake-audio".getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("X-Ext", "we/bm");  // un en-tete hostile : ne doit pas sortir du dossier
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.createContext("/api/live", ex -> {
            byte[] body = "{\"title\":\"Direct\",\"duration\":0,\"live\":true}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.start();
        client = new RelayClient(new RelayClient.Config(URI.create("http://127.0.0.1:" + server.getAddress().getPort()), "secret-token"));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void infoIsParsedAndTheTokenIsSent() throws Exception {
        var info = client.info(URI.create("https://www.youtube.com/watch?v=abc&t=5"));
        assertEquals("Titre accentué é", info.title());
        assertEquals(163, info.durationSeconds());
        assertEquals("Bearer secret-token", lastAuth.get());
        assertEquals("url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3Dabc%26t%3D5", lastQuery.get(), "l'adresse est encodee en entier");
    }

    @Test
    void aWrongTokenIsReportedAsConfiguration() {
        var bad = new RelayClient(new RelayClient.Config(URI.create("http://127.0.0.1:" + server.getAddress().getPort()), "faux"));
        DownloadException e = assertThrows(DownloadException.class, () -> bad.info(URI.create("https://youtu.be/x")));
        assertEquals(DownloadException.TOOL_MISSING, e.translationKey);
        assertTrue(e.getMessage().contains("401"));
    }

    @Test
    void anUnreachableRelayIsAFailureNotACrash() {
        server.stop(0);
        DownloadException e = assertThrows(DownloadException.class, () -> client.info(URI.create("https://youtu.be/x")));
        assertEquals(DownloadException.FAILED, e.translationKey);
    }

    @Test
    void audioLandsInsideTheWorkFolderWhateverTheHeaderSays() throws Exception {
        Path file = client.download(URI.create("https://youtu.be/x"), dir, f -> {});
        assertEquals(dir, file.getParent());
        assertTrue(file.getFileName().toString().startsWith("source."));
        assertEquals("OggS-fake-audio", Files.readString(file));
    }

    @Test
    void configIsReadOnlyWhenItCannotLeakTheToken(@TempDir Path tools) throws Exception {
        Path f = tools.resolve("relay.txt");
        assertNull(RelayClient.read(f), "pas de fichier");
        Files.writeString(f, "https://dj.exemple.fr/\n  jeton  \n");
        var c = RelayClient.read(f);
        assertEquals("https://dj.exemple.fr", c.base().toString());
        assertEquals("jeton", c.token());
        Files.writeString(f, "http://dj.exemple.fr\njeton\n");
        assertNull(RelayClient.read(f), "http vers Internet : refuse, le jeton circulerait en clair");
        Files.writeString(f, "http://127.0.0.1:8099\njeton\n");
        assertNotNull(RelayClient.read(f), "http en local : accepte (essais)");
        Files.writeString(f, "https://dj.exemple.fr\n");
        assertNull(RelayClient.read(f), "jeton manquant");
    }

    @Test
    void downloadReportsProgressUpToOne() throws Exception {
        java.util.List<Double> seen = new java.util.ArrayList<>();
        client.download(URI.create("https://youtu.be/x"), dir, seen::add);
        assertFalse(seen.isEmpty());
        assertEquals(1.0, seen.get(seen.size() - 1), 1e-9);
        for (int i = 1; i < seen.size(); i++) {
            assertTrue(seen.get(i) >= seen.get(i - 1), "l'avancement ne recule jamais");
        }
    }
}
