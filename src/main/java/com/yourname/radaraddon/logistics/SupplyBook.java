package com.yourname.radaraddon.logistics;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

final class SupplyBook extends SavedData {
    static final String KEY="radaraddon_logistics";
    static final int VERSION=1;
    long nextServiceTick; // Transient, rebuilt from paid units on the first tick.
    // Job completion retries may span saves. Keep a bounded journal independent of production queues.
    final Map<UUID,SupplyPost> posts=new LinkedHashMap<>();
    final Map<UUID,FreightOrder> jobs=new LinkedHashMap<>();
    // Survivors in the field or awaiting a replacement airfield. No stock is created here.
    final Map<UUID,SupplyUnit> stranded=new LinkedHashMap<>();
    final Map<UUID,String> journal=new LinkedHashMap<>();
    final Deque<CompoundTag> losses=new ArrayDeque<>();
    final Set<Long> debris=new LinkedHashSet<>();
    final Map<UUID,Long> service=new HashMap<>();
    private CompoundTag newer;
    static SupplyBook get(ServerLevel l){
        return l.getServer().overworld().getDataStorage().computeIfAbsent(SupplyBook::load,SupplyBook::new,KEY);
    }
    boolean locked(){return newer!=null;}
    SupplyPost at(BlockPos pos){
        if(pos==null)return null;
        for(var post:posts.values())if(post.contains(pos))return post;
        return null;
    }
    SupplyPost owned(UUID owner,String base){
        try{var p=posts.get(UUID.fromString(base));return p!=null&&p.owner.equals(owner)?p:null;}
        catch(IllegalArgumentException | NullPointerException bad){return null;}
    }
    void remember(UUID ticket,String signature){
        journal.put(ticket,signature);
        if(journal.size()>16384)journal.remove(journal.keySet().iterator().next());
        setDirty();
    }
    void loss(UUID owner,Vec3 point,long tick,String type){loss(owner,point,tick,type,null);}
    void loss(UUID owner,Vec3 point,long tick,String type,UUID base){
        var t=new CompoundTag();
        if(base!=null)t.putUUID("base",base);
        t.putUUID("owner",owner);t.putLong("tick",tick);t.putString("type",type);
        t.putInt("x",(int)Math.floor(point.x));t.putInt("z",(int)Math.floor(point.z));
        losses.addLast(t);if(losses.size()>64)losses.removeFirst();setDirty();
    }
    boolean room(SupplyPost p,String model,int n){
        int group=SupplyRules.group(model),pending=0,all=0;
        if(group<0 || n>SupplyRules.MAX_UNITS || n<=0 || p.sea()&&!SupplyRules.carrierAllows(model,p.barracks!=null))return false;
        for(var job:jobs.values()){
            if(p.id.equals(job.from)&&job.carrier!=null)all+=job.unit==null?1:2;
            if(p.id.equals(job.to)&&!job.returning&&job.unit!=null){
                all++;if(job.unit.type()==group)pending++;
            }
        }
        if(p.pool.size()+all+n>SupplyRules.MAX_UNITS)return false;
        return !p.field||p.count(group)+pending+n<=SupplyRules.cap(group);
    }
    // A full current base keeps its existing slot. Moving to a different base must
    // respect both its present units and all pending freight reservations.
    SupplyPost nearestGround(UUID owner, SupplyUnit unit, Vec3 at,
                                    SupplyPost current, SupplyPost excluded, boolean field) {
        if (at == null || !Double.isFinite(at.lengthSqr()) || unit.type() < 0 || unit.type() > 1) return null;
        SupplyPost best = null;
        double distance = Double.POSITIVE_INFINITY;
        for (var post : posts.values()) {
            if (post == excluded || post.field != field || post.sea() || !post.online() || !owner.equals(post.owner)) continue;
            boolean reserved = post == current && post.pool.get(unit.id) == unit;
            if (!reserved && (post.pool.containsKey(unit.id) || !room(post, unit.model, 1))) continue;
            Vec3 pad = post.point(unit.type());
            double d = at.distanceToSqr(pad);
            if (d < distance || d == distance && post == current) { best = post; distance = d; }
        }
        return best;
    }

    @Override public CompoundTag save(CompoundTag t){
        if(locked())return newer.copy();
        t.putInt("version",VERSION);
        ListTag sites=new ListTag(),flights=new ListTag(),receipts=new ListTag(),hits=new ListTag();
        posts.values().forEach(p->sites.add(p.save()));jobs.values().forEach(j->flights.add(j.save()));
        ListTag survivors=new ListTag();
        stranded.values().forEach(unit->survivors.add(unit.save()));
        t.put("stranded",survivors);
        journal.forEach((key,value)->{var entry=new CompoundTag();entry.putUUID("id",key);entry.putString("signature",value);receipts.add(entry);});
        var cooldown=new CompoundTag();service.forEach((k,v)->cooldown.putLong(k.toString(),v));
        losses.forEach(e->hits.add(e.copy()));
        t.put("posts",sites);t.put("jobs",flights);t.put("journal",receipts);t.put("losses",hits);t.put("service",cooldown);
        t.putLongArray("debris",debris.stream().mapToLong(Long::longValue).toArray());return t;
    }
    static SupplyBook load(CompoundTag t){
        SupplyBook book=new SupplyBook();
        if(t.getInt("version")!=VERSION){book.newer=t.copy();return book;}
        for(var tag:t.getList("posts",Tag.TAG_COMPOUND)){var p=SupplyPost.load((CompoundTag)tag);if(p.anchor()!=null)book.posts.put(p.id,p);}
        for(var tag:t.getList("jobs",Tag.TAG_COMPOUND)){var job=FreightOrder.load((CompoundTag)tag);book.jobs.put(job.id,job);}
        for(var tag:t.getList("stranded",Tag.TAG_COMPOUND)){
            var unit=new SupplyUnit((CompoundTag)tag);
            if(AirSlot.valid(unit) || (unit.type()==0||unit.type()==1) && (unit.state.equals("ACTIVE")||unit.state.equals("RECALL"))
                    && unit.roster.hasUUID("owner") && unit.roster.hasUUID("lease")
                    && unit.roster.hasUUID("unit") && unit.id.equals(unit.roster.getUUID("unit"))
                    && unit.model.equals(unit.roster.getString("model")))
                book.stranded.putIfAbsent(unit.id,unit);
        }
        if(!book.stranded.isEmpty()){
            for(var p:book.posts.values())p.pool.keySet().forEach(book.stranded::remove);
            for(var job:book.jobs.values())if(job.unit!=null)book.stranded.remove(job.unit.id);
        }
        for(var tag:t.getList("journal",Tag.TAG_COMPOUND)){
            CompoundTag a=(CompoundTag)tag;book.journal.put(a.getUUID("id"),a.getString("signature"));
        }
        for(var tag:t.getList("losses",Tag.TAG_COMPOUND))book.losses.add((CompoundTag)tag);
        CompoundTag cd=t.getCompound("service");
        for(String key:cd.getAllKeys())book.service.put(UUID.fromString(key),cd.getLong(key));
        for(long x:t.getLongArray("debris"))book.debris.add(x);
        return book;
    }
}
