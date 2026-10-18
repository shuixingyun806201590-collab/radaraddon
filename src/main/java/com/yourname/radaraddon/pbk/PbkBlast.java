package com.yourname.radaraddon.pbk;

import com.yourname.radaraddon.destruction.DestructionExplosion;
import com.yourname.radaraddon.destruction.WeaponDestruction;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.ExplosionEvent;
import java.util.ArrayList;

public final class PbkBlast {
    private PbkBlast(){}
    public static void apply(PbkBombEntity source,Vec3 at){
        if(!(source.level() instanceof ServerLevel level)||!VsPhysics.isLiveLevel(level))return;
        if(!WeaponDestruction.beginTerminal(source,at,2))return;
        var explosion=new DestructionExplosion(level,source,at,2);
        var entities=new ArrayList<Entity>(level.getEntitiesOfClass(LivingEntity.class,new AABB(at,at).inflate(PbkRules.RADIUS),e->e.isAlive()&&!e.isSpectator()));
        MinecraftForge.EVENT_BUS.post(new ExplosionEvent.Detonate(level,explosion,entities));
        // Read armor BEFORE submitting any block damage, so the third layer shields this impact.
        for(Entity entity:entities){
            if(!(entity instanceof LivingEntity)||entity.ignoreExplosion())continue;
            Vec3 target=entity.getBoundingBox().getCenter();
            float damage=PbkRules.damage(target.distanceTo(at),PbkTrace.armor(level,at,target));
            if(damage>0)entity.hurt(level.damageSources().explosion(source,explosion.getIndirectSourceEntity()),damage);
        }
        WeaponDestruction.directed(level,source,at,source.getDeltaMovement().normalize(),2);
        PbkEffects.burst(level,at,false);
    }
}
