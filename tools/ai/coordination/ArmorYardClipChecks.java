package com.yourname.radaraddon.vs2;

import java.lang.reflect.Method;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Exercise the actual 1.20.1 clipper before making any chunk readiness query. */
public final class ArmorYardClipChecks {
    public static void main(String[] args) throws ReflectiveOperationException {
        Method clip = WorldShipRayClip.class.getDeclaredMethod("clipSegmentToBox", Vec3.class, Vec3.class, AABB.class);
        clip.setAccessible(true);
        int checks = 0;
        for (int x : new int[] {0, -14000000, 14000000}) {
            Vec3 center = new Vec3(x + 8, 64, 8);
            AABB hull = new AABB(center.add(-6,-2,-6), center.add(6,2,6));
            for (int distance : new int[] {12, 81, 300, 318, 384}) {
                for (int i = 0; i < 16; i++) {
                    Vec3 direction = new Vec3(Math.cos(i * Math.PI / 8), 0, Math.sin(i * Math.PI / 8));
                    Vec3 out = center.add(direction.scale(distance));
                    Vec3 opposite = center.subtract(direction.scale(distance));
                    Vec3[] incoming = (Vec3[]) clip.invoke(null, out, center, hull);
                    Vec3[] outgoing = (Vec3[]) clip.invoke(null, center, out, hull);
                    Vec3[] through = (Vec3[]) clip.invoke(null, out, opposite, hull);
                    if (incoming == null || outgoing == null || through == null
                            || !incoming[1].equals(center) || !outgoing[0].equals(center)
                            || !hull.inflate(.051).contains(incoming[0]) || hull.contains(incoming[0])
                            || incoming[0].distanceTo(outgoing[1]) > 1e-6
                            || incoming[0].distanceTo(through[0]) > 1e-6 || !hull.inflate(.051).contains(through[1]))
                        throw new AssertionError("outside point remained in yard query " + out + " to " + center);
                    checks++;
                }
            }
            Vec3 inside = center.add(1,0,0);
            Vec3[] both = (Vec3[]) clip.invoke(null, center, inside, hull);
            if (!both[0].equals(center) || !both[1].equals(inside)
                    || clip.invoke(null, center.add(-300,3,0), center.add(300,3,0), hull) != null)
                throw new AssertionError("internal or missed segment");
            checks += 2;
        }
        System.out.println(checks + " shipyard segment checks passed");
    }
}
