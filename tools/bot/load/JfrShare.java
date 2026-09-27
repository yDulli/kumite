import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordedStackTrace;
import jdk.jfr.consumer.RecordingFile;

/**
 * Reads a Java Flight Recorder file of the load test and prints how much of the server's main thread Kumite used.
 *
 * <p>Usage: {@code java JfrShare.java <file.jfr> [from to]} (epoch milliseconds, default: the whole recording).
 * Counts the execution samples of "Server thread" in that time: all of
 * them, the ones with a Kumite frame ({@code gg.kumite.*}) on the stack, the Kumite entry points (outermost Kumite
 * frame, e.g. a listener or a timer) and the hottest methods overall (top frame).
 */
public final class JfrShare {

    private static final String MAIN_THREAD = "Server thread";
    private static final String KUMITE = "gg.kumite.";
    /** Sampling period of the "profile" settings for Java code. */
    private static final double SAMPLE_MS = 10;

    public static void main(String[] args) throws Exception {
        Path file = Path.of(args[0]);
        long from = args.length > 2 ? Long.parseLong(args[1]) : Long.MIN_VALUE;
        long to = args.length > 2 ? Long.parseLong(args[2]) : Long.MAX_VALUE;
        long first = Long.MAX_VALUE;
        long last = Long.MIN_VALUE;
        int total = 0;
        int kumite = 0;
        Map<String, Integer> entries = new HashMap<>();
        Map<String, Integer> leaves = new HashMap<>();
        Map<String, Integer> kumiteLeaves = new HashMap<>();
        int collections = 0;
        double pauseMillis = 0;
        double longestPause = 0;
        for (RecordedEvent event : RecordingFile.readAllEvents(file)) {
            long at = event.getStartTime().toEpochMilli();
            if (at < from || at > to) {
                continue;
            }
            if (event.getEventType().getName().equals("jdk.GarbageCollection")) {
                collections++;
                pauseMillis += event.getDuration("sumOfPauses").toNanos() / 1e6;
                longestPause = Math.max(longestPause, event.getDuration("longestPause").toNanos() / 1e6);
                continue;
            }
            if (!event.getEventType().getName().equals("jdk.ExecutionSample")) {
                continue;
            }
            first = Math.min(first, at);
            last = Math.max(last, at);
            if (event.getThread("sampledThread") == null
                    || !MAIN_THREAD.equals(event.getThread("sampledThread").getJavaName())) {
                continue;
            }
            RecordedStackTrace stack = event.getStackTrace();
            if (stack == null || stack.getFrames().isEmpty()) {
                continue;
            }
            total++;
            List<RecordedFrame> frames = stack.getFrames();
            leaves.merge(name(frames.getFirst()), 1, Integer::sum);
            String outermost = null;
            String innermost = null;
            for (RecordedFrame frame : frames) {
                String type = frame.getMethod().getType().getName();
                // Lambdas are hidden classes ("…$$Lambda.0x…"): the frame above them names the real method.
                if (type.startsWith(KUMITE) && !type.contains("$$Lambda")) {
                    if (innermost == null) {
                        innermost = name(frame);
                    }
                    outermost = name(frame);
                }
            }
            if (outermost != null) {
                kumite++;
                entries.merge(outermost, 1, Integer::sum);
                kumiteLeaves.merge(innermost, 1, Integer::sum);
            }
        }
        double seconds = total == 0 ? 1 : Math.max(1, (last - first) / 1000.0);
        double ticks = seconds * 20;
        System.out.printf(Locale.ROOT, "Window: %.0f s%n", seconds);
        System.out.printf(Locale.ROOT, "Main thread samples: %d (≈ %.1f ms busy per tick)%n", total, total * SAMPLE_MS / ticks);
        System.out.printf(Locale.ROOT, "With Kumite on the stack: %d = %.1f %% of the busy main thread (≈ %.2f ms per tick)%n",
                kumite, total == 0 ? 0 : 100.0 * kumite / total, kumite * SAMPLE_MS / ticks);
        System.out.printf(Locale.ROOT, "Garbage collections: %d, pauses %.0f ms in total, longest %.1f ms%n",
                collections, pauseMillis, longestPause);
        print("Kumite entry points (outermost Kumite frame)", entries, total);
        print("Kumite methods (innermost Kumite frame)", kumiteLeaves, total);
        print("Hottest methods on the main thread (top frame)", leaves, total);
    }

    private static String name(RecordedFrame frame) {
        String type = frame.getMethod().getType().getName();
        return type.substring(type.lastIndexOf('.') + 1) + "#" + frame.getMethod().getName();
    }

    private static void print(String title, Map<String, Integer> counts, int total) {
        System.out.println(title + ":");
        counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(12)
                .forEach(entry -> System.out.printf(Locale.ROOT, "  %5.1f %%  %s%n",
                        100.0 * entry.getValue() / Math.max(1, total), entry.getKey()));
    }
}
