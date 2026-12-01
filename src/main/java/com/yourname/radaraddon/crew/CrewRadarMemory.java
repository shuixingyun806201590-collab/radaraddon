package com.yourname.radaraddon.crew;

import com.yourname.radaraddon.sensor.RadarSpan;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Server game-tick memory. Selection is not a lock; only repeated physical STT returns settle it. */
public final class CrewRadarMemory {
    public static final int DISPLAY_AGE=120, SELECT_AGE=80, FIRE_AGE=4, SETTLE_TICKS=20, LOST_TICKS=40;
    public static final int SEARCH=0, ACQUIRING=1, TRACKING=2, COASTING=3;
    private final Map<Long,CrewRadarContact> contacts=new LinkedHashMap<>();
    private long selected,locked,requestedAt,firstStt=Long.MIN_VALUE,lastStt=Long.MIN_VALUE,revision=1,lockGeneration;
    public long selected() { return selected; }
    public long locked() { return locked; }
    public long revision() { return revision; }
    public long lockGeneration() { return lockGeneration; }
    public CrewRadarContact contact(long id) { return contacts.get(id); }
    public List<CrewRadarContact> contacts(long now) {
        expire(now);return List.copyOf(contacts.values());
    }
    public void observe(RadarSpan span,long own,long now,boolean stt) {
        if(span==null || span.shipId==0 || span.shipId==own
            || !(span.friend || span.pdPass || span.pd>=.28f)) return;
        Vec3 p=new Vec3(span.cx,span.cy,span.cz),v=new Vec3(span.vx,span.vy,span.vz);
        if(!finite(p) || !finite(v)) return;
        contacts.put(span.shipId,new CrewRadarContact(span.shipId,p,v,span.friend,now));
        if(span.shipId==locked && span.friend) { unlock();return; }
        if(stt && span.shipId==locked) {
            if(lastStt==Long.MIN_VALUE || now<lastStt || now-lastStt>FIRE_AGE) firstStt=now;
            lastStt=now;
        }
    }
    public boolean select(long id,long now) {
        var c=contacts.get(id);
        if(c==null || !c.fresh(now,SELECT_AGE)) return false;
        if(selected!=id) { selected=id;revision++; }return true;
    }
    public boolean next(long now) {
        var ids=contacts(now).stream().filter(c->!c.friend()&&c.fresh(now,SELECT_AGE)).map(CrewRadarContact::id).toList();
        return !ids.isEmpty() && select(ids.get((ids.indexOf(selected)+1)%ids.size()),now);
    }
    public boolean lock(long now) {
        var c=contacts.get(selected);
        if(c==null || c.friend() || !c.fresh(now,SELECT_AGE)) return false;
        locked=selected;requestedAt=now;firstStt=lastStt=Long.MIN_VALUE;revision++;lockGeneration++;return true;
    }
    public void unlock() {
        if(locked!=0) { revision++;lockGeneration++; }
        locked=0;firstStt=lastStt=Long.MIN_VALUE;
    }
    public int phase(long now) {
        if(locked==0) return SEARCH;
        if(lastStt!=Long.MIN_VALUE && now>=lastStt && now-lastStt<=FIRE_AGE)
            return now-firstStt>=SETTLE_TICKS?TRACKING:ACQUIRING;
        return lastStt==Long.MIN_VALUE?ACQUIRING:COASTING;
    }
    public CrewRadarContact fireContact(long now) {
        var c=contacts.get(locked);
        return phase(now)==TRACKING && c!=null && !c.friend() && c.fresh(now,FIRE_AGE)?c:null;
    }
    public void expire(long now) {
        contacts.values().removeIf(c->!c.fresh(now,DISPLAY_AGE));
        if(selected!=0 && !contacts.containsKey(selected)) { selected=0;revision++; }
        long seen=lastStt==Long.MIN_VALUE?requestedAt:lastStt;
        if(locked!=0 && (!contacts.containsKey(locked) || now<seen || now-seen>LOST_TICKS)) unlock();
    }
    public void clear() { contacts.clear();selected=0;unlock();revision++; }
    public static boolean finite(Vec3 v) { return v!=null && Double.isFinite(v.x)&&Double.isFinite(v.y)&&Double.isFinite(v.z); }
}
