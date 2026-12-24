package haihou.frame.continuity;

import org.joml.Matrix4d;
import org.joml.Vector3d;

/** Run with -ea. The policy is exercised with synthetic timestamps, never a benchmark. */
public final class RealFrameChecks {
    private static void rate(int fps, int cap, int output) {
        RealFramePolicy budget = new RealFramePolicy();
        long interval = Math.round(1.e9 / fps);
        long now = 1;
        int extras = 0, history = 0;
        for (int i = 0; i <= fps * 12; i++) {
            int decision = budget.sample(i, now, cap);
            if (i <= 1) assert decision == RealFramePolicy.REAL;
            if (decision != RealFramePolicy.REAL) history++;
            if (i > fps * 2 && decision == RealFramePolicy.PRESENT) extras++;
            now += interval;
        }
        assert Math.abs(extras - (output - fps) * 10) <= 1 : fps + " extras=" + extras;
        if (output == fps) assert history == 0;
        if (history != 0) {
            assert budget.sample(fps * 12 + 1, now + 60_000_000L, cap) == RealFramePolicy.REAL;
            assert budget.sample(fps * 12 + 2, now + 70_000_000L, cap) == RealFramePolicy.REAL;
        }
    }

    public static void main(String[] args) {
        generationBackpressure();
        for (int cap = 1; cap < 260; cap++) for (int x = 2; x <= 6; x++) {
            assert RealFramePolicy.realInterval((1_000_000 * x + cap - 1) / cap, x)
                == (1_000_000 + cap - 1) / cap;
        }
        for (int fps = 20; fps <= 120; fps++) {
            for (int cap : new int[]{50,60,90,100,120}) {
                int limit = Math.min(116, cap);
                boolean room = fps >= 26 && fps <= 70 && cap >= 60 && fps * 115 <= limit * 100;
                rate(fps,cap,room ? Math.min(2*fps,limit) : fps);
            }
        }
        assert RealFramePolicy.safeMotion(.03,.02,.04,1,1);
        assert !RealFramePolicy.safeMotion(.25,.01,0,1,1);
        assert !RealFramePolicy.safeMotion(0,0,.2,1,1);
        assert !RealFramePolicy.safeMotion(0,0,0,1,.75);
        assert !RealFramePolicy.safeMotion(0,0,0,Double.NaN,1);
        RealFramePolicy controller = new RealFramePolicy();
        long now = 1L;
        for (int i=0; i<240; i++) assert controller.sample(i, now+=9_090_909L, 120)==RealFramePolicy.REAL;
        assert controller.sample(240, now+=33_333_333L, 120)==RealFramePolicy.REAL;
        assert controller.sample(241, now+=33_333_333L, 120)==RealFramePolicy.HISTORY;
        assert controller.sample(242, now+=33_333_333L, 120)==RealFramePolicy.PRESENT;
        assert controller.sample(243, now+=40_000_000L, 120)==RealFramePolicy.HISTORY;
        assert controller.sample(244, now+=40_000_000L, 120)==RealFramePolicy.REAL;
        assert controller.sample(300, now+=11_000_000L, 120)==RealFramePolicy.REAL;
        controller.clear();
        for (int i=0; i<200; i++) controller.sample(i, now+=11_000_000L, 120);
        assert controller.sample(200, now+=11_000_000L, 60) == RealFramePolicy.REAL;

        controller.clear();
        for (int i=0;i<120;i++) controller.sample(i, now+=(i%2==0?10_000_000L:16_000_000L), 120);
        assert controller.state() == RealFramePolicy.READY;
        for (int i=120;i<152;i++) controller.sample(i, now+=15_000_000L, 120);
        assert controller.state() == RealFramePolicy.READY;
        assert controller.sample(152,now+=340_000_000L,120)==RealFramePolicy.REAL;
        assert controller.state() == RealFramePolicy.WARM;

        for(int i=0;i<=7;i++) {
            int[] value={0x9593};
            assert ResourceHandoff.correct(value,i)==value;
            assert value[0]==(i==0?0:0x958c+i);
        }
        int[] other={0x9590};
        assert ResourceHandoff.correct(other,6)[0]==0x9590;
        assert ResourceHandoff.standalone(29,0,0)==29;
        assert ResourceHandoff.standalone(29,100,0)==0;
        assert ResourceHandoff.standalone(29,0,100)==0;
        StringBuilder order=new StringBuilder();
        ResourceHandoff.ordered(()->order.append("image"),7,()->order.append("view")).run();
        ResourceHandoff.ordered(()->order.append("only"),0,()->order.append("invalid")).run();
        assert "viewimageonly".contentEquals(order);

        // The BConfirm79B 81.63 ms hitch was followed by a spurious cold
        // start exactly eight intervals later. Also check smaller spikes.
        for (long spike : new long[]{32_000_000L, 81_630_000L, 249_000_000L}) {
            controller.clear();
            for (int i=0;i<160;i++) {
                now += i==80 ? spike : 9_800_000L;
                int result = controller.sample(i, now, 120);
                assert result==RealFramePolicy.REAL : i;
            }
        }
        controller.clear();
        for (int i=0;i<128;i++) {
            now += i==80 ? 81_630_000L : 8_333_333L;
            assert controller.sample(i,now,120)==RealFramePolicy.REAL;
        }
        for (int i=128;i<192;i++) controller.sample(i,now+=20_000_000L,120);
        assert controller.state()==RealFramePolicy.READY;
        ShipMotion poses = new ShipMotion();
        Matrix4d view = new Matrix4d();
        Vector3d pivot = new Vector3d(10_000_000, 0, 0);
        float[] matrix = new float[16];
        for (int i=0; i<200; i++) {
            poses.begin(i,view,i*.25,0,0,false);
            Matrix4d model = new Matrix4d().translation(i*.5 - pivot.x,0,0);
            int label = poses.draw(42,model,pivot);
            assert label == 1 && poses.draw(42,model,pivot)==1;
            assert poses.export(i,label,matrix,0) == (i==0 ? 0 : 1);
            if (i>0) assert Math.abs(matrix[12]+.25f) < .00001;
            assert poses.export(i+1,label,matrix,0)==0;
        }
        poses.begin(200,view,50,0,0,true);
        assert poses.export(200,poses.draw(42,new Matrix4d().translation(-pivot.x,0,0),pivot),matrix,0)==0;
        poses.clear();
        assert poses.export(200,1,matrix,0)==0;
        System.out.println("Validated cap arithmetic, 505 playback patterns, texture layouts and ordered releases, stalls, camera cuts, ship transforms and generation pressure");
    }

