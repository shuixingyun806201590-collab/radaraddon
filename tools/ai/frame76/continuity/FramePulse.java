package haihou.frame.continuity;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Render intervals include the preceding capture and the next Reflex wait.
 * Present completion runs independently. Never add it to CPU elapsed time. */
public final class FramePulse {
    private FramePulse() {}
    private static final Logger LOG = LoggerFactory.getLogger("HaihouFrame");
    private static final String[] LABELS = {"预热", "稳帧保护", "原生已够", "限帧", "恢复中", "低帧补偿", "重建中"};
    private static final String IDLE = "AI补帧 —";
    private static String previous, formatted;
    private static int previousState, state = -1;
    private static long started, last, slowest, sleepStart, sleepEnd, copy, worstWait, worstCopy;
    private static int frames, late, over33, over50, requests, changes, mismatch;
    private static int motionSkips;
    static void motionSkip() { motionSkips++; }
    private static int cooldownSkips, resetRequests, baseSoft;
    private static volatile int softSkips;
    static void softSkip() { softSkips++; } // generation worker
    static void switched() { changes++; }   // render thread, actual transitions only
    static void requestReset() { resetRequests++; }
    // Single presentation writer. The render thread never resets these totals.
    private static volatile int shown, generated, presentSlow;
    private static long prevPresent;
    // Provider dispatch runs on a separate worker. This duration may
    // overlap real render time. Never add it to the render interval.
    private static volatile long slowDispatch;
    private static volatile int dispatchCount;
    private static volatile int fallbackCount;
    private static int dispatchBase, fallbackBase, queueLate;
    private static long worstQueue;

    static void realFallback() { fallbackCount++; }
    static void enqueued(long nanos) {
        worstQueue = Math.max(worstQueue, nanos);
        if (nanos >= 4_000_000L) queueLate++;
    }

    static void dispatched(long nanos) {
        if (nanos < 20_000_000L) return;
        slowDispatch = nanos;
        dispatchCount++;
    }
    private static int baseShown, baseGenerated, baseLate;

    public static void beforeSleep() { sleepStart = System.nanoTime(); }
    public static void afterSleep() { sleepEnd = System.nanoTime(); }
    static void copied(long nanos) { copy = nanos; }

    public static void present(int result, boolean synthetic) {
        if (result != 0 && result != 1000001003) return;
        long now = System.nanoTime(), elapsed = now - prevPresent;
        if (prevPresent != 0 && elapsed >= 33_000_000L && elapsed < 1_000_000_000L) presentSlow++;
        prevPresent = now;
        if (synthetic) generated++;
        else {
            GenerationGuard.NGX.presented();
            NativeFrameWatch.NGX.presented(now);
        }
        shown++;
    }

    // Only replace the placeholder. The present counter remains the sole source of numbers.
    public static String status(String line) {
        if (line == null || state < 0 || !line.endsWith(IDLE)) return line;
        if (line != previous || state != previousState) {
            previous = line;
            previousState = state;
            formatted = line.substring(0,line.length()-1) + LABELS[state];
        }
        return formatted;
    }

    private static void window(long now) {
        started = now;
        slowest = worstWait = worstCopy = 0;
        frames = late = over33 = over50 = requests = changes = mismatch = motionSkips = 0;
        cooldownSkips = resetRequests = 0;
        baseSoft = softSkips;
        baseShown = shown;
        baseGenerated = generated;
        baseLate = presentSlow;
        dispatchBase = dispatchCount;
        fallbackBase = fallbackCount;
        worstQueue = queueLate = 0;
    }

    // AFTER_LEVEL only. This window deliberately survives reset(), including when
    // every frame is rejected before render(). No allocations between reports.
    enum Gate {
        NO_SR, FAILED, OTHER_VIEW, NOT_READY, DISABLED, UPSCALE, NO_STATE,
        SHADER_LOADING, SHADER_ACTIVE, NO_MANAGER, FG_OFF, INVALID_INPUT, GUI,
        DUPLICATE, WATCHDOG, WARM, BELOW, ENOUGH, LIMITED, COOLING, POLICY,
        MISMATCH, CONTEXT, CUT, INVALID_CAMERA, EMPTY, OTHER_PROVIDER,
        HISTORY, SOFT_SKIP, MOTION_SKIP, REQUEST
    }
    private static final Gate[] reasons = Gate.values();
    private static final int[] counts = new int[reasons.length];
    // Single FG writer per total. The render-thread report samples cumulative
    // values. Jobs can span log windows, so never subtract them from attempts.
    enum Dispatch { ERROR, UNEXPECTED_COUNT, RESET, OBSOLETE, LATE, HIDDEN, FORWARDED }
    private static final Dispatch[] results = Dispatch.values();
    private static final int[] reportBase = new int[results.length];
    private static final java.util.concurrent.atomic.AtomicIntegerArray evaluated =
            new java.util.concurrent.atomic.AtomicIntegerArray(results.length);
    static void evaluated(Dispatch result) { evaluated.incrementAndGet(result.ordinal()); }

