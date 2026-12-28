package com.yourname.radaraddon.farshell;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Main-thread queries, one set per logical world. No client-to-server hit packet. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class FarTargets {
    public static final int LIMIT=2048;
    private static final Map<Level,Map<Long,FarContact>> WORLDS=Collections.synchronizedMap(new IdentityHashMap<>());
    private static FarDamageSink impact;
    private FarTargets(){}
    static void handler(FarDamageSink sink){impact=sink;}
    public static void put(Level level,FarContact c){
        var map=WORLDS.computeIfAbsent(level,k->new LinkedHashMap<>());
        if(map.size()<LIMIT || map.containsKey(c.id))map.put(c.id,c);
    }
    public static void drop(Level l,long id){var m=WORLDS.get(l); if(m!=null)m.remove(id);}
    @SubscribeEvent public static void unload(LevelEvent.Unload e){if(e.getLevel() instanceof Level l) WORLDS.remove(l);}
    public static Collection<FarContact> all(Level l) {
        var map=WORLDS.get(l);
        return map==null?List.of():map.values();
    }
    public static FarContact get(Level l,long id){
        var m=WORLDS.get(l);
        return m==null?null:m.get(id);
    }
    public static Vec3 position(Level l,long id){var c=get(l,id);return c==null?null:c.center;}
    public static int faction(Level l,long id){var c=get(l,id);return c==null?-1:c.faction;}
    public static String kind(Level l,long id){var c=get(l,id);return c==null?"":c.kind;}
    public static long pick(Level l,Vec3 start,Vec3 end){
        long id=0;double t=Double.POSITIVE_INFINITY;
        for(var c:all(l)){
            double hit=c.entry(start,end);
            if(hit<t){t=hit;id=c.id;}
        }
        return id;
    }
    public static boolean hit(ServerLevel l,Vec3 a,Vec3 b,float power){
        if(impact==null || !(power>0) || !Float.isFinite(power))return false;
        var c=get(l,pick(l,a,b));
        if(c==null)return false;
        impact.hit(l,c.id,a.lerp(b,c.entry(a,b)),power,0);
        return true;
    }
}
