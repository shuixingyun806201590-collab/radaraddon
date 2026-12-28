package com.yourname.radaraddon.logistics.lift;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** One blueprint-to-world transform for rendering, coarse culling, impact tests and distant poses. */
final class FreightPose {
    private FreightPose() {}

    static Quaternionf rotation(float nose, double yaw, double pitch, double bank) {
        return new Quaternionf().rotationYXZ((float) Math.toRadians(-yaw), (float) Math.toRadians(-pitch),
                (float) Math.toRadians(bank)).rotateY((float) Math.toRadians(nose));
    }

    static Vec3 transform(Quaternionf q, Vec3 v) {
        Vector3f p = q.transform((float) v.x, (float) v.y, (float) v.z, new Vector3f());
        return new Vec3(p.x, p.y, p.z);
    }

    static AABB bounds(Quaternionf q, AABB b, Vec3 center) {
        double x = b.getXsize() * .5, y = b.getYsize() * .5, z = b.getZsize() * .5;
        Vector3f a = q.positiveX(new Vector3f());
        Vector3f c = q.positiveY(new Vector3f());
        Vector3f d = q.positiveZ(new Vector3f());
        double bx = Math.abs(a.x) * x + Math.abs(a.y) * y + Math.abs(a.z) * z;
        double by = Math.abs(c.x) * x + Math.abs(c.y) * y + Math.abs(c.z) * z;
        double bz = Math.abs(d.x) * x + Math.abs(d.y) * y + Math.abs(d.z) * z;
        return AABB.ofSize(center, bx * 2, by * 2, bz * 2);
    }

    static boolean intersects(Quaternionf q, AABB local, Vec3 center, Vec3 point, Vec3 velocity, float radius) {
        // Filter AABB corner hits by casting the projectile's step through the local box.
        Quaternionf inverse = new Quaternionf(q).conjugate();
        Vec3 p = transform(inverse, point.subtract(center)).add(local.getCenter());
        Vec3 v = transform(inverse, velocity);
        AABB box = local.inflate(Math.min(2, radius));
        return box.contains(p) || box.clip(p.subtract(v), p.add(v)).isPresent();
    }
}
