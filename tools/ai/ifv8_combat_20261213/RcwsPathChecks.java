package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.rcws.GunPodBallistics;
import com.yourname.radaraddon.rcws.GunPodCbc;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.reflect.Field;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import sun.misc.Unsafe;

/** Real MC classes with a controlled ServerLevel subclass; no Minecraft/Forge type replacement. */
public final class RcwsPathChecks {
    static int checks;
    static RcwsStationBlockEntity station;

    static void expect(boolean pass, String message) {
        checks++;
        if (!pass) throw new AssertionError(message);
    }

    static void near(double value, double expected, String message) {
        expect(Math.abs(value - expected) < 1.0e-8, message + ": " + value + " != " + expected);
    }

    public static final class TestLevel extends ServerLevel {
        // Never invoked: a native world/server is deliberately not started by this bounded check.
        TestLevel() { super(null, null, null, null, Level.OVERWORLD, null, null, false, 0L, java.util.List.of(), false, null); }
        @Override public boolean isLoaded(BlockPos pos) { return true; }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return station; }
    }

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        Field field = Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        Unsafe unsafe = (Unsafe) field.get(null);
        TestLevel level = (TestLevel) unsafe.allocateInstance(TestLevel.class);
        station = (RcwsStationBlockEntity) unsafe.allocateInstance(RcwsStationBlockEntity.class);
        VsPhysics.TEST_SHIP = new Object();
        VS2ReflectionHelper.TEST_YARD = level;
        RcwsStationBlockEntity.TEST_MUZZLE = new Vec3(10, 60, -4);
        RcwsStationBlockEntity.TEST_LOOK = new Vec3(0, 0, 2); // normalization must not double the muzzle offset/speed
        GunPodCbc.TEST_VELOCITY = new Vec3(1, .5, -.25);
        GroundRcwsGun gun = new GroundRcwsGun(level, 73, BlockPos.ZERO);
        gun.sol = true;
        gun.flightTicks = 1;
        Vec3[] path = gun.firePath();
        expect(path != null && path.length == 2, "one-tick shot should have one safety segment");
        expect(path[0] == RcwsStationBlockEntity.TEST_MUZZLE, "safety segment must cover muzzle-to-spawn gap");
        // Native CBC one-tick fixture: spawn=(10,60,-3.55), v=(1,.5,9.75),
        // force=(-.01,-.03,-.0975), position += v + force/2.
        near(path[1].x, 10.995, "mother-ship sideways velocity omitted");
        near(path[1].y, 60.485, "mother-ship vertical velocity/gravity mismatch");
        near(path[1].z, 6.15125, "native 0.45 spawn offset/forward velocity mismatch");
        gun.flightTicks = GunPodBallistics.LIFE;
        path = gun.firePath();
        expect(path != null && path.length == 9, "safety path exceeds eight-segment bound");
        for (Vec3 p : path) expect(Double.isFinite(p.x) && Double.isFinite(p.y) && Double.isFinite(p.z), "non-finite safety path");
        for (double time : new double[] {0, -1, Double.NaN, Double.POSITIVE_INFINITY, GunPodBallistics.LIFE + 1}) {
            gun.flightTicks = time;
            expect(gun.firePath() == null, "invalid time authorized a path: " + time);
        }
        gun.flightTicks = 1;
        gun.range = 1;
        near(gun.fireRayEnd().z, 4.0, "native minimum-eight-metre veto range differs");
        gun.ceaseFire();
        expect(!gun.hasSolution() && gun.firePath() == null, "ceaseFire retains a ballistic authorization");
        System.out.println("{\"suite\":\"production-rcws-path\",\"checks\":" + checks + ",\"status\":\"PASS\"}");
    }
}
