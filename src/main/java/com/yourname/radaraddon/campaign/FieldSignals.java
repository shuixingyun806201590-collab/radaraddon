package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.munition.terrain.*;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import java.util.*;
import net.minecraft.core.BlockPos;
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
        m.putUUID("key",key);m.putLong("until",l.getGameTime()+12000);
        m.putInt("x",x+l.random.nextInt(9)-4);m.putInt("z",z+l.random.nextInt(9)-4);
        data.marks.put(key,m);sd.setDirty();
        return "§a已标记橙烟 "+m.getInt("x")+" / "+m.getInt("z")+" · 持续 5 分钟，观察 10 分钟";
    }
    public static boolean marked(ServerLevel l,Vec3 p){
        for(var m:CampaignSiegeData.get(l).territory.signals.marks.values())
            if(m.getLong("until")>l.getGameTime()&&Math.hypot(p.x-m.getInt("x"),p.z-m.getInt("z"))<=64)return true;
        return false;
    }
    ListTag visible(long now){
        ListTag out=new ListTag();
        for(var m:marks.values())if(m.getLong("until")-now>6000){
            var v=new CompoundTag();v.putInt("x",m.getInt("x"));v.putInt("z",m.getInt("z"));
            v.putInt("left",(int)((m.getLong("until")-now-6000+19)/20));out.add(v);
        }
        return out;
    }
    void tick(ServerLevel l,CampaignSiegeData sd){
        for(var it=marks.entrySet().iterator();it.hasNext();){
            var entry=it.next();var m=entry.getValue();
            long left=m.getLong("until")-l.getGameTime();
            if(left<=0){AmmoChunkLeases.release(l,entry.getKey());it.remove();sd.setDirty();continue;}
            int x=m.getInt("x"),z=m.getInt("z");
            AmmoChunkLeases.request(l,entry.getKey(),new ChunkPos(x>>4,z>>4),LeasePurpose.OBSERVATION,5);
            if(left<=6000)continue;
            var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);if(chunk==null)continue;
            int y=1+chunk.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15);
            for(var p:l.players())l.sendParticles(p,MianbaosModernwarfareModParticleTypes.FIRESURPPORTSMOKE_1.get(),
                    true,x+.5,y+1,z+.5,14,.8,1,.8,.08);
        }
    }
}