    private static void generationBackpressure() {
        // Ahead of a long provider operation, the worker can already have
        // acquired the last real image. Only new optional work is gated.
        GenerationGuard guard = new GenerationGuard();
        long t = 1_000_000L;
        guard.begin(t);
        assert !guard.blocked(t + 12_000_000L);
        assert !guard.expired(t, t + 14_285_714L);
        assert guard.blocked(t + 14_285_715L);
        assert guard.expired(t, t + 14_285_715L);
        long done = t + 423_569_000L;
        guard.finish(done, done - t);
        guard.enqueueWait(done, 365_100_000L);
        assert guard.blocked(done + 3_999_999_999L);
        long resumed = done + 4_000_000_000L;
        assert !guard.blocked(resumed);
        // Rejections cannot be reversed between the two worker checks.
        assert guard.expired(t, resumed);
        assert !guard.expired(resumed, resumed + 10_000_000L);
        assert guard.expired(resumed, resumed + 14_285_715L);
        assert guard.blocked(resumed + 500_000_000L);
        assert !guard.blocked(resumed + 515_000_000L);
        guard.enqueueWait(resumed + 520_000_000L, 3_999_999L);
        assert !guard.blocked(resumed + 530_000_000L);
        guard.enqueueWait(resumed + 550_000_000L, 4_000_000L);
        assert guard.blocked(resumed + 570_000_000L);
        long cut = resumed + 2_000_000_000L;
        guard.cut(cut);
        assert guard.expired(cut - 1, cut + 1);
        assert !guard.blocked(cut + 14_285_715L);
        assert !guard.expired(cut + 14_285_716L,cut + 14_285_717L);

        RealFramePolicy controller = new RealFramePolicy();
        for (int i=0;i<120;i++) controller.sample(i,t+=20_000_000L,120,false);
        assert controller.state()==RealFramePolicy.READY;
        for (int i=120;i<160;i++) {
            assert controller.sample(i,t+=20_000_000L,120,true)==RealFramePolicy.REAL;
            assert controller.state()==RealFramePolicy.COOLING;
        }
        assert controller.sample(160,t+=20_000_000L,120,false)==RealFramePolicy.REAL;
        assert controller.sample(161,t+=20_000_000L,120,false)==RealFramePolicy.HISTORY;
    }
}
