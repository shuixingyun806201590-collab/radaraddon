package com.yourname.radaraddon.ai.ground.guards;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.gun.GiantArc;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID)
public final class N1000BatterySensor {
    public enum Mode { FIRED_ONLY, ALWAYS }
    private static Mode mode=Mode.FIRED_ONLY;
    private static final Map<ServerLevel, Map<Long,Long>> FIRED=new WeakHashMap<>();
    private N1000BatterySensor(){}

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event){ FIRED.clear(); mode=Mode.FIRED_ONLY; }

    public static String status(ServerLevel level, Mode change){
        if(change!=null)mode=change;
        return "N1000 · "+mode+" · 射程 "+(int)GiantArc.REACH+" 格 · 近期开火 "+recent(level).size()+" 个";
    }

    public static String spawnHint(){
        return "N1000 远射模式 "+mode+"。/radar_ai n1000 status 查看接战状态。"
                +(mode==Mode.FIRED_ONLY ? "/radar_ai n1000 engage always 开启超视距主动索敌。" : "");
    }

    private static Map<Long,Long> recent(ServerLevel l){
        var map=FIRED.computeIfAbsent(l,k->new HashMap<>());
        long now=l.getGameTime();
        map.values().removeIf(until->until<=now);
        return map;
    }

    static void fired(ServerLevel l,long id){
        if(id>0) FIRED.computeIfAbsent(l,k->new HashMap<>()).put(id,l.getGameTime()+1200);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void joined(EntityJoinLevelEvent e){
        if(!(e.getLevel() instanceof ServerLevel l) || e.loadedFromDisk())return;
        var entity=e.getEntity();
        String key=BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath();
        if(key.equals("firework_rocket"))return;
        if(!key.contains("shell") && !key.contains("projectile") && !key.contains("shot")
                && !key.contains("missile") && !key.contains("bullet") && !key.contains("grenade")
                && !key.contains("rocket") && !key.endsWith("_round") && !key.contains("torpedo"))return;
        Vec3 from=entity.position();
        if(VsPhysics.inShipyard(l,from))return;
        Object owner=entity instanceof Projectile p && p.getOwner()!=null ? VsPhysics.entityShip(p.getOwner()):null;
        var bounds=VsPhysics.worldBounds(owner);
        if(bounds!=null && bounds.distanceToSqr(from)<=1024){fired(l,VsPhysics.shipId(owner));return;}
        double best=1024;
        long id=0;
        for(Object hull:VsPhysics.rayShips(l,from,from.add(0,.01,0),32)){
            var box=VsPhysics.worldBounds(hull);
            if(box==null)continue;
            double d=box.distanceToSqr(from);
            if(d<=best){id=VsPhysics.shipId(hull);best=d;}
        }
        fired(l,id);
    }

    public static boolean isNaval(ServerLevel l,Object ship){
        var box=VsPhysics.worldBounds(ship);
        if(box==null || box.minY>l.getMaxBuildHeight() || box.maxY<l.getMinBuildHeight())return false;
        var c=box.getCenter();
        for(int i=0;i<5;i++){
            int x=(int)Math.floor(c.x+(i==1?.36:i==2?-.36:0)*box.getXsize());
            int z=(int)Math.floor(c.z+(i==3?.36:i==4?-.36:0)*box.getZsize());
            var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
            if(chunk==null)continue;
            int bottom=(int)Math.floor(box.minY);
            for(int y=bottom-1;y<=Math.min(bottom+6,box.maxY);y++)
                if(chunk.getFluidState(new BlockPos(x,y,z)).is(FluidTags.WATER))return true;
        }
        return false;
    }

    public static boolean recentlyFired(ServerLevel l,long ship){
        var fired=FIRED.get(l);
        return fired!=null && fired.getOrDefault(ship,0L)>l.getGameTime();
    }

    static boolean eligible(ServerLevel l,long ship){
        return ship>0 && (mode==Mode.ALWAYS || recentlyFired(l,ship));
    }

    public static GroundIfvTarget findLongRangeTarget(ServerLevel l,long selfShipId,Vec3 selfPos,double reach){
        var fired=recent(l);
        if(mode==Mode.FIRED_ONLY && fired.isEmpty())return null;
        GroundIfvTarget best=null;
        int rank=-1;
        double nearest=Double.POSITIVE_INFINITY;
        for(var ship:VsPhysics.loadedShips(l)){
            long id=VsPhysics.shipId(ship);
            boolean active=fired.containsKey(id);
            if(id<=0 || id==selfShipId || !active && mode==Mode.FIRED_ONLY)continue;
            var bounds=VsPhysics.worldBounds(ship);
            if(bounds==null || bounds.distanceToSqr(selfPos)>reach*reach)continue;
            var target=GroundIfvTargets.marked(l,selfShipId,selfPos,GiantArc.REACH,id,null);
            if(target==null)continue;
            double d=target.position().distanceToSqr(selfPos);
            if(d>reach*reach || d<180*180)continue;
            boolean sea=isNaval(l,ship);
            int priority=(active?4:0)+(sea?2:0)+(Math.max(bounds.getXsize(),bounds.getZsize())>=18?1:0);
            if(priority>rank || priority==rank && d<nearest){
                best=target;rank=priority;nearest=d;
            }
        }
        return best;
    }
}
