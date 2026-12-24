package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.munition.terrain.*;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import java.util.*;
import com.yourname.radaraddon.campaign.soldier.SoldierGrenadeWorld;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** Short, renewable observation leases. The signal is never an input to projectile targeting. */
public final class FieldSignals {
    private final Map<UUID,CompoundTag> marks=new LinkedHashMap<>();
    void save(CompoundTag t){
        ListTag out=new ListTag();marks.values().forEach(m->out.add(m.copy()));t.put("markers",out);
    }
    void load(CompoundTag t){
        for(var v:t.getList("markers",10)){
            var m=(CompoundTag)v;if(m.hasUUID("key")&&marks.size()<8)marks.put(m.getUUID("key"),m);
        }
    }
    static String request(ServerLevel l,double fromX,double fromZ,int x,int z){
        var sd=CampaignSiegeData.get(l);var data=sd.territory.signals;
        if(Math.hypot(x-fromX,z-fromZ)>96)return "§e标记点附近 96 米内没有所选班组";
        if(data.marks.size()>=8)return "§e支援标记已满";
        if(marked(l,new Vec3(x,0,z)))return "§e附近已有支援标记";
        var m=new CompoundTag();UUID key=UUID.randomUUID();
        Vec3 from=new Vec3(fromX,64,fromZ);
        from=new Vec3(fromX,RemoteVehicle.surface(l,from)+1.5,fromZ);
        Vec3 target=new Vec3(x+l.random.nextInt(9)-3.5,from.y,z+l.random.nextInt(9)-3.5);
        target=new Vec3(target.x,RemoteVehicle.surface(l,target)+.08,target.z);
        if(!SoldierGrenadeWorld.finite(from)||!SoldierGrenadeWorld.finite(target)
                || !l.getWorldBorder().isWithinBounds(net.minecraft.core.BlockPos.containing(target)))return "§e标记超出战场";
        double span=Math.hypot(target.x-from.x,target.z-from.z);
        int flight=12+(int)Math.round(span*.38);
        Vec3 last=from,land=target;
        // The signal round is cosmetic. Check loaded geometry along its arc, with a
        // virtual endpoint for remote orders that must not force the flight path to load.
        int steps=flight;
        for(int n=1;n<=steps;n++){
            Vec3 next=arc(from,target,n/(double)steps);
            var hit=SoldierGrenadeWorld.clip(l,last,next);
            if(hit!=null && !hit.miss()){
                land=hit.location();flight=n;break;
            }
            last=next;
        }
        m.putUUID("key",key);m.putLong("until",l.getGameTime()+flight+12000);
        m.putLong("launch",l.getGameTime());m.putInt("steps",steps);
        CampaignUnit.vector(m,"from",from);CampaignUnit.vector(m,"aim",target);
        m.putInt("x",(int)Math.floor(land.x));m.putInt("z",(int)Math.floor(land.z));
        data.marks.put(key,m);sd.setDirty();
        return "§a已标记橙烟 "+m.getInt("x")+" / "+m.getInt("z")+" · 持续 5 分钟，观察 10 分钟";
    }
    private static Vec3 arc(Vec3 a,Vec3 b,double t){
        double height=2+.16*Math.hypot(a.x-b.x,a.z-b.z);
        return a.lerp(b,t).add(0,4*height*t*(1-t),0);
    }
    void trail(ServerLevel l){
        if(marks.isEmpty())return;
        long now=l.getGameTime();
        for(var m:marks.values()){
            if(m.getLong("until")-now<=12000 || m.getInt("steps")<=0)continue;
            double t=(now-m.getLong("launch"))/(double)m.getInt("steps");
            if(t<0 || t>1)continue;
            Vec3 p=arc(CampaignUnit.vector(m,"from"),CampaignUnit.vector(m,"aim"),t);
            if(SoldierGrenadeWorld.finite(p))l.sendParticles(ParticleTypes.FLAME,p.x,p.y,p.z,2,.02,.02,.02,.01);
        }
    }
    public static boolean marked(ServerLevel l,Vec3 p){
        for(var m:CampaignSiegeData.get(l).territory.signals.marks.values())
            if(m.getLong("until")>l.getGameTime()&&Math.hypot(p.x-m.getInt("x"),p.z-m.getInt("z"))<=64)return true;
        return false;
    }
    ListTag visible(long now){
        ListTag out=new ListTag();
        for(var m:marks.values())if(m.getLong("until")-now>6000 && m.getLong("until")-now<=12000){
            var v=new CompoundTag();v.putInt("x",m.getInt("x"));v.putInt("z",m.getInt("z"));
            v.putInt("left",(int)((m.getLong("until")-now-6000+19)/20));out.add(v);
        }
        return out;
    }
    void tick(ServerLevel l,CampaignSiegeData sd){
        for(var it=marks.entrySet().iterator();it.hasNext();){
            var entry=it.next();var m=entry.getValue();
            long left=m.getLong("until")-l.getGameTime();
            // The marker ends at 10 minutes. Allow the staggered roster transfer to drain
            // before releasing tickets, even if several squads left combat on the same tick.
            if(left<=-200){AmmoChunkLeases.release(l,entry.getKey());it.remove();sd.setDirty();continue;}
            int x=m.getInt("x"),z=m.getInt("z");
            AmmoChunkLeases.request(l,entry.getKey(),new ChunkPos(x>>4,z>>4),LeasePurpose.OBSERVATION,5);
            if(left<=6000 || left>12000)continue;
            var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);if(chunk==null)continue;
            int y=1+chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15);
            for(var p:l.players())l.sendParticles(p,MianbaosModernwarfareModParticleTypes.FIRESURPPORTSMOKE_1.get(),
                    true,x+.5,y+1,z+.5,14,.8,1,.8,.08);
        }
    }
}
