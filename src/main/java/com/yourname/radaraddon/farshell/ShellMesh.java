package com.yourname.radaraddon.farshell;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.util.BitSet;

/** Six greedy passes over sparse occupied cells. Coordinates are relative to the snapshot minimum.
 * Each rectangle is 3 unsigned starts, two spans, a face direction and an RGB565 material. */
public record ShellMesh(int sx,int sy,int sz,int[] faces) {
    public static final int MAX_FACES=60000;
    public static final int MAX_CELLS=131072;
    static final long[] STEP={1L<<32,1L<<16,1};
    public static long key(int x,int y,int z){return (long)x<<32|(long)y<<16|z;}
    public static int axis(long k,int axis){return (int)(k>>>(32-axis*16))&65535;}
    public static int rgb(int c){return (c>>8&0xf800)|(c>>5&0x7e0)|(c>>3&31);}
    public static int expand(int c){return (c>>11&31)*255/31<<16 | (c>>5&63)*255/63<<8 | (c&31)*255/31;}
    public int bytes(){return faces.length*4+12;}
    public int count(){return faces.length/4;}

    public static ShellMesh bake(int sx,int sy,int sz,long[] xyz,int[] colors,BitSet destroyed){
        Long2IntOpenHashMap cells=new Long2IntOpenHashMap(xyz.length);
        cells.defaultReturnValue(-1);
        for(int i=0;i<xyz.length;i++)if(!destroyed.get(i))cells.put(xyz[i],i);
        IntArrayList out=new IntArrayList(Math.min(8192,xyz.length*4));
        byte[] open=new byte[xyz.length];
        for(int i=0;i<xyz.length;i++){
            if(destroyed.get(i))continue;
            for(int a=0;a<3;a++){
                if(!cells.containsKey(xyz[i]-STEP[a]))open[i]|=1<<(a*2);
                if(!cells.containsKey(xyz[i]+STEP[a]))open[i]|=2<<(a*2);
            }
        }
        for(int side=0;side<6;side++){
            int axis=side/2,bit=1<<side;
            long du=STEP[(axis+1)%3],dv=STEP[(axis+2)%3];
            for(int i=0;i<xyz.length;i++){
                if((open[i]&bit)==0)continue;
                int c=colors[i],w=1,h=1;
                long k=xyz[i];
                while(matches(cells.get(k+w*du),c,colors,open,bit))w++;
                rows: while(true){
                    for(int u=0;u<w;u++)if(!matches(cells.get(k+h*dv+u*du),c,colors,open,bit))break rows;
                    h++;
                }
                for(int v=0;v<h;v++)for(int u=0;u<w;u++)open[cells.get(k+v*dv+u*du)]&=~bit;
                out.add((int)(k>>>32));out.add((int)k);out.add(w<<16|h);out.add(side<<16|c);
                if(out.size()>4*MAX_FACES)throw new IllegalArgumentException("far mesh face budget");
            }
        }
        return new ShellMesh(sx,sy,sz,out.toIntArray());
    }
    private static boolean matches(int index,int color,int[] colors,byte[] open,int mask){
        return index>=0 && (open[index]&mask)!=0 && colors[index]==color;
    }
}
