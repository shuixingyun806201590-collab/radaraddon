package com.yourname.radaraddon.crane.rig;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Sample the base once per tick. Parts stay in the same shipyard frame as their host:
 * VS supplies the world transform for both collision and rendering. */
public final class CranePartMotion {
    private long tick;
    private Vec3 previous;

    public boolean resync(Level level,BlockPos pos) {
        if (!VsPhysics.isShipyardBlock(level,pos)) return false;
        Object ship=VsPhysics.shipAt(level,pos);
        Vec3 now=VsPhysics.pointToWorld(ship,Vec3.atCenterOf(pos),level.isClientSide());
        if (now==null || !Double.isFinite(now.lengthSqr())) {
            previous=null;
            return false;
        }
        Vec3 p=previous;
        long gap=level.getGameTime()-tick;
        tick=level.getGameTime();
        previous=now;
        if (p==null) return true;
        boolean crossed=Math.floor(p.x/16)!=Math.floor(now.x/16) || Math.floor(p.z/16)!=Math.floor(now.z/16);
        return CraneRigFollow.rapid(gap,now.x-p.x,now.y-p.y,now.z-p.z,crossed);
    }
}
