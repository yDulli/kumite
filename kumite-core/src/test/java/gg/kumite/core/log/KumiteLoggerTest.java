package gg.kumite.core.log;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class KumiteLoggerTest {

    private final List<String> records = new ArrayList<>();
    private KumiteLogger log;

    @BeforeEach
    void setUp() {
        Logger jul = Logger.getAnonymousLogger();
        jul.setUseParentHandlers(false);
        jul.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                records.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        log = new KumiteLogger(jul);
    }

    @Test
    void debugIsOffByDefaultAndDoesNotEvaluateTheMessage() {
        log.debug(DebugCategory.STORAGE, () -> {
            throw new AssertionError("must not be evaluated");
        });

        assertThat(records).isEmpty();
    }

    @Test
    void logsOnlyEnabledCategoriesWithPrefix() {
        log.setDebugCategories(EnumSet.of(DebugCategory.STORAGE));

        log.debug(DebugCategory.STORAGE, () -> "pool ready");
        log.debug(DebugCategory.CONFIG, () -> "ignored");

        assertThat(records).containsExactly("[debug/storage] pool ready");
    }

    @Test
    void enabledCategoriesAreAnImmutableSnapshot() {
        Set<DebugCategory> input = EnumSet.of(DebugCategory.CONFIG);
        log.setDebugCategories(input);
        input.add(DebugCategory.STORAGE);

        assertThat(log.debugCategories()).containsExactly(DebugCategory.CONFIG);
    }

    @Test
    void categoriesAreFoundByIdIgnoringCase() {
        assertThat(DebugCategory.byId("Storage")).contains(DebugCategory.STORAGE);
        assertThat(DebugCategory.byId("nope")).isEmpty();
    }
}
