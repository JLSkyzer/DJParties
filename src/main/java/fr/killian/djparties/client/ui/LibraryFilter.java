package fr.killian.djparties.client.ui;
import fr.killian.djparties.storage.TrackInfo;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
final class LibraryFilter {
    static List<TrackInfo> filter(List<TrackInfo> tracks, List<String> playlist, String query, int sort) {
        var out = new ArrayList<TrackInfo>();
        if (playlist == null) out.addAll(tracks);
        else {
            var byId = new java.util.HashMap<String,TrackInfo>();
            tracks.forEach(t -> byId.put(t.id(),t));
            for (String id : playlist) if (byId.containsKey(id)) out.add(byId.get(id));
        }
        String q = query.strip().toLowerCase(Locale.ROOT);
        out.removeIf(t -> !(t.title()+" "+t.artist()+" "+t.genre()+" "+t.musicalKey()).toLowerCase(Locale.ROOT).contains(q));
        if (sort == 1) out.sort(Comparator.comparing(TrackInfo::title, String.CASE_INSENSITIVE_ORDER));
        if (sort == 2) out.sort(Comparator.comparingDouble(TrackInfo::bpm));
        if (sort == 3) out.sort(Comparator.comparingLong(TrackInfo::durationMs));
        return out;
    }
    static String next(String current, java.util.Map<String,List<String>> lists) {
        var names = new ArrayList<String>(); names.add(""); names.addAll(lists.keySet());
        return names.get((names.indexOf(current) + 1) % names.size());
    }
    private LibraryFilter() {}
}
