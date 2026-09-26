package gg.kumite.core.duel;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Open duel requests. A player has at most one open request to each other player; sending again replaces it.
 * Requests expire at a given time. Not thread-safe: used on the main thread.
 */
public final class DuelRequests {

    /**
     * One request.
     *
     * @param sender    who challenged
     * @param target    who was challenged
     * @param kit       kit id
     * @param expiresAt epoch millis after which it can no longer be accepted
     * @param party     a challenge between two party leaders (their whole parties fight)
     */
    public record Request(UUID sender, UUID target, String kit, long expiresAt, boolean party) {
    }

    private record Key(UUID sender, UUID target) {
    }

    private final Map<Key, Request> requests = new LinkedHashMap<>();

    /** Opens (or replaces) the request from {@code sender} to {@code target}, open until {@code expiresAt}. */
    public Request send(UUID sender, UUID target, String kit, long expiresAt) {
        return send(sender, target, kit, expiresAt, false);
    }

    /** Opens (or replaces) a request; {@code party} makes it a challenge between two parties. */
    public Request send(UUID sender, UUID target, String kit, long expiresAt, boolean party) {
        if (sender.equals(target)) {
            throw new IllegalArgumentException("A player can't challenge themselves");
        }
        Request request = new Request(sender, target, Objects.requireNonNull(kit), expiresAt, party);
        requests.put(new Key(sender, target), request);
        return request;
    }

    /** The open request from {@code sender} to {@code target}, if it has not expired. */
    public Optional<Request> find(UUID sender, UUID target, long now) {
        Request request = requests.get(new Key(sender, target));
        return request == null || request.expiresAt() <= now ? Optional.empty() : Optional.of(request);
    }

    /** Removes and returns the open request from {@code sender} to {@code target} (accept or deny). */
    public Optional<Request> take(UUID sender, UUID target, long now) {
        Request request = requests.remove(new Key(sender, target));
        return request == null || request.expiresAt() <= now ? Optional.empty() : Optional.of(request);
    }

    /** Removes and returns every expired request. */
    public List<Request> expire(long now) {
        List<Request> expired = new ArrayList<>();
        for (Iterator<Request> it = requests.values().iterator(); it.hasNext(); ) {
            Request request = it.next();
            if (request.expiresAt() <= now) {
                expired.add(request);
                it.remove();
            }
        }
        return expired;
    }

    /** Removes every request sent by or to the player (they left the server or started a match). */
    public void removeAll(UUID player) {
        requests.keySet().removeIf(key -> key.sender().equals(player) || key.target().equals(player));
    }

    /** Senders of open requests to the player, oldest first. */
    public List<UUID> sendersTo(UUID target, long now) {
        List<UUID> senders = new ArrayList<>();
        for (Request request : requests.values()) {
            if (request.target().equals(target) && request.expiresAt() > now) {
                senders.add(request.sender());
            }
        }
        return senders;
    }

    public int size() {
        return requests.size();
    }
}
