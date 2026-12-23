package fr.killian.djparties.storage;
import java.nio.file.Path;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
class PlaylistStoreTest {
    @TempDir Path temp;
    @Test void savesOrderAndSeparatesUsbsAndPlayers() throws Exception {
        UUID player=UUID.randomUUID(), usb=UUID.randomUUID();
        String a=UUID.randomUUID().toString(), b=UUID.randomUUID().toString();
        PlaylistStore store=new PlaylistStore(temp);
        store.change(player,usb,"Club",a,true); store.change(player,usb,"Club",b,true); store.change(player,usb,"Club",a,true);
        assertEquals(List.of(a,b),new PlaylistStore(temp).get(player,usb).get("Club"));
        assertTrue(store.get(player,UUID.randomUUID()).isEmpty());
        assertTrue(store.get(UUID.randomUUID(),usb).isEmpty());
        store.change(player,usb,"Club",a,false);
        assertEquals(List.of(b),store.get(player,usb).get("Club"));
    }
}
