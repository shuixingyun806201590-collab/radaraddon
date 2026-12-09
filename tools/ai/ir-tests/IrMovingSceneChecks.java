import com.yourname.radaraddon.guidance.aam.IrCaptureRules;
import com.yourname.radaraddon.guidance.aam.IrLaunchCueService;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.guidance.ir.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.List;

public final class IrMovingSceneChecks {
    private static final ServerLevel LEVEL = new ServerLevel();
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);
    private static int failures;
    private static int checks;

    private static void check(boolean result, String condition) {
        checks++;
        if (!result) {
            System.out.println("FAIL " + condition);
            failures++;
        }
    }

    private static void flight(double speed) {
        IrSceneShips.clear();
        IrRackSeeker.clear();
        BlockPos rack = new BlockPos();
        var target = new VsPhysics.Hull(42, LEVEL.dimension());
        var otherWorld = new VsPhysics.Hull(23, new net.minecraft.resources.ResourceKey<>());
        var carrier = new VsPhysics.Hull(7, LEVEL.dimension());
        VsPhysics.members = List.of(target, otherWorld, carrier);
        for (int frame = 0; frame < 36; frame++) {
            LEVEL.tick = 200 + frame * 2;
            boolean outside = frame >= 6 && frame < 16;
            boolean unloaded = frame >= 24 && frame < 32;
            double x = speed * frame / 10;
            Vec3 origin = new Vec3(x, 280, 0);
            for (var hull : VsPhysics.members) {
                hull.velocity = new Vec3(speed, 0, 0);
                hull.position = origin.add(0, 0, 120);
            }
            if (outside) target.position = origin.add(300, 0, 120);
            target.loaded = !unloaded;
            // Model asynchronous Minecraft cache refresh. Pose/identity in VS change every game tick.
            if (frame % 4 == 0) VsShipCache.update(LEVEL);
            var seen = IrSceneScan.scan(LEVEL, origin, FORWARD, 15, IrSeekerSpec.AAM, 7, null, true);
            var sample = IrSceneShips.get(LEVEL);
            check(sample == IrSceneShips.get(LEVEL), "snapshot reused at " + frame);
            check(seen.stream().noneMatch(h -> h.shipId == 23 || h.shipId == 7),
                    "exclude other world and carrier at " + frame);
            boolean expected = !outside && !unloaded;
            boolean present = seen.stream().anyMatch(h -> h.shipId == 42 && h.pos.distanceTo(target.position) < 1e-8);
            check(present == expected, "current position " + speed + " at frame " + frame);
            RackVsLaunch.origin = origin;
            var v = IrLaunchCueService.observeView(LEVEL, null, rack, rack, 42, true, (byte)13);
            if ((frame >= 1 && frame < 6) || (frame >= 17 && frame < 24) || frame >= 33)
                check(v.captured() && v.cue.shipId == 42, "acquire same hull " + speed + " at " + frame + ", " + v.detail);
            if (frame == 15 || frame == 31)
                check(v.code == IrCaptureRules.NONE, "signal lost while absent at " + frame + ", " + v.detail);
        }
    }

    private static void soloHighSpeed(Vec3 velocity) {
        IrRackSeeker.clear();
        IrSceneShips.clear();
        var target = new VsPhysics.Hull(42, LEVEL.dimension());
        target.position = new Vec3(0, 280, 120);
        target.velocity = velocity;
        VsPhysics.members = List.of(target);
        LEVEL.tick = 400;
        VsShipCache.update(LEVEL);
        BlockPos rack = new BlockPos();
        for (int elapsed : new int[]{4, 6}) {
            LEVEL.tick = 400 + elapsed;
            RackVsLaunch.origin = new Vec3(0, 280, 0).add(velocity.scale(elapsed / 20.0));
            target.position = RackVsLaunch.origin.add(0, 0, 120);
            var v = IrLaunchCueService.observeView(LEVEL, null, rack, rack, 0, true, (byte)13);
            System.out.println("solo speed=" + Math.round(velocity.length()) + " age=" + elapsed + " reply=" + v.detail);
            check(elapsed == 4 ? v.code == IrCaptureRules.WARMUP : v.captured() && v.cue.shipId == 42,
                    "first observation at cruise followed by second confirmation");
        }
    }

    private static void workPerTick() {
        IrSceneShips.clear();
        VsPhysics.loadedReads = VsPhysics.widthReads = VsPhysics.velocityReads = 0;
        var members = new java.util.ArrayList<VsPhysics.Hull>();
        for (int i = 0; i <= 64; i++) {
            var hull = new VsPhysics.Hull(i + 1, LEVEL.dimension());
            hull.position = new Vec3(0, 280, i == 0 ? 120 : 2000 + i);
            members.add(hull);
        }
        VsPhysics.members = members;
        LEVEL.tick = 900;
        for (int observer = 0; observer < 8; observer++) {
            IrSceneScan.scan(LEVEL, new Vec3(0, 280, 0), FORWARD, 15, IrSeekerSpec.AAM, 0, null, true);
        }
        check(VsPhysics.loadedReads == 1, "eight observers share one loaded collection");
        check(VsPhysics.widthReads == 0, "out-of-range and in-cone hulls require no broadphase width reads");
        check(VsPhysics.velocityReads == 1, "64 distant hulls skip velocity and near hull sampled only once");
    }

    public static void main(String[] args) {
        soloHighSpeed(new Vec3(400, 0, 0));
        soloHighSpeed(new Vec3(0, 0, 1000));
        flight(0);
        flight(200);
        flight(400);
        flight(1000);
        workPerTick();
        System.out.printf("%d/%d assertions passed%n", checks - failures, checks);
        if (failures != 0) System.exit(1);
    }
}
