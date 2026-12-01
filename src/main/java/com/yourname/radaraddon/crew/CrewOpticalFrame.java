package com.yourname.radaraddon.crew;

import net.minecraft.world.phys.Vec3;

/** Actual seeker origin and mount basis, in world coordinates (never a target observation). */
public record CrewOpticalFrame(Vec3 origin,Vec3 forward,Vec3 up) {
    public Vec3 direction(float yaw,float pitch) {
        double y=Math.toRadians(yaw),p=Math.toRadians(pitch);
        Vec3 right=forward.cross(up).normalize();
        return forward.scale(Math.cos(y)*Math.cos(p)).add(right.scale(Math.sin(y)*Math.cos(p)))
            .subtract(up.scale(Math.sin(p))).normalize();
    }
}
