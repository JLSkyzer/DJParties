package fr.killian.djparties.storage;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Playlists personnelles persistantes, séparées par clé USB. */
public final class PlaylistStore {
    private static final Gson GSON = new Gson();
    private static final java.lang.reflect.Type TYPE = new TypeToken<LinkedHashMap<String, List<String>>>(){}.getType();
    public static final int MAX_LISTS = 24, MAX_ENTRIES = 2000;
    private final Path root;
    public PlaylistStore(Path root) { this.root = root; }
    private Path file(UUID player, UUID usb) { return root.resolve(player.toString()).resolve(usb + ".json"); }
    public synchronized Map<String, List<String>> get(UUID player, UUID usb) throws LibraryException {
        Path file = file(player, usb);
        if (!Files.isRegularFile(file)) return new LinkedHashMap<>();
        try (var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Map<String, List<String>> result = GSON.fromJson(reader, TYPE);
            return result == null ? new LinkedHashMap<>() : result;
        } catch (IOException | RuntimeException e) { throw new LibraryException(LibraryException.Reason.IO, e); }
    }
    public synchronized void change(UUID player, UUID usb, String name, String track, boolean add) throws LibraryException {
        String clean = UsbLibrary.sanitizeTitle(name);
        Ids.requireId(track);
        Map<String, List<String>> values = get(player, usb);
        if (add) {
            if (!values.containsKey(clean) && values.size() >= MAX_LISTS) throw new LibraryException(LibraryException.Reason.LIBRARY_FULL);
            var list = values.computeIfAbsent(clean, ignored -> new ArrayList<>());
            if (!list.contains(track)) {
                if (values.values().stream().mapToInt(List::size).sum() >= MAX_ENTRIES) throw new LibraryException(LibraryException.Reason.LIBRARY_FULL);
                list.add(track);
            }
        } else if (values.containsKey(clean)) {
            var list = values.get(clean); list.remove(track);
            if (list.isEmpty()) values.remove(clean);
        }
        try {
            Path file = file(player, usb);
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            try (var w = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) { GSON.toJson(values, TYPE, w); }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) { throw new LibraryException(LibraryException.Reason.IO, e); }
    }
}
