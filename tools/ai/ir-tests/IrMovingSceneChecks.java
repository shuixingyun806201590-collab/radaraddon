import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.guidance.aam.IrCaptureRules;
import com.yourname.radaraddon.guidance.aam.IrHeatIndex;
import com.yourname.radaraddon.radar.AirTargetCheck;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.guidance.aam.IrLaunchCueService;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import net.minecraft.core.BlockPos;
import com.yourname.radaraddon.guidance.ir.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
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

    private enum Target { AIR, FRIEND, SELF, GROUND, OCCLUDED, LOW_FLYING }

    private static void rackRange(byte kind, double distance, double angle, double heat, Target condition, boolean expected) {
        var rack = new BlockPos();
        var carrier = new VsPhysics.Hull(7, LEVEL.dimension());
        var aircraft = new VsPhysics.Hull(42, LEVEL.dimension());
        IrRackSeeker.clear();
        IrSceneShips.clear();
        LEVEL.tick += 20;
        RackVsLaunch.bore = FORWARD;
        RackVsLaunch.origin = new Vec3(0, 280, 0);
        carrier.position = RackVsLaunch.origin;
        double radians = Math.toRadians(angle);
        Vec3 direction = new Vec3(Math.sin(radians), 0, Math.cos(radians));
        if (condition == Target.LOW_FLYING) {
            RackVsLaunch.bore = new Vec3(0, -.1, Math.sqrt(.99));
            RackVsLaunch.origin = new Vec3(0, 75 + .1 * distance, 0);
            direction = RackVsLaunch.bore;
        }
        aircraft.position = RackVsLaunch.origin.add(direction.scale(distance));
        if (condition == Target.SELF) carrier.position = aircraft.position;
        VsPhysics.members = condition == Target.SELF ? List.of(carrier) : List.of(aircraft, carrier);
        IrHeatIndex.heat = heat;
        IffRegistry.friendId = condition == Target.FRIEND ? 42 : 0;
        AirTargetCheck.surfaceId = condition == Target.GROUND ? 42 : 0;
        SensorScanOps.clear = condition != Target.OCCLUDED;

        var first = IrLaunchCueService.observeView(LEVEL, null, rack, rack, 0, true, kind);
        LEVEL.tick += 2;
        var second = IrLaunchCueService.observeView(LEVEL, null, rack, rack, 0, true, kind);
        var fireCheck = IrLaunchCueService.evaluate(LEVEL, null, rack, rack, 0, 0, true, true, kind);
        String name = kind + " d=" + distance + " bearing=" + angle + " heat=" + heat + " " + condition;
        check(!first.captured(), "two observations required " + name);
        check(second.captured() == expected && (!expected || second.cue.shipId == 42), "HUD capture " + name);
        check(fireCheck.captured() == expected && (!expected || fireCheck.targetId == 42), "rack handoff " + name);

        if (kind == 88 && expected) {
            check(!IrLaunchCueService.evaluate(LEVEL, null, rack, rack, 0, 0, true, true, (byte)13).captured(),
                    "a new tier cannot consume the last capture " + name);
            check(!IrLaunchCueService.observeView(LEVEL, null, rack, rack, 0, true, (byte)16).captured(),
                    "reloading cannot skip warm-up " + name);
        }
        IrHeatIndex.heat = IrSignature.JET;
        IffRegistry.friendId = 0;
        AirTargetCheck.surfaceId = 0;
        SensorScanOps.clear = true;
        RackVsLaunch.bore = FORWARD;
    }

    private static void movingRackCircle(byte kind) {
        // Search at the left edge with an off-axis cue; then turn the actual rack to the right.
        // No old cue or old optical axis should exclude the right edge of the new large circle.
        IrRackSeeker.clear();
        IrSceneShips.clear();
        var rack = new BlockPos();
        var carrier = new VsPhysics.Hull(7, LEVEL.dimension());
        var marker = new VsPhysics.Hull(22, LEVEL.dimension());
        RackVsLaunch.origin = new Vec3(0,280,0);
        carrier.position = RackVsLaunch.origin;
        marker.position = RackVsLaunch.origin.add(-2000,0,2100);
        VsPhysics.members = List.of(carrier, marker);
        for (int i = 0; i < 15; i++) {
            LEVEL.tick += 2;
            IrLaunchCueService.observeView(LEVEL, null, rack, rack, 22, true, kind);
        }
        var target = new VsPhysics.Hull(42, LEVEL.dimension());
        double a = Math.toRadians(kind == 13 ? 23 : kind == 16 ? 41 : 54);
        double edge = kind == 13 ? 990 : kind == 16 ? 1390 : 1590;
        RackVsLaunch.bore = new Vec3(1,0,0);
        target.position = RackVsLaunch.origin.add(edge * Math.cos(a),0,edge * Math.sin(a));
        VsPhysics.members = List.of(carrier, marker, target);
        IrRackView seen = null;
        for (int i = 0; i < 2; i++) {
            LEVEL.tick += 2;
            seen = IrLaunchCueService.observeView(LEVEL, null, rack, rack, 22, true, kind);
        }
        check(seen.captured() && seen.cue.shipId == 42, "turned rack captures same-tick in-circle hull " + kind);
        RackVsLaunch.bore = FORWARD;
    }

    private static void avoidOwnAndFriendlyShips(byte kind) {
        IrRackSeeker.clear();
        IrSceneShips.clear();
        LEVEL.tick += 20;
        var rack = new BlockPos();
        RackVsLaunch.origin = new Vec3(0, 280, 0);
        RackVsLaunch.bore = FORWARD;
        var carrier = new VsPhysics.Hull(7, LEVEL.dimension());
        carrier.position = RackVsLaunch.origin;
        var flap = new VsPhysics.Hull(8, LEVEL.dimension());
        flap.position = carrier.position.add(0, 0, 15);
        var hulls = new ArrayList<>(List.of(carrier, flap));
        for (int i = 0; i < 10; i++) {
            var friendly = new VsPhysics.Hull(100 + i, LEVEL.dimension());
            friendly.position = carrier.position.add(0, 0, 60 + i);
            hulls.add(friendly);
        }
        VsPhysics.members = hulls;
        IrRackView view = null;
        for (int i = 0; i < 3; i++) {
            LEVEL.tick += 2;
            view = IrLaunchCueService.observeView(LEVEL, null, rack, rack, 0, true, kind);
        }
        check(view.code == IrCaptureRules.FRIEND && !view.captured(), "friendly-only report excludes own flap " + kind);
        var enemy = new VsPhysics.Hull(42, LEVEL.dimension());
        enemy.position = carrier.position.add(350, 0, 900);
        hulls.add(enemy);
        for (int i = 0; i < 2; i++) {
            LEVEL.tick += 2;
            view = IrLaunchCueService.observeView(LEVEL, null, rack, rack, 0, true, kind);
        }
        check(view.captured() && view.cue.shipId == 42, "ten nearby friends and own flap reveal eligible enemy " + kind);
    }

    private static void rackCases() {
        for (byte kind : new byte[]{13, 16, 88}) {
            for (double heat : new double[]{0, IrSignature.JET}) {
                int range = kind == 13 ? 1000 : kind == 16 ? 1400 : 1600;
                int half = kind == 13 ? 24 : kind == 16 ? 42 : 55;
                rackRange(kind, 600, 32, heat, Target.AIR, kind != 13);
                rackRange(kind, 800, 50, heat, Target.AIR, kind == 88);
                rackRange(kind, range - 1, .1 - half, heat, Target.AIR, true);
                rackRange(kind, range, 0, heat, Target.AIR, true);
                rackRange(kind, range, half, heat, Target.AIR, true);
                rackRange(kind, range + 1, 0, heat, Target.AIR, false);
                rackRange(kind, 900, half + .1, heat, Target.AIR, false);
                // At the tier 2 and 3 limits the single-engine floor after clutter falls below threshold.
                rackRange(kind, range, 0, heat, Target.LOW_FLYING, kind == 13);
                rackRange(kind, range - 100, 0, heat, Target.LOW_FLYING, true);
            }
            for (Target target : new Target[]{Target.SELF, Target.FRIEND, Target.GROUND, Target.OCCLUDED}) {
                rackRange(kind, 700, 0, IrSignature.JET, target, false);
            }
            movingRackCircle(kind);
            avoidOwnAndFriendlyShips(kind);
        }
    }

    public static void main(String[] args) {
        soloHighSpeed(new Vec3(400, 0, 0));
        soloHighSpeed(new Vec3(0, 0, 1000));
        flight(0);
        flight(200);
        flight(400);
        flight(1000);
        workPerTick();
        rackCases();
        System.out.printf("%d/%d assertions passed%n", checks - failures, checks);
        if (failures != 0) System.exit(1);
    }
}
