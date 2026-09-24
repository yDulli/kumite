package gg.kumite.core.duel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class DuelRequestsTest {

    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();
    private static final UUID C = UUID.randomUUID();

    private final DuelRequests requests = new DuelRequests();

    @Test
    void acceptsOpenRequestOnce() {
        requests.send(A, B, "nodebuff", 60_000);

        assertThat(requests.find(A, B, 1_000)).isPresent();
        assertThat(requests.take(A, B, 1_000)).get().extracting(DuelRequests.Request::kit).isEqualTo("nodebuff");
        assertThat(requests.take(A, B, 1_000)).isEmpty();
    }

    @Test
    void requestsAreDirected() {
        requests.send(A, B, "sumo", 60_000);

        assertThat(requests.find(B, A, 0)).isEmpty();
        assertThat(requests.sendersTo(B, 0)).containsExactly(A);
        assertThat(requests.sendersTo(A, 0)).isEmpty();
    }

    @Test
    void sendingAgainReplacesKitAndExpiry() {
        requests.send(A, B, "sumo", 60_000);
        requests.send(A, B, "gapple", 90_000);

        assertThat(requests.size()).isEqualTo(1);
        assertThat(requests.find(A, B, 70_000)).get().extracting(DuelRequests.Request::kit).isEqualTo("gapple");
    }

    @Test
    void expiredRequestsCanNotBeAcceptedAndAreReported() {
        requests.send(A, B, "sumo", 60_000);
        requests.send(C, B, "sumo", 90_000);

        assertThat(requests.find(A, B, 60_000)).isEmpty();
        assertThat(requests.expire(60_000)).extracting(DuelRequests.Request::sender).containsExactly(A);
        assertThat(requests.sendersTo(B, 60_000)).containsExactly(C);
        assertThat(requests.expire(60_000)).isEmpty();
    }

    @Test
    void removeAllDropsBothDirections() {
        requests.send(A, B, "sumo", 60_000);
        requests.send(B, C, "sumo", 60_000);
        requests.send(C, A, "sumo", 60_000);

        requests.removeAll(A);

        assertThat(requests.size()).isEqualTo(1);
        assertThat(requests.find(B, C, 0)).isPresent();
    }

    @Test
    void rejectsSelfChallenge() {
        assertThatThrownBy(() -> requests.send(A, A, "sumo", 60_000)).isInstanceOf(IllegalArgumentException.class);
    }
}
