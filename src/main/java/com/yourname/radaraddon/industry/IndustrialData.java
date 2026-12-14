package com.yourname.radaraddon.industry;

import com.yourname.radaraddon.campaign.CampaignSavedData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.*;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.*;

public final class IndustrialData extends SavedData {
    final Map<Long,Deposit> sites=new LinkedHashMap<>();
    final Map<Long,MinePool> pools=new HashMap<>();
    final Map<UUID,Set<Long>> surveys=new HashMap<>();
    final Set<Long> published=new LinkedHashSet<>();

    public static IndustrialData get(ServerLevel l) {
        return l.getDataStorage().computeIfAbsent(IndustrialData::load,IndustrialData::new,"radaraddon_minerals");
    }

    Deposit field(ServerLevel l,int x,int z) {
        Deposit known=sites.get(Deposit.key(x,z));
        if(known!=null) return known;
        Deposit d=Deposit.at(l.getSeed(),x,z,false);
        var campaign=CampaignSavedData.get(l);
        if(campaign.enabled) for(var region:campaign.regions)
            if(region.contains(d.x(),d.z())) return Deposit.at(l.getSeed(),x,z,true);
        return d;
    }

    void discover(Deposit d,UUID player) {
        sites.putIfAbsent(d.key(),d);
        if(surveys.computeIfAbsent(player,k->new LinkedHashSet<>()).add(d.key())) setDirty();
    }
    MinePool access(Deposit d,long time) {
        sites.putIfAbsent(d.key(),d);
        MinePool pool=pools.computeIfAbsent(d.key(),k->new MinePool(time,d.grade()));
        pool.settle(time,d.grade());
        setDirty();
        return pool;
    }

    // No seed, owner list or hidden positions in the response.
    public int[] visible(UUID player,int x,int z) {
        var found=new ArrayList<Deposit>();
        var own=surveys.getOrDefault(player,Set.of());
        for(long k:own) if(sites.containsKey(k)) found.add(sites.get(k));
        for(long k:published) if(!own.contains(k) && sites.containsKey(k)) found.add(sites.get(k));
        if(found.size()>512) found.sort(Comparator.comparingDouble(d->Math.hypot(x-d.x(),z-d.z())));
        int[] out=new int[Math.min(512,found.size())*4];
        for(int i=0;i<out.length;i+=4) {
            Deposit d=found.get(i/4);
            out[i]=d.x(); out[i+1]=d.z(); out[i+2]=d.kind(); out[i+3]=d.grade();
        }
        return out;
    }

    @Override public CompoundTag save(CompoundTag tag) {
        ListTag all=new ListTag();
        for(Deposit d:sites.values()) {
            CompoundTag t=new CompoundTag();
            t.putIntArray("site",new int[]{d.x(),d.z(),d.kind(),d.grade()});
            t.putBoolean("public",published.contains(d.key()));
            MinePool pool=pools.get(d.key());
            if(pool!=null) {
                t.putLong("epoch",pool.epoch);
                t.putInt("cursor",pool.cursor);
                t.putInt("hand",pool.hand);
                for(int i=0;i<MinePool.LIMIT;i++) if(pool.owners[i]!=null) {
                    CompoundTag m=new CompoundTag();
                    m.putUUID("owner",pool.owners[i]);
                    m.putLong("pos",pool.positions[i]);
                    m.putInt("stock",pool.stocks[i]);
                    m.putInt("level",pool.levels[i]);
                    t.put("m"+i,m);
                }
            }
            all.add(t);
        }
        tag.put("sites",all);
        ListTag records=new ListTag();
        surveys.forEach((id,keys)->{
            CompoundTag t=new CompoundTag();
            t.putUUID("player",id);
            t.putLongArray("list",keys.stream().mapToLong(Long::longValue).toArray());
            records.add(t);
        });
        tag.put("records",records);
        return tag;
    }

    static IndustrialData load(CompoundTag tag) {
        IndustrialData data=new IndustrialData();
        for(Tag entry:tag.getList("sites",10)) {
            CompoundTag t=(CompoundTag)entry;
            int[] a=t.getIntArray("site");
            if(a.length!=4 || a[2]<0 || a[2]>=4 || a[3]<0 || a[3]>2) continue;
            Deposit d=new Deposit(a[0],a[1],a[2],a[3]);
            data.sites.put(d.key(),d);
            if(t.getBoolean("public")) data.published.add(d.key());
            if(!t.contains("epoch")) continue;
            MinePool pool=new MinePool(0,d.grade());
            pool.epoch=t.getLong("epoch");
            pool.cursor=Math.floorMod(t.getInt("cursor"),MinePool.LIMIT);
            pool.hand=t.getInt("hand");
            for(int i=0;i<MinePool.LIMIT;i++) {
                CompoundTag m=t.getCompound("m"+i);
                if(!m.hasUUID("owner")) continue;
                pool.owners[i]=m.getUUID("owner");
                pool.positions[i]=m.getLong("pos");
                pool.stocks[i]=Math.max(0,Math.min(MinePool.CAP,m.getInt("stock")));
                pool.levels[i]=m.getInt("level")==2 ? 2 : 1;
            }
            data.pools.put(d.key(),pool);
        }
        for(Tag entry:tag.getList("records",10)) {
            CompoundTag t=(CompoundTag)entry;
            if(t.hasUUID("player")) for(long key:t.getLongArray("list")) {
                Deposit d=data.sites.get(key);
                if(d!=null) data.discover(d,t.getUUID("player"));
            }
        }
        return data;
    }
}
