package gg.kumite.paper.config;

/**
 * config.yml → {@code web}: the built-in web pages.
 *
 * @param enabled           start the web server
 * @param bind              address to listen on ({@code 0.0.0.0} = all)
 * @param port              TCP port
 * @param publicUrl         the address players open, without a trailing slash; empty if unknown (no links then)
 * @param name              server name on the pages and in previews
 * @param requestsPerMinute per visitor; 0 = no limit
 * @param trustProxy        take the visitor address from {@code X-Forwarded-For} (only behind a reverse proxy)
 */
public record WebSettings(boolean enabled, String bind, int port, String publicUrl, String name,
                          int requestsPerMinute, boolean trustProxy) {

    public static final WebSettings DEFAULT = new WebSettings(false, "0.0.0.0", 8080, "", "Kumite", 120, false);

    /** The match page link for the chat, or empty if no public address is set. */
    public String matchLink() {
        return publicUrl.isEmpty() ? "" : publicUrl + "/match/{id}";
    }

    /** Where the pages can be opened: the public address, or the local one. */
    public String baseUrl() {
        if (!publicUrl.isEmpty()) {
            return publicUrl;
        }
        String host = bind.equals("0.0.0.0") || bind.equals("::") ? "localhost" : bind;
        return "http://" + host + ":" + port;
    }
}
