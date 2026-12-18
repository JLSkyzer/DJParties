package fr.killian.djparties.download;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class UrlPolicyTest {
    @Test
    void knownSitesAreAccepted() throws Exception {
        for (String ok : new String[]{
                "https://www.youtube.com/watch?v=jNQXAC9IVRw", "https://youtu.be/jNQXAC9IVRw",
                "https://music.youtube.com/watch?v=x", "https://soundcloud.com/a/b", "https://artist.bandcamp.com/track/t"}) {
            assertNotNull(UrlPolicy.validate(ok), ok);
        }
    }

    @Test
    void everythingElseIsRefused() {
        for (String bad : new String[]{
                "http://www.youtube.com/watch?v=x", "ftp://youtube.com/x", "https://localhost/x", "https://127.0.0.1/x",
                "https://192.168.50.12/x", "https://evilyoutube.com/x", "https://youtube.com.evil.org/x",
                "https://user:pw@youtube.com/x", "file:///C:/Windows/win.ini", "--exec calc", "", "  ", null,
                "https://youtube.com/watch?v=a b", "https://youtube.com/x\n--exec"}) {
            assertThrows(DownloadException.class, () -> UrlPolicy.validate(bad), String.valueOf(bad));
        }
    }
}
