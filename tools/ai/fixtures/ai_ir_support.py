"""Deterministic countermeasure registry boundaries; the AI selection/tracking code stays production Java."""
P='com/yourname/radaraddon/'
SOURCES={
P+'guidance/aam/CountermeasureCloud.java':'''package com.yourname.radaraddon.guidance.aam;
import net.minecraft.world.entity.Entity;import net.minecraft.server.level.ServerLevel;import java.util.UUID;
public class CountermeasureCloud {public static final String TYPE_FLARE="FLARE",TYPE_CHAFF="CHAFF",TYPE_BOTH="BOTH",KEY="radaraddon_cm_uuid";
public static boolean isCommitted(Entity e){return e.getPersistentData().hasUUID(KEY);}
public static void commit(Entity e,UUID id){e.getPersistentData().putUUID(KEY,id);}
public static DecoySim committedSim(ServerLevel l,Entity e){return DecoyCloudIndex.get(l,e.getPersistentData().getUUID(KEY));}}
''',
P+'guidance/aam/DecoyCloudIndex.java':'''package com.yourname.radaraddon.guidance.aam;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;import java.util.*;
public class DecoyCloudIndex {public static List<DecoySim> clouds=new ArrayList<>();
public static List<DecoySim> query(ServerLevel l,Vec3 p,double r,String type){return clouds.stream().filter(c->c.alive&&c.pos.distanceTo(p)<=r&&(type.equals(c.type)||c.type.equals("BOTH"))).toList();}
public static DecoySim get(ServerLevel l,UUID id){return clouds.stream().filter(c->c.id.equals(id)).findFirst().orElse(null);}}
''',
}
