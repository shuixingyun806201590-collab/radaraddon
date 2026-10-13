package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Explicit conversion boundary for CBC block/storage contacts; no magnitude heuristics. */
public record BlastWorldPoint(Vec3 value) {
    public static BlastWorldPoint fromStorage(Level level,Vec3 local){
        Object ship=VsPhysics.shipAt(level,BlockPos.containing(local));
        Vec3 world=ship==null?local:VsPhysics.pointToWorld(ship,local,false);
        if(world==null)throw new IllegalStateException("Unavailable ship blast transform");
        return new BlastWorldPoint(world);
    }
}
