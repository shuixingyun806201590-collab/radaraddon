package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.HouseRooms;
import java.util.*;

/** Per entrance, shared by all squads. Cell coordinates survive floor rescans. */
final class RoomQueue {
    final RoomSweep sweep=new RoomSweep();
    private final Map<UUID,RoomVisit> trips=new LinkedHashMap<>();
    private final Map<UUID,Long> breaks=new HashMap<>();
    private final Map<RoomWindow,Long> unreachable=new HashMap<>();
    void retryLater(RoomWindow w,long now){unreachable.put(w,now+120);}
    Iterable<UUID> assigned(){return cells.keySet();}
    RoomVisit trip(UUID id){return trips.get(id);}
    boolean available(UUID id,long now){return cells.containsKey(id) && !trips.containsKey(id) && now>=breaks.getOrDefault(id,0L);}
    boolean watching(UUID focus){return trips.values().stream().anyMatch(t->!t.returning && t.focus.equals(focus));}
    boolean free(UUID id,RoomWindow w){
        if(unreachable.containsKey(w))return false;
        for(var e:cells.entrySet())if(!e.getKey().equals(id) && w.sameCell(e.getValue()))return false;
        for(var t:trips.values())if(t.window.overlaps(w))return false;
        return true;
    }
    boolean visit(UUID id,RoomVisit t,long now){
        if(!available(id,now) || watching(t.focus) || !free(id,t.window))return false;
        trips.put(id,t);return true;
    }
    void endVisit(UUID id,long now){trips.remove(id);breaks.put(id,now+30);}
    boolean unclaimed(int[] pos){
        for(var cell:cells.values())if(Arrays.equals(cell,pos))return false;
        for(var trip:trips.values())if(trip.window.sameCell(pos))return false;
        return true;
    }
    private final Map<UUID,int[]> cells=new HashMap<>();
    private final Map<UUID,Long> touched=new HashMap<>();
    private final LinkedHashSet<UUID> arriving=new LinkedHashSet<>(),leaving=new LinkedHashSet<>();
    private UUID owner;
    private long started;
    void touch(UUID id,long now){touched.put(id,now);}
    void refresh(List<int[]> valid){
        cells.values().removeIf(p->valid.stream().noneMatch(v->Arrays.equals(v,p)));
    }
    int[] cell(UUID id){return cells.get(id);}
    int[] reserve(UUID id,List<int[]> valid,long now){
        touched.put(id,now);
        if(!cells.containsKey(id)){
            for(int[] p:valid)if(unclaimed(p)){
                cells.put(id,p);break;
            }
        }
        return cells.get(id);
    }
    int[] offerWindow(UUID id,HouseRooms map){
        var current=map.get(cell(id));
        for(int[] p:map.posts()){
            if(map.get(p).window()<0 || current.window()>=0 && p[1]<=current.y())break;
            if(unclaimed(p)){
                cells.put(id,p);
                return p;
            }
        }
        return cell(id);
    }
    void passed(UUID id){
        if(id.equals(owner))owner=null;
        arriving.remove(id);leaving.remove(id);
    }
    void vacate(UUID id){cells.remove(id);trips.remove(id);}
    void release(UUID id){
        passed(id);vacate(id);sweep.release(id);touched.remove(id);breaks.remove(id);
    }
    boolean pass(UUID id,boolean exit,boolean crossing,long now){
        touched.put(id,now);
        var queue=exit?leaving:arriving;
        (exit?arriving:leaving).remove(id);
        queue.add(id);
        if(crossing && !id.equals(owner)){owner=id;started=now;}
        if(owner!=null && now-started>=55 && !crossing){
            var waiting=leaving.contains(owner)?leaving:arriving;
            if(waiting.remove(owner))waiting.add(owner);
            owner=null;
        }
        if(owner==null){
            owner=(!leaving.isEmpty()?leaving:arriving).iterator().next();started=now;
        }
        return id.equals(owner);
    }
    boolean trim(long now){
        unreachable.values().removeIf(until->now>=until);
        for(UUID id:new ArrayList<>(touched.keySet()))if(now-touched.get(id)>12)release(id);
        return touched.isEmpty();
    }
}
