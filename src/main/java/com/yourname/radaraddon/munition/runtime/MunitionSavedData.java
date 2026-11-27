package com.yourname.radaraddon.munition.runtime;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

public final class MunitionSavedData extends SavedData {
    public static final String NAME = "radaraddon_munition_runtime_v1";
    public final Map<UUID, MunitionRecord> records = new LinkedHashMap<>();
    public final ListTag unread = new ListTag();
    public boolean enabled;
    public boolean operatorOff;
    public static MunitionSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(MunitionSavedData::load, MunitionSavedData::new, NAME);
    }
    public static MunitionSavedData load(CompoundTag tag) {
        MunitionSavedData d = new MunitionSavedData();
        d.enabled = tag.getBoolean("enabled");
        d.operatorOff = tag.getBoolean("operatorOff");
        ListTag quarantine=tag.getList("unread", Tag.TAG_COMPOUND);
        for (Tag entry:quarantine) d.unread.add(entry.copy());
        ListTag list=tag.getList("munitions", Tag.TAG_COMPOUND);
        for (int i=0; i<list.size(); i++) {
            CompoundTag t=list.getCompound(i);
            MunitionRecord r=MunitionCodec.load(t);
            if (r==null || d.records.containsKey(r.id)) d.unread.add(t.copy());
            else d.records.put(r.id,r);
        }
        return d;
    }
    @Override public CompoundTag save(CompoundTag tag) {
        tag.putBoolean("enabled",enabled);
        tag.putBoolean("operatorOff",operatorOff);
        ListTag list=new ListTag();
        for (MunitionRecord r:records.values()) if(!r.terminated) list.add(MunitionCodec.save(r));
        tag.put("munitions",list);
        tag.put("unread",unread.copy());
        return tag;
    }
}
