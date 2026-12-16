package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.soldier.HouseRooms;
import com.yourname.radaraddon.campaign.soldier.RoomStep;
import java.util.*;

/** One server-side search per entrance. Occupants contribute floor heights only, never target positions. */
final class RoomSweep {
    private static final int QUIET=20, REVISIT=30, LEASE=12;
    private final NavigableMap<Integer,List<RoomStep>> floors=new TreeMap<>();
    private final List<RoomStep> points=new ArrayList<>();
    private final Set<Long> required=new HashSet<>();
    private int pass;
    private final Map<UUID,RoomStep> claims=new LinkedHashMap<>();
    private final Map<UUID,Long> renewed=new HashMap<>(), assignedAt=new HashMap<>();
    private final Set<Long> done=new HashSet<>();
    private HouseRooms layout;
    private long lastScan=Long.MIN_VALUE, quietSince=-1, completedAt=-1;
    private Integer current;
    private boolean occupied, known, searched, pending;
    private static final int[] D={0,1,0,-1,0};

    private static long key(RoomStep p){
        return ((long)p.x()&0x3ffffffL)<<38 | ((long)p.z()&0x3ffffffL)<<12 | (p.y()&4095L);
    }
    // Spread stops by walkable distance. A wall or a doorway ends the patch, even in a small room.
    private void cover(RoomStep p,Set<Long> covered){
        ArrayDeque<RoomStep> q=new ArrayDeque<>();
        q.add(p);covered.add(key(p));
        Set<Long> seen=new HashSet<>();
        seen.add(key(p));
        for(int step=0;step<3 && !q.isEmpty();step++){
            for(int n=q.size();n>0;n--){
                RoomStep a=q.remove();
                for(int d=0;d<4;d++){
                    RoomStep b=layout.get(a.x()+D[d],a.y(),a.z()+D[d+1]);
                    if(b==null || b.surface()!=p.surface() || !seen.add(key(b)))continue;
                    covered.add(key(b));q.add(b);
                }
            }
        }
    }
    private void index(HouseRooms map){
        layout=map;
        floors.clear();
        List<RoomStep> cells=new ArrayList<>(map.floorCells());
        // A raised furnishing adjacent to a real floor must not become its own storey.
        cells.sort(Comparator.comparingInt(RoomStep::y)
            .thenComparingInt(p->p.window()<0?0:1)
            .thenComparing(Comparator.comparingInt(RoomStep::depth).reversed()));
        for(RoomStep p:cells){
            if(!floors.isEmpty() && p.y()>floors.lastKey() && p.y()-floors.lastKey()<3)continue;
            floors.computeIfAbsent(p.y(),k->new ArrayList<>()).add(p);
        }
        if(current!=null){
            Integer next=floors.ceilingKey(current);
            if(next==null && !floors.isEmpty())next=floors.lastKey();
            if(!Objects.equals(current,next))moveTo(next);
            else{
                selectPoints();
                done.retainAll(required);
                claims.values().removeIf(p->!required.contains(key(p)));
                claims.replaceAll((id,p)->map.get(p.x(),p.y(),p.z()));
            }
        }
    }
    private void selectPoints(){
        points.clear();required.clear();
        if(current==null)return;
        var cells=floors.get(current);
        Set<Long> covered=new HashSet<>();
        for(int i=0;i<cells.size();i++){
            RoomStep p=cells.get((i+pass)%cells.size());
            if(!covered.contains(key(p))){
                points.add(p);required.add(key(p));cover(p,covered);
            }
        }
    }
    private void moveTo(Integer y){
        pass=Objects.equals(current,y)?pass+1:0;
        current=y;claims.clear();renewed.clear();assignedAt.clear();done.clear();quietSince=completedAt=-1;
        selectPoints();
    }
    private int floorOf(int y){
        Integer f=floors.floorKey(y);
        return f==null?floors.firstKey():f;
    }
    void release(UUID id){claims.remove(id);renewed.remove(id);assignedAt.remove(id);}
    boolean yieldStalled(UUID id,long now){
        RoomStep p=claims.get(id);
        if(p==null || !required.contains(key(p)) || done.contains(key(p)) || now-assignedAt.getOrDefault(id,now)<80)return false;
        release(id);
        return true;
    }
    boolean guarding(){return known && !pending && current==null;}
    boolean space(){return known && current!=null && claims.size()<floors.get(current).size();}
    int floor(){return current==null?0:floors.headMap(current,true).size();}
    int progress(){return done.size();}
    boolean checkingBlocked(){return known && occupied && progress()==total();}
    int total(){return points.size();}

