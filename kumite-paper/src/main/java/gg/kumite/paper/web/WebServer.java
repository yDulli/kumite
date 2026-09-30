package gg.kumite.paper.web;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import gg.kumite.core.log.DebugCategory;
import gg.kumite.core.log.KumiteLogger;
import gg.kumite.core.web.RateLimiter;
import gg.kumite.core.web.WebInput;
import gg.kumite.paper.config.WebSettings;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;

/**
 * The built-in web server: the pages (a single-page app from the plugin jar, with the preview tags filled in per
 * page), the JSON API behind them, player faces and preview images. Read-only: only GET and HEAD; everything a request
 * brings in is checked by {@link WebInput} first. Runs on its own threads and never touches the main thread.
 */
public final class WebServer {

    // Nulls are written: the pages tell "no rating" (null) from a missing field.
    private static final Gson GSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();
    private static final long DATA_TIMEOUT_SECONDS = 5;
    private static final int MAX_CACHED = 1_000;
    private static final String CSP = "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; "
            + "font-src 'self'; script-src 'self'; connect-src 'self'; base-uri 'none'; form-action 'none'; "
            + "frame-ancestors 'none'";
    private static final String JSON = "application/json; charset=utf-8";
    private static final String HTML = "text/html; charset=utf-8";
    private static final String PNG = "image/png";

    private static final Pattern API_PLAYER = Pattern.compile("/api/players/([^/]+)");
    private static final Pattern API_MATCH = Pattern.compile("/api/matches/([^/]+)");
    private static final Pattern API_LEADERBOARD = Pattern.compile("/api/leaderboards/([^/]+)");
    private static final Pattern API_VERSUS = Pattern.compile("/api/versus/([^/]+)/([^/]+)");
    private static final Pattern API_CLAN = Pattern.compile("/api/clans/([^/]+)");
    private static final Pattern OG_CLAN = Pattern.compile("/og/clan/([^/]+)\\.png");
    private static final Pattern PAGE_CLAN = Pattern.compile("/clan/([^/]+)/?");
    private static final Pattern API_EVENT = Pattern.compile("/api/events/([^/]+)");
    private static final Pattern PAGE_EVENT = Pattern.compile("/event/([^/]+)/?");
    private static final Pattern OG_VERSUS = Pattern.compile("/og/vs/([^/]+)/([^/]+)\\.png");
    private static final Pattern CARD = Pattern.compile("/card/([^/]+)\\.png");
    private static final Pattern PAGE_VERSUS = Pattern.compile("/vs/([^/]+)/([^/]+)/?");
    private static final Pattern AVATAR = Pattern.compile("/avatar/([^/]+)\\.png");
    private static final Pattern OG_PLAYER = Pattern.compile("/og/player/([^/]+)\\.png");
    private static final Pattern OG_MATCH = Pattern.compile("/og/match/([^/]+)\\.png");
    private static final Pattern OG_LEADERBOARD = Pattern.compile("/og/leaderboard/([^/]+)\\.png");
    private static final Pattern PAGE_PLAYER = Pattern.compile("/player/([^/]+)/?");
    private static final Pattern PAGE_MATCH = Pattern.compile("/match/([^/]+)/?");
    private static final Pattern PAGE_LEADERBOARD = Pattern.compile("/leaderboard/([^/]+)/?");
    private static final Pattern SEASON_QUERY = Pattern.compile("(?:^|&)season=([^&]*)");
    private static final Pattern FORWARDED_ADDRESS = Pattern.compile("[0-9A-Fa-f:.]{2,45}");

    /**
     * A finished response.
     *
     * @param gzip the body compressed, if it is worth it ({@code null} otherwise)
     */
    record Response(int status, String type, byte[] body, String cacheControl, byte[] gzip) {

        Response(int status, String type, byte[] body, String cacheControl) {
            this(status, type, body, cacheControl, null);
        }

        /** The same response with its body compressed once, for responses that are sent many times. */
        Response compressed() {
            return gzip != null || !compressible(type) || body.length <= 1024 ? this
                    : new Response(status, type, body, cacheControl, WebServer.gzip(body));
        }
    }

    private record Cached(Response response, long expiresAt) {
    }

    private final WebSettings settings;
    private final WebData data;
    private final KumiteLogger log;
    private final Avatars avatars;
    private final OgImages images;
    private final PageMeta meta;
    private final RateLimiter limiter;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();
    private final Map<String, Response> files = new ConcurrentHashMap<>();
    private final String index;
    private HttpServer server;
    private ThreadPoolExecutor executor;

