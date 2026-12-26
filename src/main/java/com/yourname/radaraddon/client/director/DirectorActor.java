package com.yourname.radaraddon.client.director;

import com.google.gson.JsonObject;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import static com.yourname.radaraddon.client.director.DirectorJson.*;

/** pos is world-space. pivot is in the shipyard. Never interpolate across different IDs. */
record DirectorActor(String id, String kind, String type, Vec3 pos, float yaw, float pitch, float roll,
                     Vec3 vel, Quaterniond quat, Vec3 pivot, Vec3 scale) {
    private static final Vec3 UNIT = new Vec3(1, 1, 1);

    static DirectorActor read(JsonObject a) {
        float yaw = (float) number(a, "yaw", -1e8, 1e8, 0);
        float pitch = (float) number(a, "pitch", -1e8, 1e8, 0);
        float roll = (float) number(a, "roll", -1e8, 1e8, 0);
        Vec3 scale = a.has("scale") ? vector(a, "scale", 1024) : UNIT;
        check(scale.x > 0 && scale.y > 0 && scale.z > 0, "scale");
        return new DirectorActor(text(a, "id"), text(a, "kind"), a.has("type") ? text(a, "type") : "",
                vector(a, "pos", 30_000_000), yaw, pitch, roll,
                a.has("vel") ? vector(a, "vel", 1e7) : Vec3.ZERO, rotation(a, yaw, pitch, roll),
                a.has("pivot") ? vector(a, "pivot", 1e8) : Vec3.ZERO, scale);
    }

    DirectorActor interpolate(DirectorActor b, double alpha) {
        if (b == null || alpha <= 0 || b == this || !b.kind.equals(kind)) return this;
        return new DirectorActor(id, kind, type, pos.lerp(b.pos, alpha),
                angle(yaw, b.yaw, alpha), angle(pitch, b.pitch, alpha), angle(roll, b.roll, alpha),
                vel.lerp(b.vel, alpha), new Quaterniond(quat).slerp(b.quat, alpha).normalize(),
                pivot.lerp(b.pivot, alpha), scale.lerp(b.scale, alpha));
    }

    Vec3 offset(Vec3 local) {
        Vector3d v = quat.transform(new Vector3d(local.x, local.y, local.z));
        return new Vec3(v.x, v.y, v.z);
    }

    /** Entity positions are feet. Starting a spread ray there clips into the supporting block. */
    Vec3 focus() {
        return switch (kind) {
            case "player" -> pos.add(0, 1.25, 0);
            case "living" -> pos.add(0, 1, 0);
            case "vehicle" -> pos.add(0, .55, 0);
            default -> pos;
        };
    }

    static float angle(float a, float b, double amount) {
        return (float) (a + Math.IEEEremainder((double) b - a, 360) * amount);
    }
}
