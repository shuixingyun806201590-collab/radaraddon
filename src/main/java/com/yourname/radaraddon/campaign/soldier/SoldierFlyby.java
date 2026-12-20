package com.yourname.radaraddon.campaign.soldier;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Only bullets already in flight. The end of a tick is the actual, collision-limited
 * endpoint. Never predict a ray through a wall or iterate the world's entities. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class SoldierFlyby {
    private static final Map<ServerLevel,Map<Projectile,Vec3>> flights=new IdentityHashMap<>();
    private SoldierFlyby(){}

    @SubscribeEvent public static void enter(EntityJoinLevelEvent e){
        if(!(e.getLevel() instanceof ServerLevel level) || !(e.getEntity() instanceof Projectile p)
                || !p.getClass().getName().equals("ewewukek.musketmod.BulletEntity"))return;
        Map<Projectile,Vec3> active=flights.computeIfAbsent(level,k->new LinkedHashMap<>());
        if(active.size()<192)active.put(p,p.position());
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e){
        if(e.getLevel() instanceof ServerLevel level)flights.remove(level);
    }
    @SubscribeEvent public static void tick(TickEvent.LevelTickEvent e){
        if(e.phase!=TickEvent.Phase.END || !(e.level instanceof ServerLevel level))return;
        Map<Projectile,Vec3> active=flights.get(level);
        if(active==null)return;
        int left=96;
        for(var it=active.entrySet().iterator();it.hasNext();){
            var entry=it.next();
            Projectile p=entry.getKey();
            Vec3 end=p.position(),start=entry.setValue(end);
            if(p.isRemoved() || level.getEntity(p.getId())!=p || p.tickCount>100 || p.level()!=level){it.remove();continue;}
            double d=end.distanceToSqr(start);
            if(d<.04 || d>4096 || left--<=0)continue;
            Entity owner=p.getOwner();
            if(!(owner instanceof SoldierBody) && !(owner instanceof Player))continue;
            AABB strip=new AABB(start,end).inflate(1.65);
            for(SoldierMob s:level.getEntitiesOfClass(SoldierMob.class,strip)){
                if(s==owner || !s.isAlive() || s.isPassenger())continue;
                if(owner instanceof SoldierBody b ? b.side()==s.side() : s.side()!=SoldierSide.ENEMY)continue;
                if(s.getBoundingBox().clip(start,end).isPresent())continue;
                pass(s,start,end,level.getGameTime());
            }
        }
        if(active.isEmpty())flights.remove(level);
    }
    static void pass(SoldierMob s,Vec3 a,Vec3 b,long now){
        double y=s.getY()+(SoldierPose.flat(s.pose())?.38:1.22);
        if(SoldierField.closePass(s.getX()-a.x,y-a.y,s.getZ()-a.z,b.x-a.x,b.y-a.y,b.z-a.z))
            s.motion.incoming(s,now);
    }
}
