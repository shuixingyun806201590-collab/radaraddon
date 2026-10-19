package com.yourname.radaraddon;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Per-dimension spatial index shared by radar, APS and physical interaction queries. */
public final class ActiveMissileIndex {
    private static final double CELL=128;
    private static final Map<ResourceKey<Level>,ActiveMissileDimension> BY_DIM=new ConcurrentHashMap<>();
    private ActiveMissileIndex() {}
    private static ActiveMissileCell cell(Vec3 p) { return new ActiveMissileCell(coordinate(p.x),coordinate(p.y),coordinate(p.z)); }
    private static int coordinate(double p) { return (int)Math.floor(p/CELL); }
    public static void put(ServerLevel level,UUID id,Vec3 pos) {
        if(level==null||id==null||pos==null||!Double.isFinite(pos.lengthSqr()))return;
        ActiveMissileDimension d=BY_DIM.computeIfAbsent(level.dimension(),k->new ActiveMissileDimension());
        ActiveMissileSnap old=d.all.get(id);
        if(old!=null && old.tick()==level.getGameTime() && old.pos().equals(pos))return;
        ActiveMissileSnap value=new ActiveMissileSnap(id,pos,level.getGameTime());
        ActiveMissileCell c=cell(pos);
        if(old!=null&&!cell(old.pos()).equals(c))unindex(d,old);
        d.all.put(id,value);
        d.cells.computeIfAbsent(c,k->new ConcurrentHashMap<>()).put(id,value);
    }
    private static void unindex(ActiveMissileDimension d,ActiveMissileSnap s) {
        ActiveMissileCell c=cell(s.pos()); Map<UUID,ActiveMissileSnap> entries=d.cells.get(c);
        if(entries!=null) { entries.remove(s.id()); if(entries.isEmpty())d.cells.remove(c,entries); }
    }
    public static void remove(ServerLevel level,UUID id) {
        if(level==null||id==null)return;
        ActiveMissileDimension d=BY_DIM.get(level.dimension()); if(d==null)return;
        ActiveMissileSnap old=d.all.remove(id); if(old!=null)unindex(d,old);
        com.yourname.radaraddon.guidance.aam.AamSalvoCoordinator.onMissileDone(id);
    }
    public static void cleanup(ServerLevel level,long maxAgeTicks) {
        ActiveMissileDimension d=BY_DIM.get(level.dimension()); if(d==null)return;
        long now=level.getGameTime();
        for(ActiveMissileSnap s:d.all.values())if(now-s.tick()>maxAgeTicks)remove(level,s.id());
    }
    public static void clearDimension(ResourceKey<Level> dim) {
        if(dim==null)return;
        BY_DIM.remove(dim);
        var loc=dim.location();
        if(loc!=null)com.yourname.radaraddon.guidance.aam.AamSalvoCoordinator.clearDimension(loc+"|");
    }
    /** Resolve logical identity first, so a virtual projectile remains targetable. */
    public static Entity resolve(ServerLevel level,UUID id) {
        if(level==null||id==null)return null;
        Entity campaign=com.yourname.radaraddon.campaign.CampaignCombat.resolve(level,id);if(campaign!=null)return campaign;
        var runtime=com.yourname.radaraddon.munition.runtime.MunitionRuntime.find(level);
        Entity logical=runtime==null?null:runtime.resolve(id);
        return logical!=null?logical:level.getEntity(id);
    }
    public static void refresh(ServerLevel level) {
        ActiveMissileDimension d=BY_DIM.get(level.dimension()); if(d==null)return;
        for(UUID id:List.copyOf(d.all.keySet())) {
            Entity e=resolve(level,id);
            if(e==null||!e.isAlive()||e.isRemoved())remove(level,id);
            else put(level,id,com.yourname.radaraddon.flight.MunitionKinematics.worldPos(e));
        }
    }
    public static List<ActiveMissileSnap> query(ServerLevel level,Vec3 center,double radius) {
        ArrayList<ActiveMissileSnap> result=new ArrayList<>(); visit(level,center,radius,result); return result;
    }
    public static boolean anyWithin(ServerLevel level,Vec3 center,double radius) { return visit(level,center,radius,null); }
    /** Large ranges scan population; short ranges visit nearby grid cells. */
    private static boolean visit(ServerLevel level,Vec3 center,double radius,List<ActiveMissileSnap> out) {
        if(level==null||center==null||!Double.isFinite(center.lengthSqr())||!Double.isFinite(radius)||radius<0)return false;
        ActiveMissileDimension d=BY_DIM.get(level.dimension()); if(d==null||d.all.isEmpty())return false;
        double r2=radius*radius;
        int x0=coordinate(center.x-radius),x1=coordinate(center.x+radius),y0=coordinate(center.y-radius),y1=coordinate(center.y+radius),z0=coordinate(center.z-radius),z1=coordinate(center.z+radius);
        double count=((double)x1-x0+1)*((double)y1-y0+1)*((double)z1-z0+1);
        boolean found=false;
        if(count>d.all.size()*2.0 || count>4096 || x1==Integer.MAX_VALUE || y1==Integer.MAX_VALUE || z1==Integer.MAX_VALUE) {
            for(ActiveMissileSnap s:d.all.values())if(s.pos().distanceToSqr(center)<=r2) { if(out==null)return true; out.add(s); found=true; }
        } else {
            for(int x=x0;x<=x1;x++)for(int y=y0;y<=y1;y++)for(int z=z0;z<=z1;z++) {
                Map<UUID,ActiveMissileSnap> entries=d.cells.get(new ActiveMissileCell(x,y,z));
                if(entries!=null)for(ActiveMissileSnap s:entries.values())if(s.pos().distanceToSqr(center)<=r2) { if(out==null)return true; out.add(s); found=true; }
            }
        }
        return found;
    }
    public static List<ActiveMissileSnap> all(ServerLevel level) {
        ActiveMissileDimension d=BY_DIM.get(level.dimension()); return d==null?List.of():new ArrayList<>(d.all.values());
    }
}
