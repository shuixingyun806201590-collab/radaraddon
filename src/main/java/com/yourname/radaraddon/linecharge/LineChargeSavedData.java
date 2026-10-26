package com.yourname.radaraddon.linecharge;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/** Line charges of one dimension. New SavedData key; unknown records are dropped on load, never replayed. */
public final class LineChargeSavedData extends SavedData {
    public static final String NAME="radaraddon_line_charge_v1";
    /** Bounded: older finished lines go first, a live one is never evicted for a new one. */
    public static final int MAX_LINES=64;
    final Map<UUID,LineChargeLine> lines=new LinkedHashMap<>();

    public static LineChargeSavedData get(ServerLevel level){
        return level.getDataStorage().computeIfAbsent(LineChargeSavedData::load,LineChargeSavedData::new,NAME);
    }
    static LineChargeSavedData load(CompoundTag tag){
        LineChargeSavedData d=new LineChargeSavedData();
        ListTag list=tag.getList("lines",Tag.TAG_COMPOUND);
        for(int i=0;i<list.size()&&d.lines.size()<MAX_LINES;i++){
            LineChargeLine l=LineChargeLineNbt.load(list.getCompound(i));
            if(l!=null)d.lines.put(l.id,l);
        }
        return d;
    }
    @Override public CompoundTag save(CompoundTag tag){
        ListTag list=new ListTag();
        for(LineChargeLine l:lines.values())list.add(LineChargeLineNbt.save(l));
        tag.put("lines",list);
        return tag;
    }
    /** False when the dimension already holds MAX_LINES live charges. */
    public boolean add(LineChargeLine line){
        if(lines.size()>=MAX_LINES){
            UUID old=null;
            for(LineChargeLine l:lines.values())if(l.state==LineChargeLine.DONE||l.state==LineChargeLine.ABORTED){old=l.id;break;}
            if(old==null)return false;
            lines.remove(old);
        }
        lines.put(line.id,line);setDirty();return true;
    }
    public java.util.Collection<LineChargeLine> all(){return lines.values();}
    public boolean isEmpty(){return lines.isEmpty();}
}
