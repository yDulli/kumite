package gg.kumite.paper.web;

import static org.assertj.core.api.Assertions.assertThat;

import gg.kumite.paper.TestLogs;
import gg.kumite.paper.config.WebSettings;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class WebServerTest {

    private static final String MATCH_ID = "01J8Z3K9Q7W5X2V4B6N8M0P1R3";
    private static final UUID BOT = UUID.fromString("20b7cb73-38d4-4a7a-a97b-c63b8854a227");
    private static final UUID RIVAL = UUID.fromString("06624dd2-b8ac-3746-b5e5-1c2851ca601f");

    private final List<String> logs = new ArrayList<>();
    private final HttpClient http = HttpClient.newHttpClient();
    private WebServer server;

    /** Answers like a small server with one kit, one season, two players and one match. */
    private static final class FakeData implements WebData {

        @Override
        public WebModel.ServerInfo server() {
            return new WebModel.ServerInfo("Test <Server>", "en",
                    List.of(new WebModel.KitInfo("nodebuff", "NoDebuff", "#E5484D", true)),
                    List.of(new WebModel.SeasonInfo(1, "Season 1", true, 0, null)), 1,
                    List.of(new WebModel.BeltInfo("White", "#F2F2F2", 0)), 5);
        }

        @Override
        public CompletableFuture<Optional<WebModel.PlayerProfile>> player(String query) {
            if (!query.equalsIgnoreCase("KumiteBot")) {
                return CompletableFuture.completedFuture(Optional.empty());
            }
            WebModel.Record record = new WebModel.Record(3, 2, 1, 0, 2, 1, 67, 1, 2);
            WebModel.Rating rating = new WebModel.Rating(1612, true, 0, 5, 4, 1, 1620,
                    new WebModel.BeltInfo("Orange", "#F28C28", 1550), 1, 10);
            return CompletableFuture.completedFuture(Optional.of(new WebModel.PlayerProfile(BOT.toString(), "KumiteBot",
                    server().seasons().getFirst(), record, List.of(new WebModel.KitStanding("nodebuff", record, rating)),
                    List.of(new WebModel.HistoryItem(MATCH_ID, "nodebuff", "1v1", true, 61_000, 60_000, "win",
                            List.of("KumiteRival"), 1600, 1612)),
                    Map.of("nodebuff", List.of(new WebModel.RatingPoint(1_000, 1600), new WebModel.RatingPoint(61_000, 1612))),
                    new WebModel.ClanRef("KMT", "Kumite Bots", "#FFAA00"))));
        }

        @Override
        public CompletableFuture<Optional<WebModel.Match>> match(String id) {
            if (!id.equals(MATCH_ID)) {
                return CompletableFuture.completedFuture(Optional.empty());
            }
            WebModel.Combat combat = new WebModel.Combat(12, 4, 9.5, 3.0, 2, 0, 0, 0, 0, 0, 0, 0, 0, 7.5);
            return CompletableFuture.completedFuture(Optional.of(new WebModel.Match(MATCH_ID, "nodebuff", "dojo", "1v1",
                    true, server().seasons().getFirst(), 1_000, 61_000, 60_000, "victory", 0, List.of(
                    List.of(new WebModel.MatchPlayer(BOT.toString(), "KumiteBot", 0, true, 1600, 1612, combat)),
                    List.of(new WebModel.MatchPlayer(RIVAL.toString(), "KumiteRival", 1, false, 1600, 1588, combat))))));
        }

        @Override
        public CompletableFuture<Optional<WebModel.Versus>> versus(String first, String second) {
            if (!first.equalsIgnoreCase("KumiteBot") || !second.equalsIgnoreCase("KumiteRival")) {
                return CompletableFuture.completedFuture(Optional.empty());
            }
            return CompletableFuture.completedFuture(Optional.of(new WebModel.Versus(
                    new WebModel.PlayerRef(BOT.toString(), "KumiteBot"), new WebModel.PlayerRef(RIVAL.toString(), "KumiteRival"),
                    3, 1, 1, List.of(new WebModel.VersusMatch(MATCH_ID, "nodebuff", "1v1", true, 61_000, 60_000, "win")))));
        }

        @Override
        public CompletableFuture<Optional<WebModel.Leaderboard>> leaderboard(String kit, OptionalInt season) {
            if (!kit.equals("nodebuff")) {
                return CompletableFuture.completedFuture(Optional.empty());
            }
            return CompletableFuture.completedFuture(Optional.of(new WebModel.Leaderboard("nodebuff",
                    server().seasons().getFirst(), 2, List.of(
                    new WebModel.LeaderboardRow(1, BOT.toString(), "KumiteBot", 1612, null, 10, 4, 1),
                    new WebModel.LeaderboardRow(2, RIVAL.toString(), "KumiteRival", 1588, null, 9, 1, 4)))));
        }

        private static WebModel.ClanSummary kumite() {
            return new WebModel.ClanSummary("KMT", "Kumite Bots", "#FFAA00", 1016, 1, 1, 1, 0, 0, 2, 1612,
                    new WebModel.PlayerRef(BOT.toString(), "KumiteBot"), 1_000);
        }

        @Override
        public WebModel.Clans clans() {
            return new WebModel.Clans(List.of(kumite()));
        }

        @Override
        public CompletableFuture<Optional<WebModel.ClanDetail>> clan(String tag) {
            if (!tag.equalsIgnoreCase("KMT")) {
                return CompletableFuture.completedFuture(Optional.empty());
            }
            return CompletableFuture.completedFuture(Optional.of(new WebModel.ClanDetail(kumite(),
                    List.of(new WebModel.ClanMember(BOT.toString(), "KumiteBot", "leader", 1_000)),
                    List.of(new WebModel.ClanWar("01J8Z3K9Q7W5X2V4B6N8M0P1W1", new WebModel.ClanRef("RVL", "Rivals", null), "win",
                            1, 0, "sumo", 61_000, 16, List.of(new WebModel.ClanDuel(MATCH_ID,
                            new WebModel.PlayerRef(BOT.toString(), "KumiteBot"),
                            new WebModel.PlayerRef(RIVAL.toString(), "KumiteRival"), "win")))))));
        }

        private static final String EVENT_ID = "01J8Z3K9Q7W5X2V4B6N8M0P1E1";

        private static WebModel.EventDetail event() {
            WebModel.PlayerRef bot = new WebModel.PlayerRef(BOT.toString(), "KumiteBot");
            WebModel.PlayerRef rival = new WebModel.PlayerRef(RIVAL.toString(), "KumiteRival");
            return new WebModel.EventDetail(new WebModel.EventSummary(EVENT_ID, "tournament", "nodebuff", "KumiteBot",
                    "finished", 2, 1, bot, 1_000L, 61_000L), List.of(bot, rival),
                    List.of(List.of(new WebModel.EventMatch(bot, rival, bot, MATCH_ID, false, false))), List.of(),
                    List.of(), null);
        }

        @Override
        public CompletableFuture<WebModel.Events> events() {
            return CompletableFuture.completedFuture(new WebModel.Events(null, List.of(event().event())));
        }

        @Override
        public CompletableFuture<Optional<WebModel.EventDetail>> event(String id) {
            return CompletableFuture.completedFuture(id.equals(EVENT_ID) ? Optional.of(event()) : Optional.empty());
        }

        @Override
        public WebModel.Live live() {
            return new WebModel.Live(2, 20, List.of(new WebModel.LiveMatch("nodebuff", "1v1", true, 1_000, "0–0", 1,
                    List.of(List.of(new WebModel.LivePlayer(BOT.toString(), "KumiteBot", false)),
                            List.of(new WebModel.LivePlayer(RIVAL.toString(), "KumiteRival", false))))),
                    List.of(new WebModel.LiveQueue("nodebuff", 1, 0, 0)), 5_000);
        }

        @Override
        public Optional<String> skinUrl(UUID player) {
            return Optional.empty();
        }
    }

    private WebServer start(int requestsPerMinute) throws IOException {
        WebSettings settings = new WebSettings(true, "127.0.0.1", 0, "https://stats.example.com", "Test",
                requestsPerMinute, false);
        server = new WebServer(settings, new FakeData(), (message, placeholders) -> message.path(),
                TestLogs.capturing(logs));
        server.start();
        return server;
    }

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop();
        }
    }

    private HttpResponse<byte[]> get(String path) throws Exception {
        return send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + path)).GET());
    }

    private HttpResponse<byte[]> send(HttpRequest.Builder request) throws Exception {
        return http.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private static String text(HttpResponse<byte[]> response) {
        return new String(response.body(), StandardCharsets.UTF_8);
    }

    @Test
    void theApiAnswersWithJsonAndSafeHeaders() throws Exception {
        start(0);

        HttpResponse<byte[]> info = get("/api/server");
        assertThat(info.statusCode()).isEqualTo(200);
        assertThat(info.headers().firstValue("Content-Type")).hasValue("application/json; charset=utf-8");
        assertThat(info.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
        assertThat(info.headers().firstValue("Content-Security-Policy").orElseThrow()).contains("default-src 'self'");
        assertThat(text(info)).contains("\"name\":\"Test <Server>\"").contains("\"currentSeason\":1");

        assertThat(text(get("/api/players/kumitebot"))).contains("\"name\":\"KumiteBot\"").contains("\"dan\":10");
        assertThat(get("/api/players/Nobody").statusCode()).isEqualTo(404);
        assertThat(get("/api/players/%2E%2E%2Fconfig").statusCode()).isEqualTo(404);
        assertThat(text(get("/api/matches/" + MATCH_ID))).contains("\"winnerTeam\":0").contains("\"hits\":12");
        assertThat(get("/api/matches/not-a-match").statusCode()).isEqualTo(404);
        assertThat(text(get("/api/leaderboards/nodebuff?season=1"))).contains("\"position\":2");
        assertThat(get("/api/leaderboards/nodebuff?season=abc").statusCode()).isEqualTo(404);
        assertThat(get("/api/leaderboards/unknown").statusCode()).isEqualTo(404);
        assertThat(text(get("/api/players/KumiteBot"))).contains("\"ratingHistory\":{\"nodebuff\":[{\"at\":1000,\"rating\":1600}");
        assertThat(text(get("/api/versus/KumiteBot/KumiteRival"))).contains("\"firstWins\":3").contains("\"draws\":1");
        assertThat(get("/api/versus/KumiteBot/Nobody").statusCode()).isEqualTo(404);
        assertThat(get("/api/versus/KumiteBot/..").statusCode()).isEqualTo(404);
        assertThat(text(get("/api/live"))).contains("\"online\":2").contains("\"score\":\"0–0\"");
        assertThat(text(get("/api/players/KumiteBot"))).contains("\"clan\":{\"tag\":\"KMT\"");
        assertThat(text(get("/api/clans"))).contains("\"tag\":\"KMT\"").contains("\"strength\":1612")
                .contains("\"color\":\"#FFAA00\"");
        assertThat(text(get("/api/clans/kmt"))).contains("\"role\":\"leader\"").contains("\"opponent\":{\"tag\":\"RVL\"");
        assertThat(get("/api/clans/NOPE").statusCode()).isEqualTo(404);
        assertThat(get("/api/clans/K-T").statusCode()).isEqualTo(404);
        assertThat(text(get("/api/events"))).contains("\"current\":null").contains("\"type\":\"tournament\"");
        assertThat(text(get("/api/events/" + FakeData.EVENT_ID))).contains("\"rounds\":[[{\"first\":{")
                .contains("\"target\":null");
        assertThat(get("/api/events/" + MATCH_ID).statusCode()).isEqualTo(404);
        assertThat(get("/api/events/nope").statusCode()).isEqualTo(404);
    }

    @Test
    void onlyReadingIsAllowed() throws Exception {
        start(0);

        HttpResponse<byte[]> post = send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + "/api/server"))
                .POST(HttpRequest.BodyPublishers.ofString("{}")));
        assertThat(post.statusCode()).isEqualTo(405);
        assertThat(post.headers().firstValue("Allow")).hasValue("GET, HEAD");
        HttpResponse<byte[]> head = send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port() + "/api/server"))
                .method("HEAD", HttpRequest.BodyPublishers.noBody()));
        assertThat(head.statusCode()).isEqualTo(200);
        assertThat(head.body()).isEmpty();
    }

    @Test
    void pagesCarryTheirPreviewTagsAndNothingFromThePath() throws Exception {
        start(0);

        HttpResponse<byte[]> page = get("/player/KumiteBot");
        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(text(page))
                .contains("<title>web.player.title</title>")
                .contains("<meta property=\"og:image\" content=\"https://stats.example.com/og/player/KumiteBot.png\" />")
                .contains("<meta property=\"og:url\" content=\"https://stats.example.com/player/KumiteBot\" />")
                .contains("<meta property=\"og:site_name\" content=\"Test &lt;Server&gt;\" />")
                .contains("<meta name=\"twitter:card\" content=\"summary_large_image\" />")
                .contains("<div id=\"root\"></div>");
        assertThat(text(get("/match/" + MATCH_ID))).contains("/og/match/" + MATCH_ID + ".png");
        assertThat(text(get("/leaderboard/nodebuff"))).contains("/og/leaderboard/nodebuff.png");
        assertThat(text(get("/"))).contains("<title>web.home.title</title>");
        assertThat(text(get("/live"))).contains("<title>web.live.title</title>");
        assertThat(text(get("/vs/KumiteBot/KumiteRival"))).contains("<title>web.versus.title</title>")
                .contains("/og/vs/KumiteBot/KumiteRival.png");
        assertThat(get("/vs/KumiteBot/Nobody").statusCode()).isEqualTo(404);
        assertThat(text(get("/clans"))).contains("<title>web.clans.title</title>");
        assertThat(text(get("/clan/KMT"))).contains("<title>web.clan.title</title>").contains("/og/clan/KMT.png");
        assertThat(get("/clan/NOPE").statusCode()).isEqualTo(404);
        assertThat(text(get("/events"))).contains("<title>web.events.title</title>");
        assertThat(text(get("/event/" + FakeData.EVENT_ID))).contains("<title>web.event.title</title>")
                .contains("web.event.description");
        assertThat(get("/event/" + MATCH_ID).statusCode()).isEqualTo(404);

        HttpResponse<byte[]> unknown = get("/player/%3Cscript%3Ealert(1)%3C%2Fscript%3E");
        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(text(unknown)).contains("web.not-found.title").doesNotContain("alert").doesNotContain("%3Cscript");
        assertThat(get("/match/" + MATCH_ID.replace('R', 'S')).statusCode()).isEqualTo(404);
    }

    @Test
    void filesOnlyComeFromTheWebBuild() throws Exception {
        start(0);

        HttpResponse<byte[]> traversal = get("/assets/../../plugin.yml");
        assertThat(traversal.statusCode()).isEqualTo(404);
        assertThat(text(traversal)).doesNotContain("gg.kumite.paper.KumitePlugin");
        assertThat(get("/plugin.yml").statusCode()).isEqualTo(404);
        assertThat(get("/config.yml").statusCode()).isEqualTo(404);

        // The script of the build, compressed for browsers that can unpack it, cached for a year.
        Matcher script = Pattern.compile("src=\"(/assets/[^\"]+\\.js)\"").matcher(text(get("/")));
        assertThat(script.find()).isTrue();
        HttpResponse<byte[]> asset = send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.port()
                + script.group(1))).header("Accept-Encoding", "gzip").GET());
        assertThat(asset.statusCode()).isEqualTo(200);
        assertThat(asset.headers().firstValue("Content-Encoding")).hasValue("gzip");
        assertThat(asset.headers().firstValue("Cache-Control").orElseThrow()).contains("immutable");
        byte[] plain = new GZIPInputStream(new ByteArrayInputStream(asset.body())).readAllBytes();
        assertThat(plain.length).isGreaterThan(asset.body().length);
        assertThat(get("/favicon.svg").statusCode()).isEqualTo(200);
    }

    @Test
    void facesAndPreviewImagesArePngs() throws Exception {
        start(0);

        HttpResponse<byte[]> face = get("/avatar/" + BOT + ".png");
        assertThat(face.statusCode()).isEqualTo(200);
        assertThat(face.headers().firstValue("Content-Type")).hasValue("image/png");
        BufferedImage faceImage = ImageIO.read(new ByteArrayInputStream(face.body()));
        assertThat(faceImage.getWidth()).isEqualTo(Avatars.SIZE);
        assertThat(get("/avatar/nope.png").statusCode()).isEqualTo(404);

        HttpResponse<byte[]> card = get("/card/KumiteBot.png");
        assertThat(card.statusCode()).isEqualTo(200);
        BufferedImage cardImage = ImageIO.read(new ByteArrayInputStream(card.body()));
        assertThat(cardImage.getWidth()).isEqualTo(OgImages.CARD_WIDTH);
        assertThat(cardImage.getHeight()).isEqualTo(OgImages.CARD_HEIGHT);
        assertThat(get("/card/Nobody.png").statusCode()).isEqualTo(404);

        for (String path : List.of("/og/server.png", "/og/player/KumiteBot.png", "/og/match/" + MATCH_ID + ".png",
                "/og/leaderboard/nodebuff.png", "/og/vs/KumiteBot/KumiteRival.png", "/og/clan/KMT.png")) {
            HttpResponse<byte[]> image = get(path);
            assertThat(image.statusCode()).as(path).isEqualTo(200);
            BufferedImage preview = ImageIO.read(new ByteArrayInputStream(image.body()));
            assertThat(preview.getWidth()).as(path).isEqualTo(OgImages.WIDTH);
            assertThat(preview.getHeight()).as(path).isEqualTo(OgImages.HEIGHT);
        }
        assertThat(logs).noneMatch(line -> line.contains("without text"));
    }

    @Test
    void tooManyRequestsGetA429() throws Exception {
        start(3);

        for (int i = 0; i < 3; i++) {
            assertThat(get("/api/server").statusCode()).isEqualTo(200);
        }
        HttpResponse<byte[]> limited = get("/api/server");
        assertThat(limited.statusCode()).isEqualTo(429);
        assertThat(limited.headers().firstValue("Retry-After")).hasValue("20");
        // Files of the page itself don't count.
        assertThat(get("/favicon.svg").statusCode()).isEqualTo(200);
    }
}
