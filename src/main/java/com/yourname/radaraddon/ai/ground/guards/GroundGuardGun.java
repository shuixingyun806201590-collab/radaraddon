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
    default double aimError() { return Double.NaN; }
    default boolean loading() { return false; }
    boolean ready();
    boolean fire();
    default int readyBarrels() { return ready() ? 1 : 0; }
    default Vec3[] path(int barrel) { return path(); }
    default int fireBarrels(int mask) { return mask==1 && fire() ? 1 : 0; }
    void release();
    String status();
}
