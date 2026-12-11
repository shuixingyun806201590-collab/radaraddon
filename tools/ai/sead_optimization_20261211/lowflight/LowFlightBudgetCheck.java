package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.world.FlightWorkPressure;
import java.lang.management.ManagementFactory;
import java.util.concurrent.atomic.AtomicReference;

/** Uses the actual production CampaignPlanningBudget class; only the MC event source is stubbed. */
public final class LowFlightBudgetCheck {
    private static int checks;
    private static void check(boolean ok, String why) {
        checks++;
        if (!ok) throw new AssertionError(why);
    }

    private static void busy(long nanos) {
        long start = System.nanoTime();
        while (System.nanoTime() - start < nanos) { /* deliberate small deterministic workload */ }
    }

    private static double duty(boolean lowFlight) {
        FlightWorkPressure.enabled = lowFlight;
        var cpu = ManagementFactory.getThreadMXBean();
        long startCpu = cpu.getCurrentThreadCpuTime(), start = System.nanoTime();
        try (CampaignPlanningBudget ignored = CampaignPlanningBudget.open()) {
            for (int i = 0; i < 12; i++) {
                busy(10_500_000L);
                CampaignPlanningBudget.checkpoint();
            }
        }
        double wall = (System.nanoTime() - start) / 1e9;
        return (cpu.getCurrentThreadCpuTime() - startCpu) / 1e9 / wall;
    }

    public static void main(String[] args) throws Exception {
        long m = 1_000_000L;
        check(CampaignPlanningBudget.restNanos(-1, true) == 0, "negative");
        check(CampaignPlanningBudget.restNanos(0, true) == 0, "zero");
        check(CampaignPlanningBudget.restNanos(10*m, false) == 10*m, "normal remains 1:1");
        check(CampaignPlanningBudget.restNanos(10*m, true) == 40*m, "low flight 4:1");
        check(CampaignPlanningBudget.restNanos(20*m, true) == 80*m, "bounded 80ms");
        check(CampaignPlanningBudget.restNanos(30*m, true) == 80*m, "cap for a medium overrun");
        check(CampaignPlanningBudget.restNanos(120*m, true) == 120*m, "no less rest than old on large overrun");
        check(CampaignPlanningBudget.restNanos(Long.MAX_VALUE, true) == Long.MAX_VALUE, "overflow guarded");
        CampaignPlanningBudget.checkpoint(); // Never pauses the main thread without an explicit scope.
        try (CampaignPlanningBudget ignored = CampaignPlanningBudget.open()) {
            boolean failed = false;
            try { CampaignPlanningBudget.open(); }
            catch (IllegalStateException expected) { failed = true; }
            check(failed, "nested rejected");
            Thread.currentThread().interrupt();
            CampaignPlanningBudget.checkpoint();
            check(Thread.currentThread().isInterrupted(), "interrupt not cleared");
            Thread.interrupted();
        }
        try (CampaignPlanningBudget ignored = CampaignPlanningBudget.open()) {
            AtomicReference<Throwable> error = new AtomicReference<>();
            Thread child = new Thread(() -> {
                try (CampaignPlanningBudget own = CampaignPlanningBudget.open()) {
                    CampaignPlanningBudget.checkpoint();
                } catch (Throwable t) { error.set(t); }
            });
            child.start();
            child.join();
            check(error.get() == null, "thread-local scopes independent");
        }
        double regular = duty(false);
        double flight = duty(true);
        System.out.printf(java.util.Locale.ROOT,
                "PASS %d assertions; simulated planner cpu/wall normal=%.3f lowFlight=%.3f (not game FPS)%n",
                checks, regular, flight);
        check(Double.isFinite(regular) && Double.isFinite(flight), "clock measurements available");
    }
}
