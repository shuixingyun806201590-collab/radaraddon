package haihou.frame.continuity;

import haihou.frame.continuity.FramePulse.Dispatch;

import io.homo.superresolution.api.registry.framegeneration.*;
import io.homo.superresolution.common.framegeneration.FrameGeneration;
import io.homo.superresolution.common.framegeneration.FrameGenerationMode;
import io.homo.superresolution.common.presentation.capture.FrameResources;
import io.homo.superresolution.core.graphics.vulkan.VulkanTexture;
import java.util.List;

/** Pinned to the SR 0.9.3 alpha 2 worker. Decisions travel WITH the frame, not via a current-mode flag. */
public final class RealPresentation {
    private RealPresentation() {}

    // Resolve the legacy X3/X4 option before SR computes its queue and timing
    // budgets. Never change the player's file or affect other providers.
    public static FrameGenerationMode supportedMode(FrameGenerationMode mode, FrameGenerationProvider provider) {
        if (provider != null && mode != null && mode.generatedFrameCount() > 1 &&
                "org.ireallywanttosleep.wisteria.backend.NgxFrameGenerationBackend".equals(provider.getClass().getName()) &&
                NativeInputs.available()) return FrameGenerationMode.X2;
        return mode;
    }

    private record Budgeted(String providerId, int logicalFrameIndex,
            io.homo.superresolution.common.framegeneration.constants.FrameGenerationConstants constants,
            boolean historyResetRequested, int decision, long issued) implements ProviderInputSnapshot {
        @Override public FrameGenerationMode mode() { return FrameGenerationMode.X2; }
    }

    public static ProviderInputSnapshot snapshot(String provider, FrameResources resources) {
        if ("wisteria:ngx".equals(provider) && NativeFrameWatch.NGX.blocked()) return null;
        if (resources == null || !"wisteria:ngx".equals(provider) || !NativeInputs.available())
            return FrameGeneration.captureProviderInputSnapshotForFrame(provider, resources);
        int id = resources.logicalFrameIndex();
        int decision = NativeInputs.decision(id);
        // SR owns the final colour and its synchronization even on its normal real-only path.
        if (decision == RealFramePolicy.REAL) return null;
        long issued = System.nanoTime();
        if (GenerationGuard.NGX.failed()) return null;
        var input = FrameGeneration.captureProviderInputSnapshotForFrame(provider, resources);
        if (input == null || input.logicalFrameIndex() != id || !input.mode().isEnabled()) {
            GenerationGuard.NGX.fail(issued);
            return null;
        }
        boolean reset = NativeInputs.reset(id) || input.historyResetRequested();
        if (reset && !GenerationGuard.NGX.reserveReset(issued)) {
            GenerationGuard.NGX.fail(issued);
            return null;
        }
        if (reset) FramePulse.requestReset();
        return new Budgeted(provider, id, input.constants(), reset, decision, issued);
    }

    public static long queueWait(long nanos, String provider) {
        if ("wisteria:ngx".equals(provider)) {
            FramePulse.enqueued(nanos);
            GenerationGuard.NGX.enqueueWait(nanos);
        }
        return nanos;
    }

    // SR asks for a snapshot once to reserve capacity and once to record
    // commands. Returning null invokes its own real-only path before any
    // NGX command buffers, presentation images or signals are acquired.
    public static ProviderInputSnapshot admit(ProviderInputSnapshot input, boolean dispatch) {
        if (input instanceof Budgeted b && (NativeFrameWatch.NGX.blocked() || GenerationGuard.NGX.obsolete(b.issued()))) {
            if (dispatch) FramePulse.realFallback();
            return null;
        }
        return input;
    }

    public static void retired(long produced) { GenerationGuard.NGX.retired(produced); }

    public static FrameGenerationDispatchResult dispatch(FrameGenerationDispatchInput input) {
        if (!(input.providerInputSnapshot() instanceof Budgeted budget))
            return FrameGeneration.dispatchAsync(input);
        long start = System.nanoTime();
        NativeFrameWatch.NGX.begin(start);
        GenerationGuard.NGX.begin(start, budget.historyResetRequested());
        FrameGenerationDispatchResult result = null;
        try {
            result = FrameGeneration.dispatchAsync(input);
        } finally {
            long end = System.nanoTime();
            if (result == null || !result.succeeded()) {
                GenerationGuard.NGX.fail(budget.issued());
                FramePulse.evaluated(Dispatch.ERROR);
            }
            NativeFrameWatch.NGX.end();
            GenerationGuard.NGX.finish(end - start);
            FramePulse.dispatched(end - start);
        }
        if (result == null || !result.succeeded()) return result;
        if (result.actualGeneratedCount() != 1) {
            FramePulse.evaluated(Dispatch.UNEXPECTED_COUNT);
            return result;
        }
        boolean reset = budget.historyResetRequested() ||
                result.historyDisposition() == FrameGenerationDispatchResult.HistoryDisposition.RESET;
        boolean late = GenerationGuard.NGX.late(budget.issued(), System.nanoTime());
        if (!reset && !GenerationGuard.NGX.obsolete(budget.issued())) {
            if (budget.decision() == RealFramePolicy.PRESENT && !late) {
                FramePulse.evaluated(Dispatch.FORWARDED);
                return result;
            }
            if (late || budget.decision() == RealFramePolicy.SKIP) FramePulse.softSkip();
            FramePulse.evaluated(late ? Dispatch.LATE : Dispatch.HIDDEN);
        } else {
            FramePulse.evaluated(reset ? Dispatch.RESET : Dispatch.OBSOLETE);
        }
        // Before validation, semaphore allocation and batch construction, expose only the
        // real image. SR submits max(1,count) command buffers, exactly one on both X2
        // paths, so NGX history advances and both original textures stay leased until
        // completion. Never drop an already signalled semaphore or an acquired image.
        return FrameGenerationDispatchResult.success(0, new RealOnly(result.output()), result.historyDisposition());
    }

    // An intentionally unpresented midpoint is a successful NGX evaluation.
    // Count it for SR's history-state detector only, never for output or timing IDs.
    public static int historyCount(int displayed, FrameGenerationDispatchResult result) {
        return result.output() instanceof RealOnly ? 1 : displayed;
    }

    private record RealOnly(FrameGenerationProviderOutput source) implements FrameGenerationProviderOutput {
        @Override public List<VulkanTexture> generatedOutputs() { return List.of(); }
        @Override public VulkanTexture realOutput() { return source.realOutput(); }
        @Override public FrameGenerationDispatchCompletion completion() { return source.completion(); }
        @Override public OutputKey outputKey() { return source.outputKey(); }
        @Override public boolean isReleased() { return source.isReleased(); }
        @Override public void release() { source.release(); }
        @Override public void abort() { source.abort(); }
    }
}
