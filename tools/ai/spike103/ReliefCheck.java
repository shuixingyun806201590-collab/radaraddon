import com.yourname.radaraddon.client.perf.IntegratedViewRelief;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ReliefCheck {
    private static final long STEP = 500_000_000L;
    public static void main(String[] args) throws Exception {
        IntegratedViewRelief policy = new IntegratedViewRelief();
        long t = 0;
        for (int i = 0; i < 200; i++)
            assert policy.step(24, 5, true, t += STEP, i % 2 == 0 ? 99 : 80, 100, false) == 24;
        // A single slow sample never stands for several successful ones.
        for (int i = 0; i < 30; i++)
            assert policy.step(24, 5, true, t += 20 * STEP, 99, 100, true) == 24;
        int before = 24;
        for (int i = 0; i < 12; i++) {
            int after = policy.step(24, 5, true, t += STEP, 98, 100, true);
            assert before - after <= 4 && before >= after;
            before = after;
        }
        assert before == 8;
        assert policy.step(24, 12, true, t, 99, 100, true) == 14;
        assert policy.step(6, 5, true, t, 98, 100, true) == 6;
        assert policy.step(24, 5, true, t += 120 * STEP, 61, 100, false) == 8;
        for (int i = 0; i < 260; i++) {
            int after = policy.step(24, 5, true, t += STEP, 70, 100, false);
            assert after == before || after == before + 1;
            before = after;
        }
        assert before == 24;
        for (int[] spec : new int[][]{{89,16}, {93,12}, {98,8}}) {
            for (int i = 0; i < 80; i++)
                before = policy.step(24, 5, true, t += STEP, spec[0], 100, false);
            assert before == spec[1] : before;
            assert policy.step(24, 5, false, t += STEP, 99, 100, true) == 24;
            assert policy.step(24, 5, true, t += STEP, 99, 100, true) == 24;
        }
        for (int i=0;i<60;i++)
            before = policy.step(24, 5, true, t+=STEP, 84, 100, true);
        assert before == 12; // OS pressure without a saturated heap
        for (int i=0;i<100;i++)
            before = policy.step(24, 5, true, t+=STEP, 87, 100, false);
        assert before == 16;
        for (int req=2; req<=32; req++) for (int sim=2; sim<=32; sim++) {
            for(int k=0;k<30;k++) {
                int next = policy.step(req, sim, true, t+=STEP, 99, 100, true);
                assert next <= req && next >= Math.min(req, Math.max(8, sim+2));
            }
            assert policy.step(req, sim, false, t, 99, 100, true) == req;
        }
        System.out.println("PASS local, LAN, transient, long tick, stages, recovery, 961 settings pairs");
        if(args.length == 0) return;
        // Replay observations only. Not a timing prediction or a measurement of saved memory.
        policy = new IntegratedViewRelief();
        before = 24;
        try (var csv=Files.newBufferedReader(Path.of(args[0]))) {
            var cols = java.util.Arrays.asList(csv.readLine().split(","));
            int stamp=cols.indexOf("t_ms"), mb=cols.indexOf("heap_used_mb");
            for(String line;(line=csv.readLine())!=null;) {
                String[] row=line.split(",",mb+2);
                long now=(long)(Double.parseDouble(row[stamp])*1e6);
                int used=Integer.parseInt(row[mb]);
                int next=policy.step(24,5,true,now,used,12288,false);
                if (next!=before) System.out.printf(" t=%.1fs -> %d%n",now/1e9,next);
                before=next;
            }
        }
    }
}
