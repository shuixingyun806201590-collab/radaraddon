package com.yourname.radaraddon.farshell;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Persistent monotonic damage. Never discard a ledger because a ship unloads or its VS number is reused. */
public final class ShellDamage extends SavedData {
    private final Map<Long,BitSet> entries=new HashMap<>();
    private final Map<Long,Long> hashes=new HashMap<>();
    public static ShellDamage get(ServerLevel level){
        return level.getDataStorage().computeIfAbsent(ShellDamage::load,ShellDamage::new,"radaraddon_shell_damage");
    }
    public boolean contains(long id){return entries.containsKey(id);}
    public BitSet read(long id,long hash){
        if(!Objects.equals(hashes.get(id),hash))return new BitSet();
        return (BitSet)entries.get(id).clone();
    }
    public void record(long id,long hash,BitSet lost){
        if(lost.isEmpty())return;
        if(!Objects.equals(hashes.put(id,hash),hash))entries.put(id,new BitSet());
        BitSet b=entries.get(id);
        int n=b.cardinality();b.or(lost);
        if(n!=b.cardinality())setDirty();
    }
    public void retire(long id){
        if(entries.remove(id)!=null){hashes.remove(id);setDirty();}
    }
    public static ShellDamage load(CompoundTag t){
        var db=new ShellDamage();
        for(var item:t.getList("units",10)){
            var row=(CompoundTag)item;
            byte[] a=row.getByteArray("destroyedBlocks");
            if(a.length>ShellMesh.MAX_CELLS/8)continue;
            long id=row.getLong("id");
            db.hashes.put(id,row.getLong("shape"));db.entries.put(id,BitSet.valueOf(a));
        }
        return db;
    }
    @Override public CompoundTag save(CompoundTag t){
        ListTag rows=new ListTag();
        entries.forEach((id,b)->{
            CompoundTag row=new CompoundTag();
            row.putLong("id",id);row.putLong("shape",hashes.get(id));row.putByteArray("destroyedBlocks",b.toByteArray());rows.add(row);
        });
        t.put("units",rows);return t;
    }
}
