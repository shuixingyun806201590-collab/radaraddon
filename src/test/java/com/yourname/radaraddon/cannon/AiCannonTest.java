package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.ai.AiNoseGun;
import com.yourname.radaraddon.ai.tac.GaBallistics;
import com.yourname.radaraddon.ai.tac.TacV;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.junit.Test;
import static org.junit.Assert.*;

public class AiCannonTest {
    private static final Vec3 AXIS = new Vec3(0,0,1), RIGHT = new Vec3(-1,0,0);

    @Test public void unlimitedBeltsAndOneVolleyPerTick() {
        var manager = new AutocannonBallisticsManager(null);
        var random = RandomSource.create(43);
        for (var gun : new AircraftCannonProfile[]{AircraftCannonProfile.TWIN, AircraftCannonProfile.ROTARY_20}) {
            var pilot = new AiNoseGun(gun);
            pilot.virtual(true);
            var state = new AiCannonBridge();
            int total = 0, pulses = 0;
            for (int tick = 0; tick < 304; tick++) {
                int limit = tick == 0 ? 0 : tick <= 2 ? 1 : Integer.MAX_VALUE;
                var traces = state.volley(manager, random, tick, 71, gun, Vec3.ZERO, AXIS, RIGHT, limit);
                assertEquals(Math.min(2, limit), traces.size());
                if (traces.isEmpty()) continue;
                if (state.pulse(tick)) pulses++;
                assertTrue(state.volley(manager, random, tick, 71, gun, Vec3.ZERO, AXIS, RIGHT, limit).isEmpty());
                if (traces.size() == 2) assertTrue(traces.get(0).muzzle().distanceTo(traces.get(1).muzzle()) > .07);
                for (var t : traces) {
                    assertEquals(total++ % 2 == 0 ? CannonAmmo.HEI : CannonAmmo.API, t.ammo());
                    assertTrue(t.tracer());
                    assertEquals(gun == AircraftCannonProfile.TWIN ? 34 : 42, t.velocity().length(), 1e-8);
                    assertTrue(t.velocity().z > 0);
                }
            }
            assertEquals(604, total);
            assertEquals(101, pulses);
            assertTrue(pilot.ammoAvailable(null, null));
        }
    }

    @Test public void leadMatchesFlight() {
        assertEquals(AircraftCannonProfile.TWIN.speed(CannonAmmo.HEI), AiNoseGun.MUZZLE, 1e-9);
        assertEquals(.5, AiNoseGun.tofSec(Vec3.ZERO, AXIS.scale(340)), 1e-9);
        assertEquals(200 * CannonFlight.GRAVITY, AiNoseGun.DROP_K, 1e-9);
        for (var gun : new AircraftCannonProfile[]{AircraftCannonProfile.TWIN, AircraftCannonProfile.ROTARY_20}) {
            for (int range : new int[]{100, 270, 500, 600}) {
                int kind = gun == AircraftCannonProfile.TWIN ? GaBallistics.GUN : GaBallistics.ROTARY;
                double[] hit = new double[2];
                TacV d = GaBallistics.solve(kind, new TacV(0,60,0), new TacV(0,5,120),
                        new TacV(0,1,range), new TacV(24,0,0), hit);
                assertNotNull(d);
                Vec3 v = new Vec3(d.x,d.y,d.z).scale(gun.speed(CannonAmmo.API));
                Vec3 pos = new Vec3(0,60,0);
                for (int tick = 0; tick < hit[0]; tick++) {
                    pos = pos.add(v.scale(Math.min(1, hit[0]-tick)));
                    v = CannonFlight.velocity(gun, v);
                }
                assertTrue(pos.distanceTo(new Vec3(24 * hit[0] / 20, 1, range)) < .1);
            }
        }
    }
}
