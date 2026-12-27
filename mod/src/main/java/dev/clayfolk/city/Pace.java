package dev.clayfolk.city;

import java.util.Arrays;
import java.util.Locale;

/** How much of the game's own time the clay people use, and what the slowest ticks were spent on. */
public final class Pace {
    private static final int KEPT = 6000;

    private final long[] recent = new long[KEPT];
    private long ticks, spent, slowest, began, lapped, longest;
    private String longestPart = "", worstPart = "nothing yet";
    private long worstLongest;
    private final StringBuilder parts = new StringBuilder();

    void begin() {
        began = lapped = System.nanoTime();
        longest = 0;
        parts.setLength(0);
    }

    /** The time since the last call went on {@code part}. */
    void lap(String part) {
        long now = System.nanoTime(), took = now - lapped;
        lapped = now;
        if (took > 5_000_000) parts.append(' ').append(part).append(' ').append(took / 1_000_000).append(" ms;");
        if (took <= longest) return;
        longest = took;
        longestPart = part;
    }

    void end() {
        long took = System.nanoTime() - began;
        recent[(int) (ticks++ % KEPT)] = took;
        spent += took;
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

    /** Milliseconds in the slowest tick. */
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
