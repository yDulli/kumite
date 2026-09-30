package gg.kumite.paper.web;

import static gg.kumite.paper.message.MessageService.placeholder;

import gg.kumite.core.match.MatchMode;
import gg.kumite.paper.message.Message;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Title, description and preview image of each page, written into the page's {@code <head>} by the server: link
 * previews (Discord, messengers) and search engines read them without running the page's script.
 */
final class PageMeta {

    /**
     * @param image  path of the preview image
     * @param path   path of the page itself
     * @param status HTTP status of the page (404 for unknown players or matches)
     */
    record Meta(String title, String description, String image, String path, int status) {
    }

    private final WebTexts texts;

    PageMeta(WebTexts texts) {
        this.texts = texts;
    }

    Meta home(WebModel.ServerInfo server) {
        return new Meta(texts.get(Message.WEB_HOME_TITLE, placeholder("server", server.name())),
                texts.get(Message.WEB_HOME_DESCRIPTION, placeholder("server", server.name())), "/og/server.png", "/", 200);
    }

    Meta live(WebModel.ServerInfo server, WebModel.Live live) {
        return new Meta(texts.get(Message.WEB_LIVE_TITLE, placeholder("server", server.name())),
                texts.get(Message.WEB_LIVE_DESCRIPTION, placeholder("matches", live.matches().size()),
                        placeholder("online", live.online())), "/og/server.png", "/live", 200);
    }

    Meta versus(WebModel.ServerInfo server, WebModel.Versus versus) {
        String first = versus.first().name();
        String second = versus.second().name();
        return new Meta(texts.get(Message.WEB_VERSUS_TITLE, placeholder("first", first), placeholder("second", second),
                placeholder("server", server.name())),
                texts.get(Message.WEB_VERSUS_DESCRIPTION, placeholder("first", first), placeholder("second", second),
                        placeholder("firstwins", versus.firstWins()), placeholder("secondwins", versus.secondWins()),
                        placeholder("draws", versus.draws())),
                "/og/vs/" + first + "/" + second + ".png", "/vs/" + first + "/" + second, 200);
    }

    Meta clans(WebModel.ServerInfo server, WebModel.Clans clans) {
        String leader = clans.clans().isEmpty() ? "–" : clans.clans().getFirst().name();
        return new Meta(texts.get(Message.WEB_CLANS_TITLE, placeholder("server", server.name())),
                texts.get(Message.WEB_CLANS_DESCRIPTION, placeholder("clans", clans.clans().size()),
                        placeholder("leader", leader)), "/og/server.png", "/clans", 200);
    }

    Meta events(WebModel.ServerInfo server) {
        return new Meta(texts.get(Message.WEB_EVENTS_TITLE, placeholder("server", server.name())),
                texts.get(Message.WEB_EVENTS_DESCRIPTION, placeholder("server", server.name())), "/og/server.png",
                "/events", 200);
    }

    Meta event(WebModel.ServerInfo server, WebModel.EventDetail detail) {
        WebModel.EventSummary event = detail.event();
        String type = eventType(event.type());
        String description = event.winner() != null
                ? texts.get(Message.WEB_EVENT_DESCRIPTION, placeholder("type", type),
                        placeholder("players", event.players()), placeholder("winner", event.winner().name()))
                : texts.get(Message.WEB_EVENT_RUNNING, placeholder("type", type), placeholder("players", event.players()));
        return new Meta(texts.get(Message.WEB_EVENT_TITLE, placeholder("type", type),
                placeholder("kit", kitName(server, event.kit())), placeholder("server", server.name())),
                description, "/og/server.png", "/event/" + event.id(), 200);
    }

    String eventType(String id) {
        return texts.get(switch (id) {
            case "sumo" -> Message.WEB_EVENT_TYPE_SUMO;
            case "koth" -> Message.WEB_EVENT_TYPE_KOTH;
            default -> Message.WEB_EVENT_TYPE_TOURNAMENT;
        });
    }

    Meta clan(WebModel.ServerInfo server, WebModel.ClanDetail detail) {
        WebModel.ClanSummary clan = detail.clan();
        return new Meta(texts.get(Message.WEB_CLAN_TITLE, placeholder("tag", clan.tag()), placeholder("name", clan.name()),
                placeholder("server", server.name())),
                texts.get(Message.WEB_CLAN_DESCRIPTION, placeholder("tag", clan.tag()), placeholder("name", clan.name()),
                        placeholder("rating", clan.rating()), placeholder("rank", clan.rank()),
                        placeholder("members", clan.members()), placeholder("wins", clan.wins()),
                        placeholder("losses", clan.losses()), placeholder("draws", clan.draws())),
                "/og/clan/" + clan.tag() + ".png", "/clan/" + clan.tag(), 200);
    }

    Meta notFound(WebModel.ServerInfo server, String path) {
        return new Meta(texts.get(Message.WEB_NOT_FOUND_TITLE, placeholder("server", server.name())),
                texts.get(Message.WEB_HOME_DESCRIPTION, placeholder("server", server.name())), "/og/server.png", path, 404);
    }

