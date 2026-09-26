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

    /**
     * The best players of a kit.
     *
     * @param season a season id, or empty for the current season
     */
    CompletableFuture<Optional<WebModel.Leaderboard>> leaderboard(String kit, OptionalInt season);

    /** The skin texture URL of a player, if one can be found (Mojang); for the avatar. */
    Optional<String> skinUrl(UUID player);
}
