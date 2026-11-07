package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * FX-02 collection points, server main thread only. Two places see a projectile before its velocity is rewritten:
 * {@code Projectile.onHit} HEAD (Mixin, plain projectiles of this mod) and the munition runtime's terminal commit
 * (rounds the runtime owns; their vanilla tick and onHit never run). The destruction entry takes the snapshot.
 * Ship faces come from the motion segment moved into the hit block's frame, never from the clip's face.
 */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class ImpactSnapshots {
    private ImpactSnapshots(){}
    private static final ImpactSnapshotStore<Entity> STORE=new ImpactSnapshotStore<>(new WeakHashMap<>());
    /** What {@link #take} already handed to destruction, so a later damage loop can still read the face. */
    private static final ImpactSnapshotStore<Entity> TAKEN=new ImpactSnapshotStore<>(new WeakHashMap<>());

    public static ImpactSnapshot take(Entity source,long now){
        ImpactSnapshot snapshot=STORE.take(source,now);
        if(snapshot!=null)TAKEN.put(source,snapshot);
        return snapshot;
    }

    /** Store first, then the snapshot {@link #take} already removed. Neither table loses an entry. */
    public static ImpactSnapshot peek(Entity source,long now){
        ImpactSnapshot live=STORE.peek(source,now);
        return live!=null?live:TAKEN.peek(source,now);
    }

    /** Mixin hook: {@code Projectile.onHit} HEAD, before onHitBlock/onHitEntity scale or replace the velocity. */
    public static void fromProjectile(Projectile projectile,HitResult hit){
        if(projectile==null||hit==null||!(projectile.level() instanceof ServerLevel level))return;
        if(MunitionRuntime.managed(projectile))return; // the runtime records its own rounds at terminal commit
        Vec3 velocity=projectile.getDeltaMovement();
        long now=level.getGameTime();
        if(hit instanceof BlockHitResult block&&block.getType()!=HitResult.Type.MISS){
            BlockPos pos=block.getBlockPos();
            Vec3 from=projectile.position();
            ImpactFace face=faceOf(level,pos,from,from.add(velocity));
            if(face!=null)com.yourname.radaraddon.observer.ReplayCombatHooks.hull(level,projectile,block,face.point());
            // Terrain: vanilla's clip is exact and in the same frame as the block; ships only trust the segment.
            if(face==null&&VsPhysics.shipAt(level,pos)==null)face=new ImpactFace(block.getLocation(),block.getDirection());
            STORE.put(projectile,new ImpactSnapshot(velocity,face==null?null:face.point(),face==null?null:face.face(),pos,now));
        }else if(hit instanceof EntityHitResult entity){
            STORE.put(projectile,new ImpactSnapshot(velocity,entity.getLocation(),null,null,now));
        }
    }

    /**
     * Runtime terminal commit, before RepresentationAdapter writes the state back: the snapshot frozen at contact
     * and released by {@link RuntimeImpactFreeze#release} (never recomputed here with a later ship transform).
     */
    public static void putRuntime(Entity representation,ImpactSnapshot released){
        if(representation!=null&&released!=null)STORE.put(representation,released);
    }

    /** Entry face of the world segment into {@code pos}, computed in {@code pos}'s frame (shipyard for a ship). */
    private static ImpactFace faceOf(ServerLevel level,BlockPos pos,Vec3 from,Vec3 to){
        return RuntimeImpactFreeze.faceOf(level,pos,from,to);
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent event){STORE.clear();TAKEN.clear();}
}
