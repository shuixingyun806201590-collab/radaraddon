package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import net.minecraft.world.phys.Vec3;

/** One native main weapon; the controller owns perception and the final friendly-fire gate. */
interface GroundGuardGun {
    boolean available();
    boolean manual();
    void aim(GroundIfvTarget target);
    void idle();
    Vec3 muzzle();
    Vec3[] path();
    boolean hasSolution();
    boolean ready();
    boolean fire();
    void release();
    String status();
}
