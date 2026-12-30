package com.yourname.radaraddon.siren;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class DiveSirenTest {
    private static final DiveSirenConfig AUTO = DiveSirenConfig.DEFAULT;

    private static void fly(DiveSirenRotor rotor, double speed, double angle, int ticks) {
        double a = Math.toRadians(angle);
        for (int i = 0; i < ticks; i++) rotor.step(AUTO, false, speed * Math.cos(a), -speed * Math.sin(a), 0);
    }

    private static void report(DiveSirenRotor rotor, int tick) {
        System.out.printf(java.util.Locale.ROOT, "t=%3d  V=%4.1f  angle=%5.1f  spool=%.5f  pitch=%.5f%n",
                tick, rotor.speed, rotor.angle, rotor.spool, .58 + .52 * rotor.spool);
    }

    @Test public void diveLevelClimb() {
        var rotor = new DiveSirenRotor();
        fly(rotor, 60, 0, 100);
        assertEquals(0, rotor.spool, 0);
        report(rotor, 0);
        for (int t = 1; t <= 140; t++) {
            double before = rotor.spool;
            fly(rotor, 60, t <= 40 ? 30 : t <= 60 ? 0 : -15, 1);
            assertTrue(rotor.spool >= 0 && rotor.spool <= 1);
            if (t < 4) assertEquals(0, rotor.spool, 0);
            else if (t <= 40) assertTrue(rotor.spool > before);
            else if (rotor.spool > 0) assertEquals(before * Math.exp(t <= 60 ? -1.0/38 : -1.0/20), rotor.spool, 1e-6);
            else assertTrue(before < .016);
            if (t == 40) assertEquals(.84375 * (1 - Math.exp(-37.0/11)), rotor.spool, 1e-6);
            if (t == 4 || t == 41 || t == 61 || t % 20 == 0) report(rotor, t);
        }
        assertEquals(0, rotor.spool, 0);
    }

    @Test public void hysteresisAndInhibition() {
        var r = new DiveSirenRotor();
        fly(r, 60, 30, 3);
        fly(r, 60, 19, 1);
        fly(r, 60, 30, 3);
        assertEquals(0, r.spool, 0);
        fly(r, 60, 30, 1);
        assertTrue(r.spool > 0);
        fly(r, 60, 19, 200);
        assertTrue(r.spool > .09);
        fly(r, 60, 13, 200);
        assertEquals(0, r.spool, 0);
        fly(r, 60, 40, 100);
        fly(r, 32, 40, 100);
        assertTrue(r.spool > .09);
        fly(r, 29, 40, 200);
        assertEquals(0, r.spool, 0);
        var speed = new DiveSirenConfig(35, 20, DiveSirenMode.SPEED_ONLY, AUTO.style(), 1);
        for (int i = 0; i < 90; i++) r.step(speed, false, 0, 0, 60);
        assertTrue(r.spool > .99);
        r.step(speed, true, 60, 0, 0);
        assertTrue(r.spool > .95 && r.spool < .99);
        var off = new DiveSirenConfig(35, 20, DiveSirenMode.DISABLED, AUTO.style(), 1);
        for (int i = 0; i < 200; i++) r.step(off, false, 0, -60, 0);
        assertEquals(0, r.spool, 0);
        r.step(AUTO, false, 0, 0, 0);
        assertEquals(0, r.angle, 0);
    }

    @Test public void clientVelocityRejectsShortOutliersAndBoundsRealChanges() {
        var filter = new DiveSirenVelocity();
        var steady = new Vec3(40, -30, 0);
        assertEquals(steady, filter.step(steady));
        assertEquals(new Vec3(41.5, -30, 0), filter.step(steady.add(10, 0, 0)));
        filter.reset();
        assertEquals(steady, filter.step(steady));
        Vec3 jump = new Vec3(-80, 60, 0);
        assertEquals(steady, filter.step(jump));
        assertEquals(steady, filter.step(jump));
        Vec3 last = filter.step(jump);
        assertEquals(6, last.distanceTo(steady), 1e-9);
        for (int i = 0; i < 160; i++) {
            Vec3 next = filter.step(jump);
            assertTrue(next.distanceTo(last) <= 6 + 1e-9);
            last = next;
        }
        assertEquals(jump, last);
    }

    @Test public void clientRotorCoastsOnlyOnSustainedLossOrExplicitInhibition() {
        var r = new DiveSirenRotor();
        var reference = new DiveSirenRotor();
        Vec3 dive = new Vec3(32, -20, 0);
        assertFalse(r.stepClient(AUTO, false, null));
        for (int i = 0; i < 15; i++) {
            assertTrue(r.stepClient(AUTO, false, dive));
            reference.step(AUTO, false, dive.x, dive.y, dive.z);
        }
        assertTrue(r.spool > 0);
        for (var bad : new Vec3[]{Vec3.ZERO, null, new Vec3(0, 200, 0), new Vec3(Double.NaN, 0, 0)}) {
            for (var sample : new Vec3[]{bad, bad, dive}) {
                assertTrue(r.stepClient(AUTO, false, sample));
                reference.step(AUTO, false, dive.x, dive.y, dive.z);
                assertEquals(reference.speed, r.speed, 1e-9);
                assertEquals(reference.spool, r.spool, 1e-6);
            }
        }
        float before = r.spool;
        assertTrue(r.stepClient(AUTO, true, null));
        assertTrue(r.spool < before);
        assertTrue(r.stepClient(AUTO, false, null));
        assertFalse(r.stepClient(AUTO, false, null));
        assertEquals(0, r.speed, 0);
        assertTrue(r.spool > 0);
        for (int i = 0; i < 200; i++) r.stepClient(AUTO, false, null);
        assertEquals(0, r.spool, 0);
        assertTrue(r.stepClient(AUTO, false, new Vec3(60, 0, 0)));
        assertEquals(60, r.speed, 0);
        assertEquals(0, r.spool, 0);
    }

    @Test public void clientRetainsSpeedHysteresisAndAcceptsARealStop() {
        var r = new DiveSirenRotor();
        var speed = new DiveSirenConfig(35, 20, DiveSirenMode.SPEED_ONLY, AUTO.style(), 1);
        r.stepClient(speed, false, new Vec3(36, 0, 0));
        for (int i = 0; i < 200; i++) r.stepClient(speed, false, new Vec3(32, 0, 0));
        assertTrue(r.spool > .09);
        for (int i = 0; i < 200; i++) r.stepClient(speed, false, new Vec3(29, 0, 0));
        assertEquals(0, r.spool, 0);
        for (int i = 0; i < 100; i++) r.stepClient(speed, false, new Vec3(60, 0, 0));
        assertTrue(r.spool > .99);
        for (int i = 0; i < 200; i++) r.stepClient(speed, false, Vec3.ZERO);
        assertEquals(0, r.spool, 0);
        assertEquals(0, r.speed, 0);
    }

    @Test public void groupNeverSumsGains() {
        var g = new DiveSirenGroup();
        g.add(0,0,0,.01f,1);
        assertEquals(0, g.count);
        g.add(-4,2,1,.7f,1.5f);
        g.add(4,2,1,.9f,1);
        assertEquals(.9, g.spool, 1e-6);
        assertEquals(0, g.x / g.count, 0);
        assertEquals(1 / Math.sqrt(2), g.gain(), 1e-6);
        g.clear();
        assertEquals(0, g.count);
        assertEquals(0, g.gain(), 0);
        assertEquals(0, g.spool, 0);
    }

    @Test public void configurationAndWireFormat() {
        assertEquals(AUTO, DiveSirenConfig.read(new CompoundTag()));
        var c = new DiveSirenConfig(234, -1, DiveSirenMode.SPEED_ONLY, DiveSirenStyle.WING_POD, 2);
        assertEquals(200, c.triggerSpeedMps());
        assertEquals(5, c.diveAngleDeg());
        assertEquals(1.5, c.volumeScale(), 0);
        assertEquals(1, new DiveSirenConfig(35,20,AUTO.mode(),AUTO.style(),Float.NaN).volumeScale(),0);
        var tag = new CompoundTag();
        c.save(tag);
        assertEquals(c, DiveSirenConfig.read(tag));
        var world = new ResourceLocation("radaraddon", "test");
        var setting = new DiveSirenSetting(world, new BlockPos(-530, 98, 5090), c);
        var packet = new DiveSirenState(world, 51442009, new Vec3(-52,80,10), new Vec3(52,-30,0), .86f, .66f);
        var b = new FriendlyByteBuf(Unpooled.buffer());
        try {
            DiveSirenSetting.encode(setting, b);
            DiveSirenState.encode(packet, b);
            assertEquals(setting, DiveSirenSetting.decode(b));
            assertEquals(packet, DiveSirenState.decode(b));
            assertEquals(0, b.readableBytes());
        } finally {
            b.release();
        }
    }
}
