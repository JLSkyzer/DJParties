package fr.killian.djparties.download;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;

/**
 * Seules les adresses https de sites connus sont acceptees. Sans cette liste, yt-dlp irait chercher
 * n'importe quelle adresse (reseau interne du serveur compris) pour le compte d'un joueur.
 */
public final class UrlPolicy {
    public static final List<String> ALLOWED_DOMAINS = List.of(
            "youtube.com", "youtu.be", "soundcloud.com", "bandcamp.com", "vimeo.com",
            "dailymotion.com", "dai.ly", "twitch.tv", "mixcloud.com", "archive.org");
    private static final int MAX_LENGTH = 400;

    public static URI validate(String raw) throws DownloadException {
        if (raw == null) {
            throw new DownloadException(DownloadException.BAD_URL, "null");
        }
        String text = raw.trim();
        if (text.isEmpty() || text.length() > MAX_LENGTH || text.chars().anyMatch(c -> c <= 32 || c == 127)) {
            throw new DownloadException(DownloadException.BAD_URL, "forme");
        }
        URI uri;
        try {
            uri = new URI(text);
        } catch (URISyntaxException e) {
            throw new DownloadException(DownloadException.BAD_URL, "syntaxe", e);
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getUserInfo() != null || uri.getHost() == null) {
            throw new DownloadException(DownloadException.BAD_URL, "schema ou hote");
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        for (String domain : ALLOWED_DOMAINS) {
            if (host.equals(domain) || host.endsWith("." + domain)) {
                return uri;
            }
        }
        throw new DownloadException(DownloadException.UNSUPPORTED_SITE, host);
    }

    private UrlPolicy() {}
}
