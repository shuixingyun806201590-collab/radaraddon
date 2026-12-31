package com.yourname.radaraddon.eventplatform;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

public final class EventPlatformSavedData extends SavedData {
    static final String KEY="radaraddon_event_platform";
    public boolean active, continent, balance=true, isolate=true, submissions=false;
    public int limit=16, refill=60, maxSpeed;
    public CompoundTag fleet=new CompoundTag(), air=new CompoundTag();
    final EventBase red=new EventBase(), blue=new EventBase();
    final Map<UUID,EventMember> members=new LinkedHashMap<>();
    final Map<String,Integer> kit=new LinkedHashMap<>();
    final ListTag presets=new ListTag();
    int rscore, bscore;
    long round;

    public EventPlatformSavedData() {
        for (String text : new String[]{"正式比赛开始！","距离开赛还有 60 秒","暂停休整，请返回机场整备","比赛结束，请停火结算！"}) {
            var t=new CompoundTag();
            t.putString("text",text);
            t.putString("level","warn");
            t.putString("audience","all");
            t.putInt("seconds",6);
            presets.add(t);
        }
    }

    EventMember member(UUID id) {
        EventMember m=members.get(id);
        return active && m!=null && m.round==round ? m : null;
    }

    ListTag items() {
        var list=new ListTag();
        kit.forEach((id,n)-> {
            var tag=new CompoundTag();
            tag.putString("id",id);
            tag.putInt("count",n);
            list.add(tag);
        });
        return list;
    }

    CompoundTag settings() {
        var tag=new CompoundTag();
        tag.putBoolean("active",active);
        tag.putBoolean("continent",continent);
        tag.putBoolean("balance",balance);
        tag.putBoolean("isolate",isolate);
        tag.putBoolean("submissions",submissions);
        tag.putInt("maxspeed",maxSpeed);
        tag.putInt("refill",refill);
        tag.putInt("limit",limit);
        tag.putInt("rscore",rscore);
        tag.putInt("bscore",bscore);
        tag.put("redbase",red.save());
        tag.put("bluebase",blue.save());
        return tag;
    }

    @Override public CompoundTag save(CompoundTag out) {
        out.merge(settings());
        out.putLong("round",round);
        out.put("kit",items());
        out.put("presets",presets.copy());
        out.put("fleet",fleet.copy());
        out.put("air",air.copy());
        var list=new ListTag();
        members.values().forEach(m->list.add(m.save()));
        out.put("members",list);
        return out;
    }

    static EventPlatformSavedData load(CompoundTag tag) {
        var d=new EventPlatformSavedData();
        d.round=tag.getLong("round");
        d.active=tag.getBoolean("active");
        d.continent=tag.getBoolean("continent");
        if (tag.contains("balance")) d.balance=tag.getBoolean("balance");
        if (tag.contains("isolate")) d.isolate=tag.getBoolean("isolate");
        if (tag.contains("submissions")) d.submissions=tag.getBoolean("submissions");
        d.maxSpeed=Math.max(0,Math.min(1000,tag.getInt("maxspeed")));
        if (tag.contains("refill")) d.refill=Math.max(1,Math.min(600,tag.getInt("refill")));
        if (tag.contains("limit")) d.limit=Math.max(1,Math.min(256,tag.getInt("limit")));
        d.rscore=tag.getInt("rscore");
        d.bscore=tag.getInt("bscore");
        if (tag.contains("redbase")) d.red.read(tag.getCompound("redbase"));
        if (tag.contains("bluebase")) d.blue.read(tag.getCompound("bluebase"));
        d.fleet=tag.getCompound("fleet");
        d.air=tag.getCompound("air");
        for (Tag item : tag.getList("kit",Tag.TAG_COMPOUND)) {
            var entry=(CompoundTag)item;
            if (d.kit.size()>=EventRules.KIT_SIZE) break;
            if (entry.getInt("count")>0) d.kit.put(entry.getString("id"),entry.getInt("count"));
        }
        var saved=tag.getList("presets",Tag.TAG_COMPOUND);
        for (int i=0;i<Math.min(saved.size(),d.presets.size());i++) d.presets.set(i,saved.getCompound(i));
        for (Tag data : tag.getList("members",Tag.TAG_COMPOUND)) {
            var m=EventMember.read((CompoundTag)data);
            if (m!=null) d.members.put(m.id,m);
        }
        return d;
    }
}
