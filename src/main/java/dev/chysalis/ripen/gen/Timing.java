package dev.chysalis.ripen.gen;

import dev.chysalis.ripen.Ripen;

import java.util.concurrent.atomic.AtomicLong;

/**
 * How long Ripen takes per generated chunk, logged once a minute while chunks generate (and shown by
 * {@code /ripen stats}), so slow world generation can be pinned on Ripen or ruled out.
 */
public final class Timing {
    private static final AtomicLong CHUNKS = new AtomicLong(), NANOS = new AtomicLong(), MAX = new AtomicLong();
    private static final AtomicLong TOTAL_CHUNKS = new AtomicLong(), TOTAL_NANOS = new AtomicLong();
    private static volatile long lastLog = System.nanoTime();

    private Timing() {}

    static void record(long nanos) {
        CHUNKS.incrementAndGet();
        NANOS.addAndGet(nanos);
        TOTAL_CHUNKS.incrementAndGet();
        TOTAL_NANOS.addAndGet(nanos);
        MAX.accumulateAndGet(nanos, Math::max);
        long now = System.nanoTime();
        if (now - lastLog > 60_000_000_000L) {
            synchronized (Timing.class) {
                if (now - lastLog <= 60_000_000_000L) return;
                lastLog = now;
                Ripen.LOG.info("Ripen: {}", window(true));
            }
        }
    }

    /** Summary of the last minute (reset = start a new window). */
    static String window(boolean reset) {
        long n = reset ? CHUNKS.getAndSet(0) : CHUNKS.get();
        long ns = reset ? NANOS.getAndSet(0) : NANOS.get();
        long max = reset ? MAX.getAndSet(0) : MAX.get();
        return String.format("%d chunks in the last minute, %.2f ms per chunk on average, slowest %.1f ms",
                n, n == 0 ? 0 : ns / 1e6 / n, max / 1e6);
    }

    /** For /ripen stats. */
    public static String summary() {
        long n = TOTAL_CHUNKS.get(), ns = TOTAL_NANOS.get();
        return String.format("since start: %d chunks, %.2f ms per chunk on average, %.1f s in total; now: %s",
                n, n == 0 ? 0 : ns / 1e6 / n, ns / 1e9, window(false));
    }
}
