package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.HouseRooms;
import java.util.*;

/** Per entrance, shared by all squads. Cell coordinates survive floor rescans. */
final class RoomQueue {
    final RoomSweep sweep=new RoomSweep();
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
            for(int[] p:valid)if(cells.values().stream().noneMatch(v->Arrays.equals(v,p))){
                cells.put(id,p);break;
            }
        }
        return cells.get(id);
    }
    int[] offerWindow(UUID id,HouseRooms map){
        var current=map.get(cell(id));
        for(int[] p:map.posts()){
            if(map.get(p).window()<0 || current.window()>=0 && p[1]<=current.y())break;
            if(cells.values().stream().noneMatch(v->Arrays.equals(v,p))){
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
    void vacate(UUID id){cells.remove(id);}
    void release(UUID id){passed(id);vacate(id);sweep.release(id);touched.remove(id);}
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
        for(UUID id:new ArrayList<>(touched.keySet()))if(now-touched.get(id)>12)release(id);
        return touched.isEmpty();
    }
}
