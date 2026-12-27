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
            assert budget.sample(fps * 12 + 1, now + 60_000_000L, cap) == RealFramePolicy.HISTORY;
            assert budget.sample(fps * 12 + 2, now + 70_000_000L, cap) != RealFramePolicy.REAL;
        }
    }

    public static void main(String[] args) {
        generationBackpressure();
        restartAfterHitch();
        watchProgress();
        for (int cap = 1; cap < 260; cap++) for (int x = 2; x <= 6; x++) {
            assert RealFramePolicy.realInterval((1_000_000 * x + cap - 1) / cap, x)
                == (1_000_000 + cap - 1) / cap;
        }
        for (int fps = 20; fps <= 120; fps++) {
            for (int cap : new int[]{50,60,90,100,120}) {
                int limit = Math.min(116, cap);
                boolean room = fps >= 26 && fps < 68 && cap >= 60 && fps * 115 <= limit * 100;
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
        for (int i=240;i<270;i++) assert controller.sample(i,now+=33_333_333L,120)==RealFramePolicy.REAL;
        for (int i=270;i<300;i++) controller.sample(i,now+=33_333_333L,120);
        assert controller.sample(300,now+=33_333_333L,120)==RealFramePolicy.PRESENT;
        for (int i=301;i<304;i++) {
            assert controller.sample(i,now+=50_000_000L,120)==RealFramePolicy.HISTORY;
            assert controller.softSkip();
        }
        assert controller.sample(304,now+=20_000_000L,120)==RealFramePolicy.PRESENT;
        assert controller.sample(305,now+=340_000_000L,120)==RealFramePolicy.HISTORY;
        assert controller.sample(306,now+=20_000_000L,120)==RealFramePolicy.PRESENT;
        assert controller.sample(400,now+=11_000_000L,120)==RealFramePolicy.REAL;
        controller.clear();
        for (int i=0;i<200;i++) controller.sample(i,now+=11_000_000L,120);
        assert controller.sample(200,now+=11_000_000L,60)==RealFramePolicy.REAL;
        assert !RealFramePolicy.teleport(8.1 * 8.1,54_000_000L);
        assert RealFramePolicy.teleport(10000,54_000_000L);
        hysteresis();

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

    private static void watchProgress() {
        long s=1_000_000_000L;
        NativeFrameWatch watch=new NativeFrameWatch();
        assert watch.poll(90*s)==0;
        watch.beat(100*s,1);
        assert watch.poll(107*s)==0; // delayed wake after GC
        watch.beat(107*s+1,2);
        assert watch.poll(108*s)==0;
        watch.idle();
        assert watch.poll(119*s)==0 && !watch.blocked();
        watch.begin(120*s);
        assert watch.poll(123*s)==0;
        assert watch.poll(124*s)==1;
        watch.end();
        assert watch.poll(125*s)==0 && !watch.blocked();
        watch.begin(130*s);
        watch.beat(133*s,3);
        assert watch.poll(133*s)==0;
        watch.beat(134*s,4);
        assert watch.poll(134*s)==1;
        assert watch.poll(135*s)==2 && watch.blocked();
        watch.end();
        watch.idle();
        assert watch.poll(136*s)==0 && watch.blocked();
        watch=new NativeFrameWatch();
        watch.beat(200*s,10);
        assert watch.poll(203*s)==0 && watch.poll(204*s)==1;
        assert watch.poll(205*s)==2 && watch.blocked();
    }

    private static void restartAfterHitch() {
        for (boolean pressure : new boolean[]{false,true}) {
            RealFramePolicy p=new RealFramePolicy();
            long ms=1_000_000L, now=ms;
            p.stopped(now);
            int id=1;
            for (;id<=124;id++) assert p.sample(id,now+=20*ms,120)==RealFramePolicy.REAL;
            assert p.sample(id++,now+=(pressure?20:100)*ms,120,pressure)==RealFramePolicy.REAL;
            for (int i=0;i<50;i++) assert p.sample(id++,now+=20*ms,120)==RealFramePolicy.REAL;
            assert p.sample(id++,now+=20*ms,120)==RealFramePolicy.HISTORY;
            for (int i=0;i<3;i++) {
                assert p.sample(id++,now+=100*ms,120)==RealFramePolicy.HISTORY;
                assert p.softSkip();
            }
            assert p.sample(id,now+20*ms,120)==RealFramePolicy.PRESENT;
        }
    }

    private static void generationBackpressure() {
        GenerationGuard g = new GenerationGuard();
        long t = 12_000_000_000L;
        assert g.reserveReset(t);
        g.begin(t+60_000_000L,true);
        assert !g.pressure(t+72_000_000L);
        assert g.pressure(t+75_000_000L);
        g.finish(30_000_000L);
        assert g.pressure(t+90_000_000L) && !g.pressure(t+91_000_000L);
        assert !g.reserveReset(t+1_559_999_999L);
        assert g.reserveReset(t+1_560_000_000L);
        g.enqueueWait(4_000_000L);
        assert g.pressure(t) && !g.pressure(t);
        t+=2_000_000_000L;
        g.begin(t,false);
        g.cut(t);
        for (int i=0;i<4;i++) g.retired(t-1);
        for (int i=1;i<=3;i++) {
            assert !g.ready(t+9_000_000_000L);
            g.presented();
            g.retired(t+i);
        }
        assert !g.ready(t+9_000_000_000L);
        g.finish(1);
        assert g.ready(t+9_000_000_000L);
        assert g.obsolete(t) && !g.obsolete(t+1);
        g.fail(t-1);
        assert !g.failed();
        g.fail(t+1);
        assert g.obsolete(t+2);
        g.cut(t+3);
        assert !g.failed() && g.obsolete(t+2);
    }

    private static void hysteresis() {
        RealFramePolicy p=new RealFramePolicy(1);
        long now=1;
        int id=0;
        for (;id<350;id++) p.sample(id,now+=20_000_000L,120);
        // 68..84 is an actual hold band, not an alternating vote.
        for (;id<750;id++) assert p.sample(id,now+=13_000_000L,120)!=RealFramePolicy.REAL;
        for (int i=0;i<299;i++) assert p.sample(id++,now+=10_000_000L,120)!=RealFramePolicy.REAL;
        for (int i=0;i<25;i++) p.sample(id++,now+=10_000_000L,120);
        assert p.sample(id++,now+=10_000_000L,120)==RealFramePolicy.REAL;
        for (int i=0;i<190;i++) assert p.sample(id++,now+=20_000_000L,120)==RealFramePolicy.REAL;
        assert p.cooldownSkip();
        for (int i=0;i<340;i++) p.sample(id++,now+=20_000_000L,120);
        for (int i=0;i<7;i++) assert p.sample(id++,now+=20_000_000L,120,true)==RealFramePolicy.HISTORY;
        assert p.sample(id++,now+=20_000_000L,120,true)==RealFramePolicy.REAL;
        for (int i=0;i<400;i++) p.sample(id++,now+=20_000_000L,120);
        p.stopped(now);
        p.clear(); // repeated resize or world reset must not remove the lock
        for(int i=0;i<124;i++) assert p.sample(id++,now+=20_000_000L,120)==RealFramePolicy.REAL;
        for(int i=0;i<15;i++) assert p.sample(id++,now+=20_000_000L,120,false,false)==RealFramePolicy.REAL;
        assert p.sample(id++,now+=20_000_000L,120)==RealFramePolicy.HISTORY;
        p.stopped(now);
        for(int i=0;i<100;i++) assert p.sample(id++,now+=65_000_000L,120)==RealFramePolicy.REAL;
        for(int i=0;i<17;i++) assert p.sample(id++,now+=20_000_000L,120)==RealFramePolicy.REAL;
        for(int i=0;i<30;i++) p.sample(id++,now+=20_000_000L,120);
        assert p.state()==RealFramePolicy.READY;
        // Include a cold start in the same adverse trace, without a warm prefix.
        RealFramePolicy cold = new RealFramePolicy();
        long coldTime=1;
        for(int i=0;i<308;i++) cold.sample(i,coldTime+=(i%11<3?55_000_000L:20_000_000L),120);
        assert cold.state()==RealFramePolicy.READY;
        int switches=0, extras=0;
        for(int i=0;i<100_000;i++) {
            int d=p.sample(id++,now+=(i%11<3?55_000_000L:20_000_000L),120,i%13==0);
            if(d==RealFramePolicy.REAL) switches++;
            if(d==RealFramePolicy.PRESENT) extras++;
        }
        assert switches==0 && extras>60_000 : switches+" / "+extras;
        System.out.println("100000 mixed-pressure frames, real-only cuts="+switches+" midpoint requests="+extras);
    }
}
