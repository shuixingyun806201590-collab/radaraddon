package com.yourname.radaraddon.crew.backend;

import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Exact, loaded-only address resolution. A stale slot can never fall through to a different weapon on this ship. */
public final class CrewWeaponMounts {
    private CrewWeaponMounts() {}
    public static BlockEntity block(ServerLevel level,Object ship,BlockPos pos) {
        if(pos==null || ship==null || !VsPhysics.isLiveLevel(level)) return null;
        var at=VsPhysics.shipAt(level,pos);
        if(at==null || VsPhysics.shipId(at)!=VsPhysics.shipId(ship)) return null;
        var be=ExistingBlockEntities.get(level,pos);
        return be==null || be.isRemoved()?null:be;
    }
    public static TurretRingBlockEntity ring(ServerLevel level,Object ship,BlockPos pos) {
        var be=block(level,ship,pos);
        return be instanceof TurretRingBlockEntity r && r.active() && !r.stowing()?r:null;
    }
}
