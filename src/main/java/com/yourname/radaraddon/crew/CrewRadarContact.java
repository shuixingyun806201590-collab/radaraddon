package com.yourname.radaraddon.crew;

import net.minecraft.world.phys.Vec3;

/** A measured return, never a live lookup by target id. Velocity is in blocks/second. */
public record CrewRadarContact(long id, Vec3 position, Vec3 velocity, boolean friend, long seenAt) {
    public Vec3 predict(long now) {
        return position.add(velocity.scale(Math.max(0,Math.min(20,now-seenAt))/20.0));
    }
    public boolean fresh(long now,int age) { return now>=seenAt && now-seenAt<=age; }
}
