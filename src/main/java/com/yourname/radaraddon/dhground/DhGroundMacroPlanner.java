package com.yourname.radaraddon.dhground;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.LongPredicate;

/** Pure bounded scheduler. Call under the owning worker's epoch gate. */
public final class DhGroundMacroPlanner {
    private static final int C=DhGroundMacroData.CELL;
    private static final int LIMIT=8192, ATTEMPTS=128;
    private static final long RETRY=300_000_000_000L;
    public record Cell(int x,int z) {}
    private record Offset(int x,int z,long d2) {}
    private static final List<Offset> ORDER=offsets();
    private final LinkedHashMap<Long,Long> misses=new LinkedHashMap<>();
    private int cursor;
    private static List<Offset> offsets(){
        var all=new ArrayList<Offset>();
        for(int x=-50;x<=50;x++)for(int z=-50;z<=50;z++){
            long d2=(long)x*x+(long)z*z;
            // Anchor may differ from camera by up to one cell; reserve margin.
            if(d2>=81 && d2<=2401)all.add(new Offset(x,z,d2));
        }
        all.sort(Comparator.comparingLong(Offset::d2).thenComparingInt(Offset::x).thenComparingInt(Offset::z));
        return List.copyOf(all);
    }
    public int candidateCount(){return ORDER.size();}
    public void reanchor(){cursor=0;}
    public void clear(){cursor=0;misses.clear();}
    public int missedCount(){return misses.size();}
    public void miss(Cell cell,long now){
        long key=DhGroundMacroData.key(cell.x(),cell.z());
        misses.remove(key);misses.put(key,now);
        while(misses.size()>LIMIT)misses.remove(misses.keySet().iterator().next());
    }
    public Cell next(int ax,int az,long now,LongPredicate known){
        for(int i=0;i<ATTEMPTS;i++){
            Offset o=ORDER.get(cursor);
            cursor=(cursor+1)%ORDER.size();
            long x=(long)ax+o.x(),z=(long)az+o.z();
            long wx=x*C,wz=z*C;
            if(wx<-29980000L||wx+C>29980000L||wz<-29980000L||wz+C>29980000L)continue;
            long key=DhGroundMacroData.key((int)x,(int)z);
            if(known.test(key))continue;
            Long last=misses.get(key);
            if(last!=null && now-last<RETRY)continue;
            return new Cell((int)x,(int)z);
        }
        return null;
    }
}
