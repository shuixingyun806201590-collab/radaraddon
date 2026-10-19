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
    private static volatile Method mounted;private static volatile boolean mountedLooked;
    private CampaignPlayerShip(){}

    public static long of(ServerPlayer p){
        long now=p.level().getGameTime();long[] hit=CACHE.get(p.getUUID());
        if(hit!=null&&hit[0]==now)return hit[1];
        long id=resolve(p);CACHE.put(p.getUUID(),new long[]{now,id});return id;
    }
    /** 玩家所在船对象（找不到为 null）。 */
    public static Object ship(ServerPlayer p){long id=of(p);return id==0?null:VsPhysics.shipById(p.level(),id);}
    public static void forget(UUID player){CACHE.remove(player);}

    private static long resolve(ServerPlayer p){
        Object at=VsPhysics.shipAt(p.level(),p.blockPosition());if(at!=null)return VsPhysics.shipId(at);
        Object m=mountedShip(p);if(m!=null)return VS2ReflectionHelper.getShipId(m);
        Vec3 pos=p.position();long best=0;double vol=Double.MAX_VALUE;
        for(Object ship:VsPhysics.allShips(p.level())){
            AABB box=VS2ReflectionHelper.getShipAABB(ship);if(box==null)continue;
            if(!box.inflate(1.5).contains(pos))continue;
            double v=box.getXsize()*box.getYsize()*box.getZsize();if(v<vol){vol=v;best=VS2ReflectionHelper.getShipId(ship);}
        }
        return best;
    }
    private static Object mountedShip(Entity e){
        try{
            if(!mountedLooked){mountedLooked=true;try{mounted=Class.forName("org.valkyrienskies.mod.common.VSGameUtilsKt").getMethod("getShipMountedTo",Entity.class);}catch(ReflectiveOperationException ignored){mounted=null;}}
            return mounted==null?null:mounted.invoke(null,e);
        }catch(ReflectiveOperationException|RuntimeException ex){return null;}
    }
}
