package com.yourname.radaraddon.eo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Cells are queried once per server tick and shared by stations and seekers. */
final class OpticalEntityCandidates {
    private static final Map<ServerLevel, OpticalEntityCandidates> LEVELS = new IdentityHashMap<>();
    private final LinkedHashMap<OpticalEntityCell, List<Entity>> cells = new LinkedHashMap<>();
    private long tick = Long.MIN_VALUE;
    private int queries;
    static List<Entity> along(ServerLevel level, Vec3 a, Vec3 b) {
        OpticalEntityCandidates frame = LEVELS.computeIfAbsent(level, unused -> new OpticalEntityCandidates());
        if (frame.tick != level.getGameTime()) { frame.tick = level.getGameTime(); frame.cells.clear(); frame.queries = 0; }
        List<Entity> out = new ArrayList<>(); Set<UUID> seen = new HashSet<>();
        int x = cell(a.x), y = cell(a.y), z = cell(a.z);
        double dx = b.x-a.x, dy = b.y-a.y, dz = b.z-a.z;
        int sx = Double.compare(dx,0), sy = Double.compare(dy,0), sz = Double.compare(dz,0);
        double tx = boundary(a.x,dx,x,sx), ty = boundary(a.y,dy,y,sy), tz = boundary(a.z,dz,z,sz);
        double dtx = dx == 0 ? Double.POSITIVE_INFINITY : 64/Math.abs(dx);
        double dty = dy == 0 ? Double.POSITIVE_INFINITY : 64/Math.abs(dy);
        double dtz = dz == 0 ? Double.POSITIVE_INFINITY : 64/Math.abs(dz);
        for (;;) {
            for (Entity e : frame.cell(level,new OpticalEntityCell(x,y,z))) if (seen.add(e.getUUID())) out.add(e);
            double next = Math.min(tx,Math.min(ty,tz)); if (next > 1 || !Double.isFinite(next)) break;
            boolean crossX=tx<=next,crossY=ty<=next,crossZ=tz<=next;
            if(crossX){x+=sx;tx+=dtx;}if(crossY){y+=sy;ty+=dty;}if(crossZ){z+=sz;tz+=dtz;}
        }
        return out;
    }
    private List<Entity> cell(ServerLevel level,OpticalEntityCell key) {
        List<Entity> value = cells.get(key); if (value != null) return value;
        AABB box = new AABB(key.x()*64.,key.y()*64.,key.z()*64.,key.x()*64.+64,key.y()*64.+64,key.z()*64.+64).inflate(.1);
        value = level.getEntities((Entity)null,box,e -> e.isAlive() && e.isPickable()
                && !(e instanceof com.yourname.radaraddon.entity.PeriscopeCameraEntity)
                && !com.yourname.radaraddon.BreadMissileVsSafety.isVsCollider(e));
        queries++; cells.put(key,value);
        while(cells.size()>8192)cells.remove(cells.keySet().iterator().next());
        return value;
    }
    static int queries(ServerLevel level) { var f=LEVELS.get(level);return f==null||f.tick!=level.getGameTime()?0:f.queries; }
    static void clear(ServerLevel level){LEVELS.remove(level);} static void clearAll(){LEVELS.clear();}
    private static int cell(double p){return ((int)Math.floor(p))>>6;}
    private static double boundary(double p,double d,int c,int step){return step==0?Double.POSITIVE_INFINITY:Math.max(0,(((step>0?c+1:c)*64.)-p)/d);}
}
