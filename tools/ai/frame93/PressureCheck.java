package haihou.frame.continuity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;

/** Run with either attachment first on the classpath. This is a policy replay,
 * not a benchmark. Exclude screen / world cuts and never count requests as FPS. */
public final class PressureCheck {
    public static void main(String[] args) throws Exception {
        for (String name : args) replay(Path.of(name));
    }

    private static void replay(Path csv) throws Exception {
        var budget = new RealFramePolicy();
        var changes = new ArrayDeque<Long>();
        int frames = 0, starts = 0, switches = 0, peak = 0, requests = 0;
        long time = 1;
        boolean active = false;
        try (var input = Files.newBufferedReader(csv)) {
            var columns = Arrays.asList(input.readLine().split(","));
            int ms = columns.indexOf("whole_ms"), flags = columns.indexOf("context_flags");
            if (ms < 0 || flags < 0) throw new IllegalArgumentException("Expected farmesh flight frame CSV");
            for (String row; (row = input.readLine()) != null;) {
                String[] values = row.split(",");
                time += Math.round(1.e6 * Double.parseDouble(values[ms]));
                if (Integer.parseInt(values[flags]) != 0) {
                    budget.clear();
                    active = false;
                    continue;
                }
                int decision = budget.sample(++frames, time, 120);
                if (decision == RealFramePolicy.PRESENT) requests++;
                if ((decision != RealFramePolicy.REAL) == active) continue;
                active = !active;
                if (active) starts++;
                switches++;
                while (!changes.isEmpty() && time - changes.peekFirst() >= 5_000_000_000L) changes.removeFirst();
                changes.addLast(time);
                peak = Math.max(peak, changes.size());
            }
        }
        System.out.printf("%s frames=%d requests=%d switches=%d starts=%d max5s=%d%n",
                csv.getFileName(), frames, requests, switches, starts, peak);
    }
}
