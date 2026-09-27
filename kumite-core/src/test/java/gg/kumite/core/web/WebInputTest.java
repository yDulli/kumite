package gg.kumite.core.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class WebInputTest {

    @Test
    void playerNamesAndUuids() {
        assertThat(WebInput.isPlayer("KumiteBot")).isTrue();
        assertThat(WebInput.isPlayer("a_b_1")).isTrue();
        assertThat(WebInput.isPlayer("20b7cb73-38d4-4a7a-a97b-c63b8854a227")).isTrue();
        assertThat(WebInput.isPlayer("20b7cb7338d44a7aa97bc63b8854a227")).isTrue();
        assertThat(WebInput.isPlayer("ThisNameIsWayTooLong")).isFalse();
        assertThat(WebInput.isPlayer("../etc")).isFalse();
        assertThat(WebInput.isPlayer("Bob'; DROP")).isFalse();
        assertThat(WebInput.isPlayer("")).isFalse();
        assertThat(WebInput.uuid("20b7cb7338d44a7aa97bc63b8854a227"))
                .contains(UUID.fromString("20b7cb73-38d4-4a7a-a97b-c63b8854a227"));
        assertThat(WebInput.uuid("KumiteBot")).isEmpty();
    }

    @Test
    void matchIdsKitsAndNumbers() {
        assertThat(WebInput.isMatchId("01J8Z3K9Q7W5X2V4B6N8M0P1R3")).isTrue();
        assertThat(WebInput.isMatchId("01j8z3k9q7w5x2v4b6n8m0p1r3")).isFalse();
        assertThat(WebInput.isMatchId("01J8Z3K9Q7W5X2V4B6N8M0P1RU")).isFalse();
        assertThat(WebInput.isKit("nodebuff")).isTrue();
        assertThat(WebInput.isKit("NoDebuff")).isFalse();
        assertThat(WebInput.isClanTag("KMT")).isTrue();
        assertThat(WebInput.isClanTag("k1")).isTrue();
        assertThat(WebInput.isClanTag("K")).isFalse();
        assertThat(WebInput.isClanTag("TOOLONG")).isFalse();
        assertThat(WebInput.isClanTag("K-T")).isFalse();
        assertThat(WebInput.isClanTag("../x")).isFalse();
        assertThat(WebInput.number("12")).hasValue(12);
        assertThat(WebInput.number("-1")).isEmpty();
        assertThat(WebInput.number("99999999999")).isEmpty();
    }

    @Test
    void onlyFilesOfTheWebBuild() {
        assertThat(WebInput.isStaticFile("/assets/index-CAlnyIeS.js")).isTrue();
        assertThat(WebInput.isStaticFile("/favicon.svg")).isTrue();
        assertThat(WebInput.isStaticFile("/assets/../../plugin.yml")).isFalse();
        assertThat(WebInput.isStaticFile("/assets/..")).isFalse();
        assertThat(WebInput.isStaticFile("/assets/")).isFalse();
        assertThat(WebInput.isStaticFile("/plugin.yml")).isFalse();
        assertThat(WebInput.isStaticFile("/config.yml")).isFalse();
        assertThat(WebInput.isStaticFile("/assets/a%2F..%2Fb.js")).isFalse();
        assertThat(WebInput.isStaticFile("/..\\plugin.yml")).isFalse();
    }

    @Test
    void theRateLimiterAllowsABurstAndRefillsOverAMinute() {
        AtomicLong clock = new AtomicLong();
        RateLimiter limiter = new RateLimiter(3, clock::get);

        assertThat(limiter.tryAcquire("a")).isTrue();
        assertThat(limiter.tryAcquire("a")).isTrue();
        assertThat(limiter.tryAcquire("a")).isTrue();
        assertThat(limiter.tryAcquire("a")).isFalse();
        assertThat(limiter.retryAfterSeconds("a")).isEqualTo(20);
        // Another client has its own budget.
        assertThat(limiter.tryAcquire("b")).isTrue();

        clock.addAndGet(20_000_000_000L);
        assertThat(limiter.tryAcquire("a")).isTrue();
        assertThat(limiter.tryAcquire("a")).isFalse();
        // Never more than the burst, however long the client was away.
        clock.addAndGet(3_600_000_000_000L);
        for (int i = 0; i < 3; i++) {
            assertThat(limiter.tryAcquire("a")).isTrue();
        }
        assertThat(limiter.tryAcquire("a")).isFalse();
        assertThat(limiter.tracked()).isEqualTo(2);
    }

    @Test
    void zeroMeansNoLimit() {
        RateLimiter limiter = new RateLimiter(0);
        for (int i = 0; i < 1_000; i++) {
            assertThat(limiter.tryAcquire("a")).isTrue();
        }
    }
}
