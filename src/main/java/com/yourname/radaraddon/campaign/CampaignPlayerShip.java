package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 玩家所在的 VS 载具（实测 10-19：坐在飞机座位上时玩家坐标是世界坐标，只按脚下坐标找船永远是 0）。
 * 依次：脚下坐标所在船 → VS 的"骑乘于哪条船"（getShipMountedTo）→ 世界包围盒包住玩家的最小那条船。每 tick 每玩家缓存一次。
 */
public final class CampaignPlayerShip {
    private static final Map<UUID,long[]> CACHE=new ConcurrentHashMap<>(); // {tick, shipId}
    /** 最近一次在包围盒里找到的船 {shipId, tick}：高速飞行时服务端玩家坐标落后船体几格，1 格余量会时有时无。 */
    private static final Map<UUID,long[]> ABOARD=new ConcurrentHashMap<>();
    static final int ABOARD_HOLD=100;
    /** 包围盒余量：1 格 + 船体 LAG_TICKS tick 的位移（停着的船仍是 1 格，码头上的人不算在船上），封顶 MAX_SLACK。 */
    static final double LAG_TICKS=4,MAX_SLACK=40;
    static double slack(Object ship,AABB box){double v=VsPhysics.pointVelocity(ship,box.getCenter()).length()/20;return Math.min(MAX_SLACK,1+v*LAG_TICKS);}
    private static volatile Method mounted;private static volatile boolean mountedLooked;
    private CampaignPlayerShip(){}

    public static long of(ServerPlayer p){
        long now=p.level().getGameTime();long[] hit=CACHE.get(p.getUUID());
        if(hit!=null&&hit[0]==now)return hit[1];
        long id=resolve(p);CACHE.put(p.getUUID(),new long[]{now,id});return id;
    }
    /** 玩家所在船对象（找不到为 null）。 */
    public static Object ship(ServerPlayer p){long id=of(p);return id==0?null:VsPhysics.shipById(p.level(),id);}
    public static void forget(UUID player){CACHE.remove(player);HOW.remove(player);ABOARD.remove(player);}

    private static final Map<UUID,String> HOW=new ConcurrentHashMap<>();
    /** /campaign debug: which step found the vehicle (or why none). */
    public static String how(ServerPlayer p){of(p);return HOW.getOrDefault(p.getUUID(),"?");}
    private static long resolve(ServerPlayer p){
        Object at=VsPhysics.shipAt(p.level(),p.blockPosition());if(at!=null){HOW.put(p.getUUID(),"脚下");return VsPhysics.shipId(at);}
        // Seats (Create/TAOV seat entities) stay in the shipyard even when VS shows the rider in world space.
        for(Entity v=p.getVehicle();v!=null;v=v.getVehicle()){Object s=VsPhysics.shipAt(v.level(),v.blockPosition());if(s!=null){HOW.put(p.getUUID(),"座椅 "+v.getType().toShortString());return VsPhysics.shipId(s);}}
        Object m=mountedShip(p);if(m!=null){HOW.put(p.getUUID(),"VS骑乘");return VS2ReflectionHelper.getShipId(m);}
        Vec3 pos=p.position();long best=0;double vol=Double.MAX_VALUE;long now=p.level().getGameTime();
        // The ship this player was found in a moment ago stays theirs while they are still within a few blocks of its box (fast flight jitter).
        long[] last=ABOARD.get(p.getUUID());
        if(last!=null&&now-last[1]<=ABOARD_HOLD){Object prev=VsPhysics.shipById(p.level(),last[0]);AABB box=prev==null?null:VS2ReflectionHelper.getShipAABB(prev);
            // Refresh while within the speed slack (the old version only refreshed inside the 1-block box, so at speed the hold lapsed after 5 s).
            if(box!=null&&box.inflate(slack(prev,box)+2).contains(pos)){last[1]=now;HOW.put(p.getUUID(),"包围盒（保持）");return last[0];}}
        for(Object ship:VsPhysics.allShips(p.level())){
            AABB box=VS2ReflectionHelper.getShipAABB(ship);if(box==null)continue;
            // Standing on a deck (VS keeps that player in world space): tight box only, so someone on a pier next to the hull is not "aboard";
            // never a campaign enemy hull (missiles would be aimed at the campaign's own unit).
            if(!box.inflate(MAX_SLACK).contains(pos)||!box.inflate(slack(ship,box)).contains(pos)||CampaignBodies.member((net.minecraft.server.level.ServerLevel)p.level(),VS2ReflectionHelper.getShipId(ship)))continue;
            double v=box.getXsize()*box.getYsize()*box.getZsize();if(v<vol){vol=v;best=VS2ReflectionHelper.getShipId(ship);}
        }
        if(best!=0)ABOARD.put(p.getUUID(),new long[]{best,now});
        HOW.put(p.getUUID(),best!=0?"包围盒":p.getVehicle()==null?"无（没有骑乘任何实体）":"无（骑乘 "+p.getVehicle().getType().toShortString()+" 但不在船上）");
        return best;
    }
    private static Object mountedShip(Entity e){
        try{
            if(!mountedLooked){mountedLooked=true;try{mounted=Class.forName("org.valkyrienskies.mod.common.VSGameUtilsKt").getMethod("getShipMountedTo",Entity.class);}catch(ReflectiveOperationException ignored){mounted=null;}}
            return mounted==null?null:mounted.invoke(null,e);
        }catch(ReflectiveOperationException|RuntimeException ex){return null;}
    }
}
