package fr.killian.djparties.storage;

import static org.junit.jupiter.api.Assertions.*;

import fr.killian.djparties.storage.LibraryException.Reason;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UsbLibraryTest {
    @TempDir
    Path tmp;

    private TrackInfo add(UsbLibrary lib, String title, long durationMs) throws Exception {
        String id = UsbLibrary.newTrackId();
        Files.createDirectories(lib.stagingPath(id).getParent());
        Files.write(lib.stagingPath(id), new byte[]{1, 2, 3});
        return lib.commit(id, title, durationMs, 120.0, new byte[]{9, 9});
    }

    private static Reason reasonOf(org.junit.jupiter.api.function.Executable e) {
        return assertThrows(LibraryException.class, e).reason;
    }

    @Test
    void addKeepsOrderAndSurvivesReload() throws Exception {
        UsbLibrary lib = new UsbLibrary(tmp.resolve("usb"));
        TrackInfo a = add(lib, "A", 1000);
        TrackInfo b = add(lib, "B", 2000);
        assertEquals(List.of(a, b), lib.list());
        assertTrue(Files.isRegularFile(lib.audioPath(a.id())));
        assertArrayEquals(new byte[]{9, 9}, lib.readWave(a.id()));
        assertEquals(List.of(a, b), new UsbLibrary(tmp.resolve("usb")).list(), "relu depuis le disque");
    }

    @Test
    void durationLimitIsEnforcedAtCommit() throws Exception {
        UsbLibrary lib = new UsbLibrary(tmp.resolve("usb"));
        assertEquals(Reason.TOO_LONG, reasonOf(() -> add(lib, "long", Limits.maxDurationMs() + 1)));
        add(lib, "pile 5 min", Limits.maxDurationMs());
        assertEquals(1, lib.list().size());
    }

    @Test
    void rejectedCommitLeavesNothingBehind() throws Exception {
        UsbLibrary lib = new UsbLibrary(tmp.resolve("usb"));
        String id = UsbLibrary.newTrackId();
        Files.createDirectories(tmp.resolve("usb"));
        Files.write(lib.stagingPath(id), new byte[]{1});
        assertEquals(Reason.TOO_LONG, reasonOf(() -> lib.commit(id, "x", Limits.maxDurationMs() + 1, 0, null)));
        assertFalse(Files.exists(lib.stagingPath(id)));
        assertTrue(lib.list().isEmpty());
    }

    @Test
    void libraryFullIsRefused() throws Exception {
        UsbLibrary lib = new UsbLibrary(tmp.resolve("usb"));
        for (int i = 0; i < Limits.maxTracksPerUsb(); i++) {
            add(lib, "t" + i, 1000);
        }
        assertEquals(Reason.LIBRARY_FULL, reasonOf(() -> add(lib, "de trop", 1000)));
    }

    @Test
    void theConfiguredLimitIsUsedNotAFixedThirty() throws Exception {
        Limits.set(45, 5);
        try {
            UsbLibrary lib = new UsbLibrary(tmp.resolve("usb"));
            for (int i = 0; i < 45; i++) {
                add(lib, "t" + i, 1000);
            }
            assertEquals(45, lib.list().size());
            assertEquals(Reason.LIBRARY_FULL, reasonOf(() -> add(lib, "de trop", 1000)));
        } finally {
            Limits.reset();
        }
    }

    @Test
    void theConfiguredDurationIsUsed() throws Exception {
        Limits.set(30, 8);
        try {
            UsbLibrary lib = new UsbLibrary(tmp.resolve("usb"));
            add(lib, "7 min", 7 * 60_000L);
            assertEquals(Reason.TOO_LONG, reasonOf(() -> add(lib, "9 min", 9 * 60_000L)));
        } finally {
            Limits.reset();
        }
    }

    @Test
    void renameDeleteMove() throws Exception {
        UsbLibrary lib = new UsbLibrary(tmp.resolve("usb"));
        TrackInfo a = add(lib, "A", 1000);
        TrackInfo b = add(lib, "B", 1000);
        TrackInfo c = add(lib, "C", 1000);
        assertEquals("Nouveau", lib.rename(b.id(), "  Nouveau\n ").title());
        lib.move(c.id(), 0);
        assertEquals(List.of(c.id(), a.id(), b.id()), lib.list().stream().map(TrackInfo::id).toList());
        lib.move(c.id(), 99);
        assertEquals(c.id(), lib.list().get(2).id(), "position hors liste = fin");
        lib.delete(a.id());
        assertFalse(Files.exists(lib.audioPath(a.id())));
        assertFalse(Files.exists(lib.wavePath(a.id())));
        assertEquals(2, new UsbLibrary(tmp.resolve("usb")).list().size());
        assertEquals(Reason.UNKNOWN_TRACK, reasonOf(() -> lib.delete(a.id())));
    }

    @Test
    void titleIsSanitized() throws Exception {
        assertEquals("a b", UsbLibrary.sanitizeTitle("a\u0000\tb"));
        assertEquals(Limits.MAX_TITLE_LENGTH, UsbLibrary.sanitizeTitle("x".repeat(500)).length());
        assertEquals(Reason.BAD_TITLE, reasonOf(() -> UsbLibrary.sanitizeTitle("   ")));
        assertEquals(Reason.BAD_TITLE, reasonOf(() -> UsbLibrary.sanitizeTitle(null)));
    }

    @Test
    void idsCannotEscapeTheFolder() {
        UsbLibrary lib = new UsbLibrary(tmp.resolve("usb"));
        for (String bad : new String[]{"../secret", "..\\x", "", "abc", null, "A".repeat(36)}) {
            assertEquals(Reason.BAD_ID, reasonOf(() -> lib.audioPath(bad)), String.valueOf(bad));
            assertEquals(Reason.BAD_ID, reasonOf(() -> lib.delete(bad)), String.valueOf(bad));
        }
    }

    @Test
    void cuesArePerPlayerAndPersistent() throws Exception {
        CueStore store = new CueStore(tmp.resolve("cues"));
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        String track = UsbLibrary.newTrackId();
        assertArrayEquals(new long[]{-1, -1, -1, -1, -1, -1, -1, -1}, store.get(p1, track));
        store.set(p1, track, 2, 45_000);
        store.set(p1, track, 0, 1_500);
        assertArrayEquals(new long[]{1_500, -1, 45_000, -1, -1, -1, -1, -1}, new CueStore(tmp.resolve("cues")).get(p1, track));
        assertArrayEquals(new long[]{-1, -1, -1, -1, -1, -1, -1, -1}, store.get(p2, track));
        assertArrayEquals(new long[]{-1, -1, 45_000, -1, -1, -1, -1, -1}, store.set(p1, track, 0, CueStore.UNSET));
        assertEquals(Reason.BAD_SLOT, reasonOf(() -> store.set(p1, track, 8, 0)));
        assertEquals(Reason.BAD_SLOT, reasonOf(() -> store.set(p1, track, 0, -2)));
        assertEquals(Reason.BAD_ID, reasonOf(() -> store.get(p1, "../x")));
    }
}
