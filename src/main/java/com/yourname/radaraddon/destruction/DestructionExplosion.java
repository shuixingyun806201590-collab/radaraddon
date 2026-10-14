package com.yourname.radaraddon.destruction;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Forge compatibility descriptor only. Own damage/airburst hooks must not run a second time. */
public final class DestructionExplosion extends Explosion {
    public DestructionExplosion(Level level,Entity source,Vec3 center,float power){
        super(level,source,center.x,center.y,center.z,power,false,Explosion.BlockInteraction.DESTROY);
    }
}