    private static long gateStart;
    private static int attempts, shownAtStart, generatedAtStart;

    static void gate(Gate reason) {
        long now = System.nanoTime();
        if (gateStart == 0) {
            gateStart = now;
            shownAtStart = shown;
            generatedAtStart = generated;
        }
        counts[reason.ordinal()]++;
        attempts++;
        if (now - gateStart < 5_000_000_000L) return;
        int displayed = shown, synthetic = generated;
        StringBuilder detail = new StringBuilder(160);
        for (Gate key : reasons) {
            int n = counts[key.ordinal()];
            if (n != 0) detail.append(' ').append(key.name()).append('=').append(n);
        }
        for (Dispatch key : results) {
            int i = key.ordinal(), value = evaluated.get(i), n = value - reportBase[i];
            reportBase[i] = value;
            if (n != 0) detail.append(" FG_").append(key.name()).append('=').append(n);
        }
        LOG.info("[Frame111] ms={} attempts={} present={} generated={} gates{}",
                (now - gateStart) / 1_000_000L, attempts, displayed - shownAtStart,
                synthetic - generatedAtStart, detail);
        java.util.Arrays.fill(counts, 0);
        attempts = 0;
        gateStart = now;
        shownAtStart = displayed;
        generatedAtStart = synthetic;
    }

    static void policyGate(int state) {
        gate(switch (state) {
            case RealFramePolicy.WARM -> Gate.WARM;
            case RealFramePolicy.BELOW -> Gate.BELOW;
            case RealFramePolicy.ENOUGH -> Gate.ENOUGH;
            case RealFramePolicy.LIMITED -> Gate.LIMITED;
            case RealFramePolicy.COOLING -> Gate.COOLING;
            default -> Gate.POLICY;
        });
    }

    static void reset() {
        last = copy = 0;
        state = -1;
    }

    static void mismatch() { mismatch++; state = 6; }

    static void render(long now, int current, int decision, boolean held) {
        state = current;
        if (started == 0) window(now);
        if (held) cooldownSkips++;
        if (last != 0) {
            long delta = now - last;
            frames++;
            if (delta > 14_285_715L) late++;
            if (delta >= 33_000_000L) over33++;
            if (delta >= 50_000_000L) over50++;
            if (decision == RealFramePolicy.PRESENT) requests++;
            if (delta > slowest) {
                slowest = delta;
                worstWait = sleepStart >= last && sleepEnd >= sleepStart && sleepEnd <= now ? sleepEnd - sleepStart : 0;
                worstCopy = copy;
            }
            long span = now - started;
            if (span >= 5_000_000_000L) {
                int slowCalls = dispatchCount - dispatchBase;
                LOG.info("[Frame93] state={} ms={} render={} late={} over33={} over50={} worstUs={} waitUs={} copyUs={} switches={} requests={} present={} generated={} presentOver33={} mismatches={} fgOver20={} lastSlowFgUs={} layoutsGeneralSrcDstOther={}/{}/{}/{} queueMaxUs={} queueOver4={} staleRealOnly={} motionSkips={} cooldownSkips={} softSkips={} resetRequests={}",
                    LABELS[state],span/1000000,frames,late,over33,over50,slowest/1000,worstWait/1000,worstCopy/1000,
                    changes,requests,shown-baseShown,generated-baseGenerated,presentSlow-baseLate,mismatch,slowCalls,slowCalls == 0 ? 0 : slowDispatch/1000,
                    ResourceHandoff.general,ResourceHandoff.source,ResourceHandoff.destination,ResourceHandoff.unexpected,
                    worstQueue/1000,queueLate,fallbackCount-fallbackBase,motionSkips,cooldownSkips,softSkips-baseSoft,resetRequests);
                window(now);
            }
        }
        copy = 0;
        last = now;
    }
}
