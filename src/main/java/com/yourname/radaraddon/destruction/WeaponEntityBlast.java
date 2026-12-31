package com.yourname.radaraddon.destruction;

import java.util.ArrayList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.enchantment.ProtectionEnchantment;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.ExplosionEvent;

/** Vanilla living-damage curve without running the vanilla block ray solver a second time. */
public final class WeaponEntityBlast {
    private WeaponEntityBlast(){}
    /** BLAST-6 status only (/radar_destruction status): living-damage blasts applied, entities hurt, game tick of the last one. */
    static long applied,hurt,lastTick=Long.MIN_VALUE;
    public static void apply(ServerLevel level,Entity source,Vec3 center,float power){
        apply(level,source,center,power,false);
    }
    static void apply(ServerLevel level,Entity source,Vec3 center,float power,boolean customFeedback){
        apply(level,source,center,power,customFeedback,null);
    }
    /** Short-range callers can restrict exposure to resident cells. */
    public static void applyLoaded(ServerLevel level,Entity source,Vec3 center,float power,
                                   java.util.function.Predicate<Entity> visible) {
        apply(level,source,center,power,false,visible);
    }
    private static void apply(ServerLevel level,Entity source,Vec3 center,float power,boolean customFeedback,
                              java.util.function.Predicate<Entity> visible) {
        double reach=power*2;
        if(reach<=0)return;
        applied++;lastTick=level.getGameTime();
        var explosion=new DestructionExplosion(level,source,center,power,customFeedback);
        var entities=new ArrayList<>(level.getEntities((Entity)null,new AABB(center,center).inflate(reach),e->e!=source));
        MinecraftForge.EVENT_BUS.post(new ExplosionEvent.Detonate(level,explosion,entities));
        for(Entity entity:entities){
            if(entity.ignoreExplosion())continue;
            double distance=Math.sqrt(entity.distanceToSqr(center))/reach;if(distance>1)continue;
            Vec3 direction=new Vec3(entity.getX()-center.x,entity.getEyeY()-center.y,entity.getZ()-center.z).normalize();
            if(visible!=null && !visible.test(entity))continue;
            double strength=(1-distance)*(visible==null?Explosion.getSeenPercent(center,entity):1);
            hurt++;
            entity.hurt(level.damageSources().explosion(source,explosion.getIndirectSourceEntity()),(float)((strength*strength+strength)*.5*7*reach+1));
            double knock=entity instanceof LivingEntity living?ProtectionEnchantment.getExplosionKnockbackAfterDampener(living,strength):strength;
            entity.setDeltaMovement(entity.getDeltaMovement().add(direction.scale(knock)));
            entity.hurtMarked=true;
        }
        if(customFeedback)return;
        level.playSound(null,center.x,center.y,center.z,net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE,net.minecraft.sounds.SoundSource.BLOCKS,4,1);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION,center.x,center.y,center.z,1,0,0,0,0);
    }
}
