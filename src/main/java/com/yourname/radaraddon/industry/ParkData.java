package com.yourname.radaraddon.industry;

import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

public final class ParkData extends SavedData {
    final Map<UUID,ParkPlot> previews=new HashMap<>();
    final Map<UUID,Park> parks=new LinkedHashMap<>();
    final Map<Long,UUID> owners=new HashMap<>();
    public static ParkData get(ServerLevel l) {
        return l.getDataStorage().computeIfAbsent(ParkData::load,ParkData::new,"radaraddon_industrial_parks");
    }
    public static int lines(ServerLevel l,UUID id) {
        if(!Industry.ENABLED) return com.yourname.radaraddon.company.tech.TechCatalog.MAX_LINES;
        Park p=get(l.getServer().overworld()).parks.get(id);
        return p==null?1:p.lines();
    }
    static CompoundTag encode(Park p) {
        var t=new CompoundTag();
        t.putLong("epoch",p.epoch);
        t.putInt("city",p.city);
        t.putIntArray("stock",p.stock);
        ListTag buildings=new ListTag();
        for(var w:p.buildings) {
            var b=new CompoundTag();
            b.putInt("type",w.type);
            b.putLong("core",w.core);
            b.putIntArray("recipe",w.recipe);
            b.putIntArray("mode",w.mode);
            b.putIntArray("amount",w.amount);
            buildings.add(b);
        }
        t.put("modules",buildings);
        return t;
    }
    public static Park decode(CompoundTag t) {
        Park p=new Park(0);
        p.epoch=t.getLong("epoch");
        p.city=t.getInt("city");
        for(Tag entry:t.getList("modules",10)) {
            var b=(CompoundTag)entry;
            int type=b.getInt("type");
            if(type<0 || type>2 || p.buildings.size()>=Park.LIMIT) continue;
            var w=new Workshop(type,b.getLong("core"));
            int[] r=b.getIntArray("recipe"),m=b.getIntArray("mode"),a=b.getIntArray("amount");
            if(type<2 && r.length==3 && m.length==3 && a.length==3)
                for(int i=0;i<3;i++) {
                    if(r[i]<0 || r[i]>=(type==0?4:2) || m[i]<0 || m[i]>3) continue;
                    w.recipe[i]=r[i]; w.mode[i]=m[i]; w.amount[i]=Math.max(1,a[i]);
                }
            p.buildings.add(w);
        }
        int[] stock=t.getIntArray("stock");
        for(int i=0;i<Math.min(stock.length,Park.ITEMS);i++) p.stock[i]=Math.max(0,stock[i]);
        return p;
    }
    @Override public CompoundTag save(CompoundTag t) {
        ListTag list=new ListTag();
        parks.forEach((id,p)->{
            var v=encode(p);
            v.putUUID("owner",id);
            list.add(v);
        });
        t.put("parks",list);
        return t;
    }
    static ParkData load(CompoundTag t) {
        var data=new ParkData();
        for(Tag entry:t.getList("parks",10)) {
            var v=(CompoundTag)entry;
            if(!v.hasUUID("owner")) continue;
            var id=v.getUUID("owner");
            var p=decode(v);
            data.parks.put(id,p);
            for(var w:p.buildings) data.owners.put(w.core,id);
        }
        return data;
    }
}
