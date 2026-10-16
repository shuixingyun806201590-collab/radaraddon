package com.yourname.radaraddon.bench;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public final class BenchSpawnPlan {
    private BenchSpawnPlan() {}

    public static List<BenchCraftPose> plan(BenchScenario scene, long seed) {
        Random rng = new Random(seed);
        List<BenchCraftPose> out = new ArrayList<>();
        addSide(out, scene.blue(), scene, rng);
        addSide(out, scene.red(), scene, rng);
        return List.copyOf(out);
    }

    private static void addSide(List<BenchCraftPose> out, BenchSideSpec side, BenchScenario scene, Random rng) {
        int n = 0;
        for (BenchUnitSpec spec : side.units()) {
            for (int i = 0; i < spec.count(); i++) {
                double x = side.ox() + n * side.sx();
                double y = side.oy() + n * side.sy();
                double z = side.oz() + n * side.sz();
                x += jitter(rng, scene.jitterPos());
                z += jitter(rng, scene.jitterPos());
                double h = side.headingDeg() + jitter(rng, scene.jitterHeadingDeg());
                out.add(new BenchCraftPose(side.team(), spec.unit(), x, y, z, h));
                n++;
            }
        }
        // W3：舰船排在本队飞机之后，沿用同一 spacing 序号；没有 ships 时随机数序列与 EW-11 完全相同。
        for (BenchShipSpec spec : side.ships()) {
            for (int i = 0; i < spec.count(); i++) {
                double x = side.ox() + n * side.sx();
                double y = side.oy() + n * side.sy();
                double z = side.oz() + n * side.sz();
                x += jitter(rng, scene.jitterPos());
                z += jitter(rng, scene.jitterPos());
                double h = side.headingDeg() + jitter(rng, scene.jitterHeadingDeg());
                out.add(new BenchCraftPose(side.team(), spec.key(), x, y, z, h, true));
                n++;
            }
        }
    }

    private static double jitter(Random rng, double mag) {
        if (mag <= 0) return 0;
        return (rng.nextDouble() * 2.0 - 1.0) * mag;
    }
}
