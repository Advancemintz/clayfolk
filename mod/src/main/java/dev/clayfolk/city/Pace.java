package dev.clayfolk.city;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** How much of the game's own time the clay people use, and what the slowest ticks were spent on. */
public final class Pace {
    private static final int KEPT = 6000;
    /** A part this long is worth a line in the log. */
    private static final long LONG = 5_000_000;
    private static final List<GarbageCollectorMXBean> CLEANERS = ManagementFactory.getGarbageCollectorMXBeans();

    private final long[] recent = new long[KEPT];
    private long ticks, spent, slowest, began, lapped, longest;
    private String longestPart = "", worstPart = "nothing yet";
    private long worstLongest, cleaned, idle;
    private final StringBuilder parts = new StringBuilder();

    void begin() {
        began = lapped = System.nanoTime();
        longest = 0;
        idle = 0;
        cleaned = cleaning();
        parts.setLength(0);
    }

    /** The time since the last call went on {@code part}. */
    void lap(String part) {
        long now = System.nanoTime(), took = now - lapped;
        lapped = now;
        if (took > LONG) {
            // Java stops everything now and then to clean up memory, and whatever is going on then is not to blame.
            long all = cleaning(), pause = Math.min(took, all - cleaned);
            cleaned = all;
            if (pause > LONG) parts.append(" cleaning up memory ").append(pause / 1_000_000).append(" ms;");
            idle += pause;
            took -= pause;
        }
        if (took > LONG) parts.append(' ').append(part).append(' ').append(took / 1_000_000).append(" ms;");
        if (took <= longest) return;
        longest = took;
        longestPart = part;
    }

    /** Nanoseconds spent on that since the game was started. */
    private static long cleaning() {
        long ms = 0;
        for (GarbageCollectorMXBean c : CLEANERS) ms += Math.max(0, c.getCollectionTime());
        return ms * 1_000_000;
    }

    void end() {
        long took = System.nanoTime() - began;
        recent[(int) (ticks++ % KEPT)] = took;
        spent += took;
        took -= idle;
        if (took <= slowest) return;
        slowest = took;
        worstPart = longestPart;
        worstLongest = longest;
    }

    public void clear() {
        ticks = spent = slowest = worstLongest = 0;
        worstPart = "nothing yet";
    }

    /** Milliseconds a tick on average. */
    public double mean() {
        return ticks == 0 ? 0 : spent / 1e6 / ticks;
    }

    /** Milliseconds in the latest tick. */
    public double last() {
        return ticks == 0 ? 0 : recent[(int) ((ticks - 1) % KEPT)] / 1e6;
    }

    /** What in the latest tick took over 5 ms. */
    String parts() {
        return parts.toString();
    }

    /** Milliseconds in the slowest tick, apart from cleaning up memory. */
    public double slowest() {
        return slowest / 1e6;
    }

    /** The largest single part of the slowest tick. */
    public String blame() {
        return String.format(Locale.ROOT, "%s, %.1f ms", worstPart, worstLongest / 1e6);
    }

    /** Milliseconds that a share of the last few minutes' ticks stayed under, such as 0.99. */
    public double under(double share) {
        int n = (int) Math.min(ticks, KEPT);
        if (n == 0) return 0;
        long[] sorted = Arrays.copyOf(recent, n);
        Arrays.sort(sorted);
        return sorted[Math.min(n - 1, (int) (n * share))] / 1e6;
    }
}
