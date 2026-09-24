package gg.kumite.paper.storage;

/**
 * A ranked season.
 *
 * @param id       database id (1, 2, …)
 * @param name     display name, e.g. "Season 1"
 * @param startsAt epoch millis
 * @param endsAt   epoch millis, or {@code null} while running
 * @param active   whether ranked games count for this season
 */
public record Season(int id, String name, long startsAt, Long endsAt, boolean active) {
}
