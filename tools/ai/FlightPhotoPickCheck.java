package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.eo.OpticalTargetRef;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Offline checks using the real cone, candidate identity and Minecraft vectors. No world or renderer needed. */
public final class FlightPhotoPickCheck {
    private static int checks;
    private static void check(boolean pass) {
        if (!pass) throw new AssertionError("FlightPhotoPick check " + (checks + 1));
        ++checks;
    }

    public static void main(String[] args) {
        Vec3 eye = new Vec3(20, 80, -40), z = new Vec3(0, 0, 1);
        FlightPhotoPickCone wide = new FlightPhotoPickCone(eye, z, 1);
        FlightPhotoPickCone zoom = new FlightPhotoPickCone(eye, z, 4);
        check(wide.score(eye) == Double.POSITIVE_INFINITY);
        check(wide.score(eye.add(0, 0, -10)) == Double.POSITIVE_INFINITY);
        check(wide.score(eye.add(0, 0, 2.99)) == Double.POSITIVE_INFINITY);
        check(wide.score(eye.add(0, 0, 3)) == 0);
        check(wide.score(eye.add(0, 0, 5000)) == 0);
        check(wide.score(eye.add(0, 0, 5000.01)) == Double.POSITIVE_INFINITY);
        check(Double.isFinite(wide.score(eye.add(60, 0, 4900))));
        check(!Double.isFinite(wide.score(eye.add(60.01, 0, 4900))));
        check(Double.isFinite(wide.score(eye.add(120, 0, 4900), true)));
        check(!Double.isFinite(wide.score(eye.add(174, 0, 4900), true)));
        check(!Double.isFinite(zoom.score(eye.add(120, 0, 4900), true)));
        check(!Double.isFinite(wide.score(eye.add(120, 0, 5000), true)));
        check(!Double.isFinite(wide.score(eye.add(Double.NaN, 0, 30))));
        check(Double.isFinite(wide.score(eye.add(3.49, 0, 100))));
        check(!Double.isFinite(wide.score(eye.add(0, -3.50, 100))));
        check(!Double.isFinite(zoom.score(eye.add(0, 1, 100))));
        check(Double.isFinite(zoom.score(eye.add(.87, 0, 100))));
        check(wide.score(eye.add(1, 0, 100)) == wide.score(eye.add(0, -2, 200)));
        for (int n : new int[]{3, 2, 1, 4, 0}) {
            FlightPhotoPick p = new FlightPhotoPick(n + 1, null, -1, eye.add(n, 0, 100));
            wide.offer(p, wide.score(p.point()));
        }
        for (int i = 0; i < 3; ++i) check(wide.best[i].shipId() == i + 1);
        wide.offer(wide.best[0], 0);
        check(wide.best[1].shipId() == 2 && wide.best[2].shipId() == 3);
        var dim = new ResourceLocation("minecraft", "overworld");
        UUID id = new UUID(1, 2), other = new UUID(1, 3);
        FlightPhotoPick hull = wide.best[0];
        FlightPhotoPick mob = new FlightPhotoPick(0, id, 5, eye);
        FlightPhotoPick ground = new FlightPhotoPick(0, null, -1, eye);
        check(!hull.area() && !mob.area() && ground.area());
        check(!hull.same(mob) && !ground.same(mob) && !ground.same(null));
        check(hull.matches(OpticalTargetRef.ship(dim, 1, eye)));
        check(!hull.matches(OpticalTargetRef.ship(dim, 2, hull.point())));
        check(mob.matches(OpticalTargetRef.entity(dim, id, Vec3.ZERO)));
        check(!mob.matches(OpticalTargetRef.entity(dim, other, Vec3.ZERO)));
        check(!mob.matches(OpticalTargetRef.munition(dim, id, Vec3.ZERO)));
        check(!mob.same(new FlightPhotoPick(0, other, 5, eye)));
        check(mob.same(new FlightPhotoPick(0, id, 7, eye.add(0, 0, 40))));
        check(!ground.matches(OpticalTargetRef.ship(dim, 1, eye)));
        check(ground.matches(OpticalTargetRef.world(dim, eye.add(0, 0, 2))));
        check(!ground.matches(OpticalTargetRef.world(dim, eye.add(0, 0, 2.001))));
        check(!ground.matches(null) && !mob.matches(null));
        check(FlightPhotoPick.pick(null, eye, z, 0, 1) == null);
        check(mob.sample(null, eye, 1) == null);
        System.out.println("FlightPhotoPick PASS " + checks + " cone, order, range, UUID, hull, AREA and teardown checks");
    }
}
