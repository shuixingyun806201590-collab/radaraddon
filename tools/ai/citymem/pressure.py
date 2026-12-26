"""JDK 17+, offline. Exercise the real worker, host memory guard and shared budget."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[3]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'

# Replace only the Forge tick subscriber. Inject the host samples on the test's
# main thread, leaving the detached worker on the production read-only path.
FIXTURES = {
    'FlightWorkPressure.java': """
package com.yourname.radaraddon.world;
public class FlightWorkPressure {
    public static int backgroundLevel() { return BackgroundBudget.LIVE.band(); }
    public static void hot() {
        BackgroundBudget.LIVE.update(System.nanoTime(), 2, 1, 1, 100, -1);
    }
}
""",
    'Host.java': """
package com.yourname.radaraddon.dhground;
public class Host {
    public static void commit(long leftMiB) {
        DhGroundMemoryGuard.publish(System.nanoTime(), 8192, leftMiB, 1024, 12288);
    }
}
""",
    'PressureCheck.java': """
package com.yourname.radaraddon.campaign;
import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;
import com.yourname.radaraddon.dhground.Host;
import com.yourname.radaraddon.world.*;
import java.util.concurrent.*;

public class PressureCheck {
    static volatile byte[] keep;

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    static void emergency(boolean interrupt) throws Exception {
        DhGroundMemoryGuard.clear();
        Host.commit(700);
        check(DhGroundMemoryGuard.emergency(), "low commit must trigger emergency");
        FutureTask<Boolean> work = new FutureTask<>(() -> {
            new CityPlanningSlice().run();
            return Thread.currentThread().isInterrupted();
        });
        Thread worker = new Thread(work, "radaraddon-campaign-city");
        worker.setDaemon(true);
        worker.start();
        long end = System.nanoTime() + 2_000_000_000L;
        while (worker.getState() != Thread.State.TIMED_WAITING && !work.isDone()
                && System.nanoTime() < end) Thread.sleep(1);
        check(!work.isDone() && System.nanoTime() < end, "worker did not park");
        Host.commit(1280);
        check(DhGroundMemoryGuard.emergency(), "partial recovery must keep emergency");
        Thread.sleep(320);
        check(!work.isDone(), "worker advanced under sustained emergency");
        if (interrupt) worker.interrupt();
        else Host.commit(8192);
        check(work.get(1, TimeUnit.SECONDS) == interrupt, "unexpected interrupt flag");
        check(DhGroundMemoryGuard.emergency() == interrupt, "unexpected guard state");
        DhGroundMemoryGuard.clear();
    }

    public static void main(String[] args) throws Exception {
        emergency(false);
        emergency(true);
        FlightWorkPressure.hot();
        BackgroundBudget budget = BackgroundBudget.LIVE;
        check(budget.band() == 2 && !TerrainPacing.streaming(System.nanoTime()), "test pressure");
        CityPlanningSlice slice = new CityPlanningSlice();
        slice.run();
        long before = budget.remainingKiB();
        long start = System.nanoTime();
        keep = new byte[4 << 20];
        Thread.sleep(3); // exceed the worker's 1 ms polling interval
        slice.run();
        long ms = (System.nanoTime() - start) / 1_000_000;
        long charged = before - budget.remainingKiB();
        check(charged >= 4096 && charged < 5000, "unexpected shared debit KiB=" + charged);
        check(ms >= 225 && ms < 1500, "expected ~250 ms for 4 MiB at 16 MiB/s, got " + ms);
        System.out.println("PASS emergency, recovery, interrupt, band 2: " + charged + " KiB in " + ms + " ms");
    }
}
"""
}

if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as tmp:
        out = Path(tmp)
        for name, body in FIXTURES.items():
            (out / name).write_text(body, encoding='utf-8')
        subprocess.run(['javac', '-encoding', 'UTF-8', '--release', '17', '-proc:none', '-d', out,
                        SRC / 'campaign/CityPlanningSlice.java', SRC / 'dhground/DhGroundMemoryGuard.java',
                        SRC / 'world/BackgroundBudget.java', SRC / 'world/TerrainPacing.java',
                        *out.glob('*.java')], cwd=out, check=True)
        subprocess.run(['java', '-Xmx128m', '-cp', out, 'com.yourname.radaraddon.campaign.PressureCheck'],
                       cwd=out, check=True, timeout=15)