    public WebServer(WebSettings settings, WebData data, WebTexts texts, KumiteLogger log) {
        this.settings = settings;
        this.data = data;
        this.log = log;
        this.avatars = new Avatars(data, log);
        this.images = new OgImages(avatars, texts, log);
        this.meta = new PageMeta(texts);
        this.limiter = new RateLimiter(settings.requestsPerMinute());
        byte[] page = resource("web/index.html");
        this.index = page == null
                ? "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\" /><!--kumite-head--></head><body>"
                + "<p>The web pages are missing from this build.</p></body></html>"
                : new String(page, StandardCharsets.UTF_8);
    }

    public WebSettings settings() {
        return settings;
    }

    /** Opens the port. Fails if it is taken or the address is invalid. */
    public void start() throws IOException {
        // Visitors that send their request (or read the answer) very slowly must not hold the few web threads: the
        // JDK's server closes such connections after these limits. Only set if nobody configured them already.
        limit("sun.net.httpserver.maxReqTime", "10");
        limit("sun.net.httpserver.maxRspTime", "30");
        AtomicInteger threads = new AtomicInteger();
        executor = new ThreadPoolExecutor(2, 8, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(256), runnable -> {
            Thread thread = new Thread(runnable, "Kumite-Web-" + threads.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        }, new ThreadPoolExecutor.CallerRunsPolicy());
        server = HttpServer.create(new InetSocketAddress(settings.bind(), settings.port()), 64);
        server.setExecutor(executor);
        server.createContext("/", this::handle);
        server.start();
    }

    private static void limit(String property, String seconds) {
        if (System.getProperty(property) == null) {
            System.setProperty(property, seconds);
        }
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
        }
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    /** The port actually in use (differs from the settings when they ask for port 0, e.g. in tests). */
    public int port() {
        return server.getAddress().getPort();
    }

    // ─── Requests ─────────────────────────────────────────────────────────────

    private void handle(HttpExchange exchange) {
        long started = System.nanoTime();
        int status = 500;
        try {
            String method = exchange.getRequestMethod();
            boolean head = "HEAD".equals(method);
            String path = exchange.getRequestURI().getRawPath();
            Response response;
            if (!head && !"GET".equals(method)) {
                exchange.getResponseHeaders().set("Allow", "GET, HEAD");
                response = error(405, "method_not_allowed");
            } else if (path == null || path.length() > 200) {
                response = error(404, "not_found");
            } else if (WebInput.isStaticFile(path)) {
                response = file(path);
            } else if (!limiter.tryAcquire(client(exchange))) {
                exchange.getResponseHeaders().set("Retry-After", String.valueOf(
                        Math.max(1, limiter.retryAfterSeconds(client(exchange)))));
                response = error(429, "too_many_requests");
            } else {
                response = route(path, exchange.getRequestURI().getRawQuery());
            }
            status = response.status();
            send(exchange, response, head);
        } catch (Exception e) {
            boolean slow = e instanceof Unavailable;
            status = slow ? 503 : 500;
            if (!slow) {
                log.debug(DebugCategory.WEB, () -> "Request " + exchange.getRequestURI() + " failed: " + e);
            }
            try {
                send(exchange, error(status, slow ? "unavailable" : "server_error"), false);
            } catch (IOException | RuntimeException ignored) {
                // The response was already on its way.
            }
        } finally {
            exchange.close();
            int finalStatus = status;
            log.debug(DebugCategory.WEB, () -> exchange.getRequestMethod() + " " + exchange.getRequestURI().getRawPath()
                    + " → " + finalStatus + " in " + (System.nanoTime() - started) / 1_000_000 + " ms");
        }
    }

    /** Which response a path gets. Package-private for tests. */
    Response route(String path, String query) {
        if (path.equals("/api/server")) {
            return cached("api:server", Duration.ofSeconds(30), () -> json(data.server()));
        }
        if (path.equals("/api/live")) {
            return cached("api:live", Duration.ofSeconds(2), () -> json(data.live()));
        }
        if (path.equals("/api/clans")) {
            return cached("api:clans", Duration.ofSeconds(30), () -> json(data.clans()));
        }
        if (path.equals("/api/events")) {
            return cached("api:events", Duration.ofSeconds(2),
                    () -> await(data.events().thenApply(Optional::of)).map(this::json).orElseGet(() -> error(404, "not_found")));
        }
        Matcher matcher;
        if ((matcher = API_EVENT.matcher(path)).matches()) {
            String id = matcher.group(1);
            if (!WebInput.isMatchId(id)) {
                return error(404, "not_found");
            }
            return cached("api:event:" + id, Duration.ofSeconds(2),
                    () -> await(data.event(id)).map(this::json).orElseGet(() -> error(404, "not_found")));
        }
        if ((matcher = API_PLAYER.matcher(path)).matches()) {
            String player = matcher.group(1);
            if (!WebInput.isPlayer(player)) {
                return error(404, "not_found");
            }
            return cached("api:player:" + player.toLowerCase(Locale.ROOT), Duration.ofSeconds(30),
                    () -> await(data.player(player)).map(this::json).orElseGet(() -> error(404, "not_found")));
        }
        if ((matcher = API_MATCH.matcher(path)).matches()) {
            String id = matcher.group(1);
            if (!WebInput.isMatchId(id)) {
                return error(404, "not_found");
            }
            return cached("api:match:" + id, Duration.ofMinutes(10),
                    () -> await(data.match(id)).map(this::json).orElseGet(() -> error(404, "not_found")));
        }
        if ((matcher = API_LEADERBOARD.matcher(path)).matches()) {
            String kit = matcher.group(1);
            OptionalInt season = season(query);
            if (!WebInput.isKit(kit) || season == null) {
                return error(404, "not_found");
            }
            return cached("api:leaderboard:" + kit + ":" + season, Duration.ofSeconds(30),
                    () -> await(data.leaderboard(kit, season)).map(this::json).orElseGet(() -> error(404, "not_found")));
        }
        if ((matcher = API_VERSUS.matcher(path)).matches()) {
            String first = matcher.group(1);
            String second = matcher.group(2);
            if (!WebInput.isPlayer(first) || !WebInput.isPlayer(second)) {
                return error(404, "not_found");
            }
            return cached("api:versus:" + (first + "/" + second).toLowerCase(Locale.ROOT), Duration.ofSeconds(30),
                    () -> await(data.versus(first, second)).map(this::json).orElseGet(() -> error(404, "not_found")));
        }
        if ((matcher = API_CLAN.matcher(path)).matches()) {
            String tag = matcher.group(1);
            if (!WebInput.isClanTag(tag)) {
                return error(404, "not_found");
            }
            return cached("api:clan:" + tag.toLowerCase(Locale.ROOT), Duration.ofSeconds(30),
                    () -> await(data.clan(tag)).map(this::json).orElseGet(() -> error(404, "not_found")));
        }
        if ((matcher = OG_CLAN.matcher(path)).matches()) {
            String tag = matcher.group(1);
            if (!WebInput.isClanTag(tag)) {
                return error(404, "not_found");
            }
            return cached("og:clan:" + tag.toLowerCase(Locale.ROOT), Duration.ofMinutes(5),
                    () -> await(data.clan(tag)).map(clan -> png(images.clan(data.server(), clan)))
                            .orElseGet(() -> png(images.server(data.server()))));
        }
        if ((matcher = CARD.matcher(path)).matches()) {
            String player = matcher.group(1);
            if (!WebInput.isPlayer(player)) {
                return error(404, "not_found");
            }
            return cached("card:" + player.toLowerCase(Locale.ROOT), Duration.ofMinutes(5),
                    () -> await(data.player(player)).map(profile -> png(images.card(data.server(), profile)))
                            .orElseGet(() -> error(404, "not_found")));
        }
        if ((matcher = OG_VERSUS.matcher(path)).matches()) {
            String first = matcher.group(1);
            String second = matcher.group(2);
            if (!WebInput.isPlayer(first) || !WebInput.isPlayer(second)) {
                return error(404, "not_found");
            }
            return cached("og:versus:" + (first + "/" + second).toLowerCase(Locale.ROOT), Duration.ofMinutes(5),
                    () -> await(data.versus(first, second)).map(versus -> png(images.versus(data.server(), versus)))
                            .orElseGet(() -> png(images.server(data.server()))));
        }
        if ((matcher = AVATAR.matcher(path)).matches()) {
            Optional<UUID> player = WebInput.uuid(matcher.group(1));
            return player.map(uuid -> new Response(200, PNG, avatars.png(uuid), "public, max-age=21600"))
                    .orElseGet(() -> error(404, "not_found"));
        }
        if (path.equals("/og/server.png")) {
            return cached("og:server", Duration.ofMinutes(10), () -> png(images.server(data.server())));
        }
        if ((matcher = OG_PLAYER.matcher(path)).matches()) {
            String player = matcher.group(1);
            if (!WebInput.isPlayer(player)) {
                return error(404, "not_found");
            }
            return cached("og:player:" + player.toLowerCase(Locale.ROOT), Duration.ofMinutes(5),
                    () -> await(data.player(player)).map(profile -> png(images.player(data.server(), profile)))
                            .orElseGet(() -> png(images.server(data.server()))));
        }
        if ((matcher = OG_MATCH.matcher(path)).matches()) {
            String id = matcher.group(1);
            if (!WebInput.isMatchId(id)) {
                return error(404, "not_found");
            }
            return cached("og:match:" + id, Duration.ofHours(1), () -> await(data.match(id))
                    .map(match -> png(images.match(data.server(), match, meta.mode(match.mode()))))
                    .orElseGet(() -> png(images.server(data.server()))));
        }
        if ((matcher = OG_LEADERBOARD.matcher(path)).matches()) {
            String kit = matcher.group(1);
            if (!WebInput.isKit(kit)) {
                return error(404, "not_found");
            }
            return cached("og:leaderboard:" + kit, Duration.ofMinutes(10), () -> await(data.leaderboard(kit, OptionalInt.empty()))
                    .map(board -> png(images.leaderboard(data.server(), board)))
                    .orElseGet(() -> png(images.server(data.server()))));
        }
        return page(path);
    }

    /** A page of the app with its preview tags; 404 for unknown players, matches and kits. */
    private Response page(String path) {
        return cached("page:" + path, Duration.ofSeconds(30), () -> {
            WebModel.ServerInfo server = data.server();
            PageMeta.Meta page = null;
            Matcher matcher;
            if (path.equals("/") || path.isEmpty() || path.equals("/leaderboard") || path.equals("/leaderboard/")) {
                page = meta.home(server);
            } else if (path.equals("/live") || path.equals("/live/")) {
                page = meta.live(server, data.live());
            } else if (path.equals("/clans") || path.equals("/clans/")) {
                page = meta.clans(server, data.clans());
            } else if (path.equals("/events") || path.equals("/events/")) {
                page = meta.events(server);
            } else if ((matcher = PAGE_EVENT.matcher(path)).matches() && WebInput.isMatchId(matcher.group(1))) {
                page = await(data.event(matcher.group(1))).map(event -> meta.event(server, event)).orElse(null);
            } else if ((matcher = PAGE_CLAN.matcher(path)).matches() && WebInput.isClanTag(matcher.group(1))) {
                page = await(data.clan(matcher.group(1))).map(clan -> meta.clan(server, clan)).orElse(null);
            } else if ((matcher = PAGE_PLAYER.matcher(path)).matches() && WebInput.isPlayer(matcher.group(1))) {
                page = await(data.player(matcher.group(1))).map(profile -> meta.player(server, profile)).orElse(null);
            } else if ((matcher = PAGE_MATCH.matcher(path)).matches() && WebInput.isMatchId(matcher.group(1))) {
                page = await(data.match(matcher.group(1))).map(match -> meta.match(server, match)).orElse(null);
            } else if ((matcher = PAGE_VERSUS.matcher(path)).matches() && WebInput.isPlayer(matcher.group(1))
                    && WebInput.isPlayer(matcher.group(2))) {
                page = await(data.versus(matcher.group(1), matcher.group(2))).map(versus -> meta.versus(server, versus))
                        .orElse(null);
            } else if ((matcher = PAGE_LEADERBOARD.matcher(path)).matches() && WebInput.isKit(matcher.group(1))) {
                page = await(data.leaderboard(matcher.group(1), OptionalInt.empty()))
                        .map(board -> meta.leaderboard(server, board)).orElse(null);
            }
            if (page == null) {
                // The path may hold anything: only a checked form of it goes into the page.
                page = meta.notFound(server, "/");
            }
            String html = index
                    .replace("<html lang=\"en\">", "<html lang=\"" + (server.language().matches("[a-z]{2,8}")
                            ? server.language() : "en") + "\">")
                    .replace("<!--kumite-head-->", PageMeta.head(page, server, settings.baseUrl()));
            return new Response(page.status(), HTML, html.getBytes(StandardCharsets.UTF_8), "no-cache");
        });
    }

    /** A file of the web build from the jar; hashed assets are cached by browsers for a year. */
    private Response file(String path) {
        return files.computeIfAbsent(path, key -> {
            byte[] body = resource("web" + key);
            if (body == null) {
                return error(404, "not_found");
            }
            String cacheControl = key.startsWith("/assets/") ? "public, max-age=31536000, immutable" : "public, max-age=3600";
            return new Response(200, contentType(key), body, cacheControl).compressed();
        });
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    private Response cached(String key, Duration ttl, Supplier<Response> compute) {
        long now = System.currentTimeMillis();
        Cached cached = cache.get(key);
        if (cached != null && cached.expiresAt() > now) {
            return cached.response();
        }
        Response response = compute.get().compressed();
        if (response.status() < 500) {
            if (cache.size() >= MAX_CACHED) {
                cache.values().removeIf(entry -> entry.expiresAt() <= now);
                if (cache.size() >= MAX_CACHED) {
                    cache.clear();
                }
            }
            cache.put(key, new Cached(response, now + ttl.toMillis()));
        }
        return response;
    }

    /** Waits for data (on a web thread); a slow database answers 503 instead of hanging the visitor. */
    private static <T> Optional<T> await(CompletableFuture<Optional<T>> future) {
        try {
            return future.get(DATA_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new Unavailable();
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Unavailable();
        }
    }

    /** The data did not arrive in time. */
    private static final class Unavailable extends RuntimeException {
        Unavailable() {
            super("data did not arrive in time", null, false, false);
        }
    }

    private Response json(Object value) {
        return new Response(200, JSON, GSON.toJson(value).getBytes(StandardCharsets.UTF_8), "public, max-age=15");
    }

    private static Response png(byte[] image) {
        return new Response(200, PNG, image, "public, max-age=300");
    }

    private static Response error(int status, String code) {
        return new Response(status, JSON, ("{\"error\":\"" + code + "\"}").getBytes(StandardCharsets.UTF_8), "no-store");
    }

    /** The season from {@code ?season=<id>}: empty = current, {@code null} = invalid. */
    private static OptionalInt season(String query) {
        if (query == null) {
            return OptionalInt.empty();
        }
        Matcher matcher = SEASON_QUERY.matcher(query);
        if (!matcher.find()) {
            return OptionalInt.empty();
        }
        OptionalInt season = WebInput.number(matcher.group(1));
        return season.isPresent() ? season : null;
    }

    private String client(HttpExchange exchange) {
        if (settings.trustProxy()) {
            String forwarded = exchange.getRequestHeaders().getFirst("X-Forwarded-For");
            if (forwarded != null) {
                String first = forwarded.split(",", 2)[0].strip();
                if (FORWARDED_ADDRESS.matcher(first).matches()) {
                    return first;
                }
            }
        }
        return exchange.getRemoteAddress().getAddress().getHostAddress();
    }

    private void send(HttpExchange exchange, Response response, boolean head) throws IOException {
        var headers = exchange.getResponseHeaders();
        headers.set("Content-Type", response.type());
        headers.set("Cache-Control", response.cacheControl());
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Referrer-Policy", "strict-origin-when-cross-origin");
        headers.set("X-Frame-Options", "DENY");
        headers.set("Content-Security-Policy", CSP);
        byte[] body = response.body();
        if (response.gzip() != null) {
            headers.set("Vary", "Accept-Encoding");
            if (acceptsGzip(exchange)) {
                headers.set("Content-Encoding", "gzip");
                body = response.gzip();
            }
        }
        if (head) {
            exchange.sendResponseHeaders(response.status(), -1);
            return;
        }
        exchange.sendResponseHeaders(response.status(), body.length == 0 ? -1 : body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static boolean acceptsGzip(HttpExchange exchange) {
        String accepted = exchange.getRequestHeaders().getFirst("Accept-Encoding");
        return accepted != null && accepted.toLowerCase(Locale.ROOT).contains("gzip");
    }

    private static boolean compressible(String type) {
        return type.startsWith("text/") || type.startsWith("application/json") || type.startsWith("application/javascript")
                || type.startsWith("image/svg");
    }

    private static byte[] gzip(byte[] body) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream(body.length / 3);
            try (GZIPOutputStream zip = new GZIPOutputStream(out)) {
                zip.write(body);
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String contentType(String path) {
        String name = path.toLowerCase(Locale.ROOT);
        if (name.endsWith(".js")) {
            return "application/javascript; charset=utf-8";
        } else if (name.endsWith(".css")) {
            return "text/css; charset=utf-8";
        } else if (name.endsWith(".svg")) {
            return "image/svg+xml";
        } else if (name.endsWith(".png")) {
            return PNG;
        } else if (name.endsWith(".woff2")) {
            return "font/woff2";
        } else if (name.endsWith(".woff")) {
            return "font/woff";
        } else if (name.endsWith(".ico")) {
            return "image/x-icon";
        } else if (name.endsWith(".webmanifest")) {
            return "application/manifest+json";
        }
        return "text/plain; charset=utf-8";
    }

    private static byte[] resource(String name) {
        try (InputStream in = WebServer.class.getClassLoader().getResourceAsStream(name)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException e) {
            return null;
        }
    }
}
