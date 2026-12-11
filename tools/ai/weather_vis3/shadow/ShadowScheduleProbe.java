package com.yourname.radaraddon.dhground.client.cloud;

/** Diagnostic of the real schedule, not a replacement shadow implementation. */
public final class ShadowScheduleProbe {
    private static int scenarios;
    private static long frames;
    private static void scenario(int fps, double speed) {
        CloudGroundShadowPlan plan = new CloudGroundShadowPlan();
        boolean warmed = false;
        int publications = 0, missingAfterWarmup = 0, frontChangesDuringBack = 0;
        double fadeBefore = 0;
        int fadeRegressions = 0;
        for (int frame = 0; frame < 90 * fps; frame++) {
            double time = frame * 20.0 / fps;
            long tick = 10000 + (long)Math.floor(time);
            double partial = time - Math.floor(time);
            double seconds = time / 20.0;
            double x = -80000 + speed * seconds, z = 73000 - speed * seconds * .33;
            double angle = .10 + time * .00025;
            boolean wasReady = plan.ready();
            double oldX = plan.offsetX(0), oldZ = plan.offsetZ(0);
            int layer = plan.begin(x, 100, z, tick, partial, 63, angle);
            if (warmed && !plan.ready()) missingAfterWarmup++;
            if (layer >= 0) {
                boolean published = plan.complete(tick, partial);
                if (published) { publications++; warmed = true; }
                if (!published && wasReady && (plan.offsetX(0) != oldX || plan.offsetZ(0) != oldZ))
                    frontChangesDuringBack++;
            }
            double fade = plan.fade(tick, partial);
            if (warmed && fade + 1e-12 < fadeBefore) fadeRegressions++;
            fadeBefore = fade;
            frames++;
        }
        if (!warmed || missingAfterWarmup != 0 || frontChangesDuringBack != 0 || fadeRegressions != 0)
            throw new AssertionError("unexpected steady-state brightness reset at fps=" + fps + " speed=" + speed);
        scenarios++;
        System.out.println("{\"fps\":" + fps + ",\"speed_mps\":" + speed
            + ",\"seconds\":90,\"publications\":" + publications
            + ",\"unready_after_warmup\":" + missingAfterWarmup
            + ",\"front_changes_during_partial_generation\":" + frontChangesDuringBack
            + ",\"fade_regressions\":" + fadeRegressions + "}");
    }
    private static CloudGroundShadowPlan warm() {
        CloudGroundShadowPlan p = new CloudGroundShadowPlan();
        for (int i = 0; i < 8; i++) {
            if (p.begin(0,100,0,100,i*.1,63,.5) != i) throw new AssertionError("warm schedule");
            p.complete(100,i*.1);
        }
        if (!p.ready()) throw new AssertionError("warm front");
        return p;
    }
    public static void main(String[] args) {
        for (int fps : new int[]{10,15,30,60,144}) for (double speed : new double[]{0,160,1000}) scenario(fps,speed);
        CloudGroundShadowPlan p=warm();p.begin(6200,100,0,101,0,63,.5);
        if(p.ready())throw new AssertionError("large relocation must reject unrelated front");
        p=warm();p.begin(0,100,0,90,0,63,.5);
        if(p.ready())throw new AssertionError("time rollback must reject future front");
        p=warm();p.begin(0,100,0,181,0,63,.5);
        if(p.ready())throw new AssertionError("stale front must be rejected");
        p=warm();p.begin(0,100,0,101,0,63,2);
        if(p.ready())throw new AssertionError("night must disable sun shadow");
        System.out.println("{\"summary\":true,\"steady_scenarios\":"+scenarios+",\"frames\":"+frames+",\"expected_invalidations\":4,\"passed\":true}");
    }
}
