package com.yourname.radaraddon.destruction;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Forge compatibility descriptor only. Own damage/airburst hooks must not run a second time. */
public final class DestructionExplosion extends Explosion {
    public final boolean customFeedback;
    public DestructionExplosion(Level level,Entity source,Vec3 center,float power){
        this(level,source,center,power,false);
    }
    DestructionExplosion(Level level,Entity source,Vec3 center,float power,boolean customFeedback){
        super(level,source,center.x,center.y,center.z,power,false,Explosion.BlockInteraction.DESTROY);
        this.customFeedback=customFeedback;
    }
}
