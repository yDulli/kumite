package gg.kumite.paper.web;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Where the web pages get their data from. Called from the web server's own threads, never the main thread; every
 * implementation must be thread-safe.
 */
public interface WebData {

    /** Server name, kits, seasons and belts. */
    WebModel.ServerInfo server();

    /** A player by name (any case) or UUID. */
    CompletableFuture<Optional<WebModel.PlayerProfile>> player(String nameOrUuid);

    CompletableFuture<Optional<WebModel.Match>> match(String id);

    /** Two players against each other (names or UUIDs); empty if one is unknown or both are the same. */
    CompletableFuture<Optional<WebModel.Versus>> versus(String first, String second);

    /**
     * The best players of a kit.
     *
     * @param season a season id, or empty for the current season
     */
    CompletableFuture<Optional<WebModel.Leaderboard>> leaderboard(String kit, OptionalInt season);

    /** Every clan, best first. */
    WebModel.Clans clans();

    /** A clan by tag (any case) with its members and latest wars. */
    CompletableFuture<Optional<WebModel.ClanDetail>> clan(String tag);

    /** The running event (if any) and the latest finished ones. */
    CompletableFuture<WebModel.Events> events();

    /** An event by id: the running one or a finished one. */
    CompletableFuture<Optional<WebModel.EventDetail>> event(String id);

    /** What is happening right now (a snapshot of at most a second ago). */
    WebModel.Live live();

    /** The skin texture URL of a player, if one can be found (Mojang); for the avatar. */
    Optional<String> skinUrl(UUID player);
}
