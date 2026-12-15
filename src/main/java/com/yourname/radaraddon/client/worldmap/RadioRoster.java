package com.yourname.radaraddon.client.worldmap;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import java.util.*;

/** Local to the current client world. Numbers identify units, shortcuts identify sets of units. */
final class RadioRoster {
    private static final Map<Object,RadioRoster> worlds=new WeakHashMap<>();
    static RadioRoster in(Object world){
        return world==null?new RadioRoster():worlds.computeIfAbsent(world,k->new RadioRoster());
    }
    final Map<Integer,List<String>> groups=new HashMap<>();
    private final Map<String,Integer> numbers=new HashMap<>();
    int number(CompoundTag unit){return numbers.getOrDefault(unit.getString("key"),0);}
    List<CompoundTag> rows(ListTag data){
        List<CompoundTag> rows=new ArrayList<>(data.size());
        for(var tag:data){
            CompoundTag u=(CompoundTag)tag;
            String key=u.getString("key");
            if(!key.isEmpty())numbers.putIfAbsent(key,numbers.size()+1);
            rows.add(u);
        }
        rows.sort(Comparator.comparingInt(u->number(u)==0?Integer.MAX_VALUE:number(u)));
        return rows;
    }
}