    void observe(HouseRooms map,long now,boolean loaded,Set<Integer> hostileHeights){
        if(layout==map && now==lastScan)return;
        lastScan=now;
        known=loaded;
        if(!hostileHeights.isEmpty())pending=true;
        if(!pending && current==null){
            if(layout!=map)floors.clear();
            layout=map;return;
        }
        if(!known){
            quietSince=completedAt=-1;
            return;
        }
        if(layout!=map || floors.isEmpty())index(map);
        if(floors.isEmpty())return;
        int lowest=Integer.MAX_VALUE;
        for(int y:hostileHeights)lowest=Math.min(lowest,floorOf(y));
        if(current==null)moveTo(searched && lowest!=Integer.MAX_VALUE?lowest:floors.firstKey());
        else if(lowest<current)moveTo(lowest);
        occupied=lowest==current;
        if(occupied)quietSince=-1;
        else if(quietSince<0)quietSince=now;
        renewed.entrySet().removeIf(e->now-e.getValue()>LEASE);
        claims.keySet().retainAll(renewed.keySet());
        assignedAt.keySet().retainAll(claims.keySet());
        if(done.size()!=total()){completedAt=-1;return;}
        if(occupied){
            if(completedAt<0)completedAt=now;
            if(now-completedAt>=REVISIT)moveTo(current);
            return;
        }
        if(now-quietSince<QUIET)return;
        Integer upper=floors.higherKey(current);
        if(upper==null){
            if(!hostileHeights.isEmpty() || map.truncated())return;
            pending=false;searched=true;
        }
        moveTo(upper);
        occupied=upper!=null && lowest==upper;
    }
    RoomStep assign(UUID id,long now){
        if(!known || current==null)return null;
        RoomStep old=claims.get(id);
        if(old!=null && required.contains(key(old)) && !done.contains(key(old))){renewed.put(id,now);return old;}
        RoomStep best=null;
        int cost=Integer.MAX_VALUE;
        for(RoomStep p:points){
            if(done.contains(key(p)) || claims.containsValue(p))continue;
            int distance=old==null?p.depth():Math.abs(p.x()-old.x())+Math.abs(p.z()-old.z());
            if(distance<cost){best=p;cost=distance;}
        }
        if(best!=null){
            claims.put(id,best);renewed.put(id,now);assignedAt.put(id,now);
            return best;
        }
        // Extra members follow the same floor without blocking its entrance or claiming another's stop.
        if(old==null)for(RoomStep p:floors.get(current)){
            if(required.contains(key(p)) || claims.containsValue(p))continue;
            claims.put(id,p);old=p;break;
        }
        if(old!=null)renewed.put(id,now);
        return old;
    }
    // Between stops on one floor prefer a fully known level walk over returning to the
    // entrance tree's common ancestor. Every real next step is still checked in RadioGarrison.
    private RoomStep across(RoomStep from,RoomStep to,boolean xFirst){
        RoomStep first=null;
        int x=from.x(),z=from.z();
        while(x!=to.x() || z!=to.z()){
            if(x!=to.x() && (xFirst || z==to.z()))x+=Integer.signum(to.x()-x);
            else z+=Integer.signum(to.z()-z);
            RoomStep p=layout.get(x,from.y(),z);
            if(p==null || p.stair() || p==layout.entrance())return null;
            if(first==null)first=p;
        }
        return first;
    }
    RoomStep next(RoomStep from,RoomStep to){
        if(!from.stair() && from.y()==to.y() && from!=to &&
                Math.abs(from.x()-to.x())+Math.abs(from.z()-to.z())<=24){
            RoomStep first=across(from,to,true);
            if(first==null && from.x()!=to.x() && from.z()!=to.z())first=across(from,to,false);
            if(first!=null)return first;
        }
        return layout.next(from,to);
    }
    void reached(UUID id,RoomStep p){
        if(known && current!=null && p!=null && claims.get(id)==p && required.contains(key(p)))done.add(key(p));
    }
    String status(){
        if(!known)return "等待区块";
        if(current==null)return pending?"楼层不通":"";
        if(layout.truncated() && done.size()==total() && current.equals(floors.lastKey()))return "楼层未探明";
        return (occupied?"楼内争夺 ":done.size()==total()?"复查 ":"搜楼 ")+floor()+"层 "+done.size()+"/"+total();
    }
}
