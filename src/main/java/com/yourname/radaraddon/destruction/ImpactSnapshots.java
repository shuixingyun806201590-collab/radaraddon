package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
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
            // Terrain: vanilla's clip is exact and in the same frame as the block; ships only trust the segment.
            if(face==null&&VsPhysics.shipAt(level,pos)==null)face=new ImpactFace(block.getLocation(),block.getDirection());
            STORE.put(projectile,new ImpactSnapshot(velocity,face==null?null:face.point(),face==null?null:face.face(),pos,now));
        }else if(hit instanceof EntityHitResult entity){
            STORE.put(projectile,new ImpactSnapshot(velocity,entity.getLocation(),null,null,now));
        }
    }

    /**
     * Runtime terminal commit, before RepresentationAdapter writes the state back. {@code velocity} in blocks/tick;
     * {@code from}/{@code to}/{@code hit} are the contact sweep (all null for an entity hit: velocity only).
     */
    public static void fromRuntime(ServerLevel level,Entity representation,Vec3 velocity,Vec3 from,Vec3 to,WorldShipRayHit hit){
        if(level==null||representation==null||velocity==null)return;
        long now=level.getGameTime();
        BlockPos pos=hit==null||hit.miss()?null:hit.blockPos();
        ImpactFace face=pos==null?null:faceOf(level,pos,from,to);
        STORE.put(representation,new ImpactSnapshot(velocity,face==null?null:face.point(),face==null?null:face.face(),pos,now));
    }

    /** Entry face of the world segment into {@code pos}, computed in {@code pos}'s frame (shipyard for a ship). */
    private static ImpactFace faceOf(ServerLevel level,BlockPos pos,Vec3 from,Vec3 to){
        if(pos==null||from==null||to==null)return null;
        Object ship=VsPhysics.shipAt(level,pos);
        if(ship!=null){
            from=VsPhysics.pointToLocal(ship,from,false);
            to=VsPhysics.pointToLocal(ship,to,false);
        }
        return ImpactGeometry.segmentEntry(from,to,pos.getX(),pos.getY(),pos.getZ());
    }

    @SubscribeEvent public static void stop(ServerStoppedEvent event){STORE.clear();TAKEN.clear();}
}