    Meta player(WebModel.ServerInfo server, WebModel.PlayerProfile profile) {
        String best = profile.kits().stream()
                .filter(kit -> kit.rating() != null && kit.rating().placed() && kit.rating().belt() != null)
                .max(Comparator.comparingInt(kit -> kit.rating().rating()))
                .map(kit -> texts.get(Message.WEB_PLAYER_BEST, placeholder("belt", kit.rating().belt().name()),
                        placeholder("rating", kit.rating().rating()), placeholder("kit", kitName(server, kit.kit()))))
                .orElseGet(() -> texts.get(Message.WEB_PLAYER_UNRANKED));
        return new Meta(texts.get(Message.WEB_PLAYER_TITLE, placeholder("player", profile.name()),
                placeholder("server", server.name())),
                texts.get(Message.WEB_PLAYER_DESCRIPTION, placeholder("player", profile.name()),
                        placeholder("matches", profile.total().matches()), placeholder("wins", profile.total().wins()),
                        placeholder("winrate", profile.total().winRate()), placeholder("best", best)),
                "/og/player/" + profile.name() + ".png", "/player/" + profile.name(), 200);
    }

    Meta match(WebModel.ServerInfo server, WebModel.Match match) {
        String players = match.teams().stream()
                .map(team -> team.stream().map(WebModel.MatchPlayer::name).collect(Collectors.joining(", ")))
                .collect(Collectors.joining(" vs "));
        String result;
        if (match.winnerTeam() != null) {
            String winners = match.teams().stream().flatMap(List::stream).filter(WebModel.MatchPlayer::winner)
                    .map(WebModel.MatchPlayer::name).collect(Collectors.joining(", "));
            result = texts.get(Message.WEB_MATCH_WON, placeholder("winner", winners));
        } else {
            result = texts.get("aborted".equals(match.endReason()) ? Message.WEB_MATCH_CANCELLED : Message.WEB_MATCH_DRAW);
        }
        String kit = kitName(server, match.kit());
        return new Meta(texts.get(Message.WEB_MATCH_TITLE, placeholder("kit", kit), placeholder("players", players),
                placeholder("server", server.name())),
                texts.get(Message.WEB_MATCH_DESCRIPTION, placeholder("result", result),
                        placeholder("mode", mode(match.mode())), placeholder("duration", OgImages.duration(match.durationMs())),
                        placeholder("arena", match.arena())),
                "/og/match/" + match.id() + ".png", "/match/" + match.id(), 200);
    }

    Meta leaderboard(WebModel.ServerInfo server, WebModel.Leaderboard board) {
        String kit = kitName(server, board.kit());
        String leader = board.entries().isEmpty() ? "-" : board.entries().getFirst().name();
        return new Meta(texts.get(Message.WEB_LEADERBOARD_TITLE, placeholder("kit", kit), placeholder("server", server.name())),
                texts.get(Message.WEB_LEADERBOARD_DESCRIPTION, placeholder("kit", kit),
                        placeholder("season", board.season().name()), placeholder("leader", leader)),
                "/og/leaderboard/" + board.kit() + ".png", "/leaderboard/" + board.kit(), 200);
    }

    /** The name of a match mode in the server's language. */
    String mode(String id) {
        return texts.get(switch (MatchMode.byId(id).orElse(MatchMode.SOLO)) {
            case SOLO -> Message.WEB_MODE_SOLO;
            case DUO -> Message.WEB_MODE_DUO;
            case PARTY -> Message.WEB_MODE_PARTY;
            case SPLIT -> Message.WEB_MODE_SPLIT;
            case FFA -> Message.WEB_MODE_FFA;
            case BOT -> Message.WEB_MODE_BOT;
        });
    }

    private static String kitName(WebModel.ServerInfo server, String kit) {
        return server.kit(kit).map(WebModel.KitInfo::name).orElse(kit);
    }

    /** The tags for the page's {@code <head>}, with absolute URLs. */
    static String head(Meta meta, WebModel.ServerInfo server, String baseUrl) {
        String image = baseUrl + meta.image();
        String url = baseUrl + meta.path();
        return String.join("\n    ",
                "<title>" + html(meta.title()) + "</title>",
                "<meta name=\"description\" content=\"" + html(meta.description()) + "\" />",
                "<meta property=\"og:type\" content=\"website\" />",
                "<meta property=\"og:site_name\" content=\"" + html(server.name()) + "\" />",
                "<meta property=\"og:title\" content=\"" + html(meta.title()) + "\" />",
                "<meta property=\"og:description\" content=\"" + html(meta.description()) + "\" />",
                "<meta property=\"og:url\" content=\"" + html(url) + "\" />",
                "<meta property=\"og:image\" content=\"" + html(image) + "\" />",
                "<meta property=\"og:image:width\" content=\"" + OgImages.WIDTH + "\" />",
                "<meta property=\"og:image:height\" content=\"" + OgImages.HEIGHT + "\" />",
                "<meta name=\"twitter:card\" content=\"summary_large_image\" />",
                "<meta name=\"twitter:image\" content=\"" + html(image) + "\" />",
                // Discord colors the side of the embed with it.
                "<meta name=\"theme-color\" content=\"#E5484D\" />");
    }

    /** Escapes text for HTML content and attribute values. */
    static String html(String text) {
        StringBuilder out = new StringBuilder(text.length() + 16);
        for (char c : text.toCharArray()) {
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }
}
