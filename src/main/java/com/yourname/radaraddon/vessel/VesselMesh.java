package com.yourname.radaraddon.vessel;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.Arrays;

import static com.yourname.radaraddon.vessel.VesselCells.*;

/** A mask per direction, indexed sparsely so that long wings do not allocate a dense bounding volume. */
public record VesselMesh(int step,int[] faces) {
    public static final int MAX_QUADS=65536;
    public int count() { return faces.length/4; }

    public static Int2IntOpenHashMap vote(VesselCells source,int step) {
        var cells=new Int2IntOpenHashMap(source.positions().length);
        cells.defaultReturnValue(-1);
        var votes=new Long2IntOpenHashMap();
        for (int i=0;i<source.positions().length;i++) {
            int k=source.positions()[i], m=source.materials()[i];
            if (step==1) { cells.put(k,m); continue; }
            int key=key(axis(k,0)/step,axis(k,1)/step,axis(k,2)/step);
            m&=MASK|DETAIL;
            long group=(long)key<<32;
            int score=votes.addTo(group|m,1)+1;
            int prev=cells.get(key);
            if (prev<0 || (m&DETAIL)>(prev&DETAIL)
                    || ((m&DETAIL)==(prev&DETAIL) && (score>votes.get(group|prev)
                    || (score==votes.get(group|prev) && m<prev)))) cells.put(key,m);
        }
        return cells;
    }

    public static VesselMesh bake(VesselCells input,int step) {
        var cells=vote(input,step);
        var mask=new Int2IntOpenHashMap(cells.size());
        mask.defaultReturnValue(-1);
        int[] keys=cells.keySet().toIntArray();
        Arrays.sort(keys);
        var out=new IntArrayList();
        for (int side=0;side<6;side++) {
            int a=side/2, end=side&1, u=(a+1)%3, v=(a+2)%3;
            mask.clear();
            for (int k:keys) {
                int m=cells.get(k), other=cells.get(neighbor(k,a,end*2-1));
                if (other>=0 && edge(m,a,end)==end && edge(other,a,1-end)==1-end
                        && covers(m,other,u) && covers(m,other,v)) continue;
                // A blocked rim on the outward plane darkens the exposed face.
                int front=neighbor(k,a,end*2-1), occ=0;
                if (front>=0) {
                    if (cells.containsKey(neighbor(front,u,-1))) occ++;
                    if (cells.containsKey(neighbor(front,u,1))) occ++;
                    if (cells.containsKey(neighbor(front,v,-1))) occ++;
                    if (cells.containsKey(neighbor(front,v,1))) occ++;
                }
                mask.put(k,(m&~DETAIL) | Math.min(3,occ)<<29);
            }
            for (int k:keys) {
                int value=mask.get(k);
                if (value<0) continue;
                int w=1,h=1;
                if (full(value,u))
                    while (axis(k,u)+w<1024 && mask.get(k+w*DELTA[u])==value) w++;
                if (full(value,v)) {
                    rows: while (axis(k,v)+h<1024) {
                        int row=k+h*DELTA[v];
                        for (int i=0;i<w;i++) if (mask.get(row+i*DELTA[u])!=value) break rows;
                        h++;
                    }
                }
                for (int j=0;j<h;j++) for (int i=0;i<w;i++) mask.remove(k+j*DELTA[v]+i*DELTA[u]);
                if (out.size()>=MAX_QUADS*4) return null;
                out.add(k); out.add(value); out.add(w<<16 | h); out.add(side);
            }
        }
        return new VesselMesh(step,out.toIntArray());
    }
    private static boolean covers(int self,int other,int axis) {
        return edge(other,axis,0)<=edge(self,axis,0) && edge(other,axis,1)>=edge(self,axis,1);
    }
    private static boolean full(int m,int a) { return edge(m,a,1)-edge(m,a,0)==1; }
}
