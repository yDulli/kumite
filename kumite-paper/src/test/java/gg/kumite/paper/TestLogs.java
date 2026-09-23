package gg.kumite.paper;

import gg.kumite.core.log.KumiteLogger;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * Loggers for tests.
 */
public final class TestLogs {

    private TestLogs() {
    }

    /** A logger that records "LEVEL: message" lines into {@code out} and prints nothing. */
    public static KumiteLogger capturing(List<String> out) {
        Logger jul = Logger.getAnonymousLogger();
        jul.setUseParentHandlers(false);
        jul.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                out.add(record.getLevel().getName() + ": " + record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return new KumiteLogger(jul);
    }
}
