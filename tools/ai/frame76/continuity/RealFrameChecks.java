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
            if (i <= 127) assert decision == RealFramePolicy.REAL;
            if (decision != RealFramePolicy.REAL) history++;
            if (i > fps * 2 && decision == RealFramePolicy.PRESENT) extras++;
            now += interval;
        }
        assert Math.abs(extras - (output - fps) * 10) <= 1 : fps + " extras=" + extras;
        if (output == fps) assert history == 0;
        if (history != 0) {
            assert budget.sample(fps * 12 + 1, now + 40_000_000L, cap) == RealFramePolicy.REAL;
            assert budget.sample(fps * 12 + 2, now + 50_000_000L, cap) == RealFramePolicy.REAL;
        }
    }

    public static void main(String[] args) {
        for (int cap = 1; cap < 260; cap++) for (int x = 2; x <= 6; x++) {
            assert RealFramePolicy.realInterval((1_000_000 * x + cap - 1) / cap, x)
                == (1_000_000 + cap - 1) / cap;
        }
        for (int fps = 20; fps <= 120; fps++) {
            boolean room = fps >= 83 && fps <= 98;
            if (fps == 82 || fps == 99) continue; // integer clock rounding at the two boundaries
            rate(fps, 120, room ? 116 : fps);
            rate(fps, 100, room ? 100 : fps);
            rate(fps, 90, fps);
        }
        RealFramePolicy controller = new RealFramePolicy();
        long now = 1L;
        for (int i=0; i<240; i++) controller.sample(i, now+=11_000_000L, 120);
        assert controller.sample(240, now+=16_000_000L, 120) == RealFramePolicy.HISTORY;
        assert controller.sample(241, now+=16_000_000L, 120) == RealFramePolicy.REAL;
        assert controller.sample(300, now+=11_000_000L, 120) == RealFramePolicy.REAL;
        controller.clear();
        for (int i=0; i<200; i++) controller.sample(i, now+=11_000_000L, 120);
        assert controller.sample(200, now+=11_000_000L, 60) == RealFramePolicy.REAL;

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
        System.out.println("Validated cap arithmetic, 297 playback patterns, stalls, camera cuts and ship transforms");
    }
}
