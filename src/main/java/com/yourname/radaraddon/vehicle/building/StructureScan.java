package com.yourname.radaraddon.vehicle.building;

import java.util.Arrays;
import java.util.List;

/**
 * One seed, resumed on the world thread. Read the fragment and a support halo before
 * detaching anything. The halo is never part of the returned fragment.
 */
public final class StructureScan {
    public static final int UNKNOWN=-1, AIR=0, SOLID=1, PART=2, WALL=3, EXCLUDED=4;
    public static final int SUPPORT_RADIUS=3, MIN_BLOCKS=6, MAX_BLOCKS=144;
    // Bound per-job storage and work even for an entirely solid region.
    private static final int MAX_CELLS=8192, MAX_READS=32768, COLUMN_DEPTH=24;
    private static final long[] NONE=new long[0];
    private static final int[] DX={0,1,-1,0,0,0}, DY={1,0,0,0,0,-1}, DZ={0,0,0,1,-1,0};
    private final long seed;
    private long[] keys=new long[64];
    private int[] table=new int[128];
    private byte[] halo=new byte[64], distance=new byte[64];
    private boolean[] walls=new boolean[64], grounded=new boolean[64], base=new boolean[64];
    private int count, cursor, face, used, reads;
    private boolean done;
    private List<StructureCluster> clusters=List.of();
    private long[] continuation=NONE;

    public StructureScan(int x,int y,int z){seed=key(x,y,z);}

    public int used(){return used;}
    public List<StructureCluster> clusters(){return clusters;}
    public long[] continuation(){return continuation.clone();}

    public static long key(int x,int y,int z) {
        return ((long)x&0x3ffffffL)<<38 | ((long)z&0x3ffffffL)<<12 | (y&0xfff);
    }
    public static int x(long p){return (int)(p>>38);}
    public static int y(long p){return (int)(p<<52>>52);}
    public static int z(long p){return (int)(p<<26>>38);}

    /** True when the job is finished. A missing boundary or excessive search leaves the world untouched. */
    public boolean step(StructureWorld world,int budget) {
        used=0;
        if (done || budget<=0) return done;
        if (count==0) {
            int kind=world.cell(x(seed),y(seed),z(seed));
            used++; reads++;
            if (kind!=PART && kind!=WALL) return done=true;
            append(seed,kind,0,0);
        }
        while (cursor<count) {
            if (used>=budget) return false;
            if (reads>=MAX_READS) return done=true;
            long p=keys[cursor];
            int side=face++;
            if (face==6) face=0;
            int depth=halo[cursor],dist=distance[cursor];
            // Beyond the normal halo, follow only continuous solid wall columns towards their base.
            if (depth<=SUPPORT_RADIUS || side==5 && walls[cursor]) {
                int nx=x(p)+DX[side],ny=y(p)+DY[side],nz=z(p)+DZ[side];
                long next=key(nx,ny,nz);
                if (find(next)<0) {
                    int kind=world.cell(nx,ny,nz);
                    used++; reads++;
                    if (kind==UNKNOWN) return done=true;
                    if (kind==SOLID) {
                        if (dist<=SUPPORT_RADIUS) return done=true;
                        grounded[cursor]=true;
                        // A side tie protects the local span. Only a load path from below braces a tall wall.
                        if (side==5 && walls[cursor]) base[cursor]=true;
                    } else if ((kind==WALL || kind==PART) && (depth<SUPPORT_RADIUS
                            || side==5 && walls[cursor] && kind==WALL)) {
                        if (count>=MAX_CELLS || depth>=SUPPORT_RADIUS+COLUMN_DEPTH) return done=true;
                        append(next,kind,count<MAX_BLOCKS ? 0 : depth+1,dist+1);
                    }
                }
            }
            if (face==0) cursor++;
        }
        resolve();
        return done=true;
    }

    private static long neighbor(long p,int d) {
        return key(x(p)+DX[d],y(p)+DY[d],z(p)+DZ[d]);
    }

    private void resolve() {
        // A floating pillar has no anchor. Only extend support up a wall proven to meet a base.
        int[] queue=new int[count];
        int tail=0;
        for (int i=0;i<count;i++) if (base[i]) queue[tail++]=i;
        for (int i=0;i<tail;i++) {
            int v=queue[i];
            int above=find(neighbor(keys[v],0));
            if (above>=0 && walls[above] && !base[above]) {
                base[above]=grounded[above]=true;
                queue[tail++]=above;
            }
        }
        for (int i=0;i<count;i++) if (grounded[i] && !base[i]) queue[tail++]=i;
        // One multi-source expansion tests support for the whole candidate instead of 144 independent scans.
        int start=0;
        for (int r=0;r<SUPPORT_RADIUS && start<tail;r++) {
            int end=tail;
            while (start<end) {
                long p=keys[queue[start++]];
                for (int d=0;d<6;d++) {
                    int j=find(neighbor(p,d));
                    if (j>=0 && !grounded[j]) {
                        grounded[j]=true;
                        queue[tail++]=j;
                    }
                }
            }
        }
        if (grounded[0]) return;

        // Keep smaller structures intact. Split oversized plates on 12x12 seams and volumes on 5x5x5 seams.
        int span=count>MAX_BLOCKS ? gridSpan() : 0;
        int head=0;
        tail=1;
        queue[0]=0;
        grounded[0]=true;
        long[] cut=new long[Math.min(count,6*MAX_BLOCKS)];
        int n=0;
        while (head<tail) {
            long p=keys[queue[head++]];
            for (int d=0;d<6;d++) {
                int j=find(neighbor(p,d));
                if (j<0 || grounded[j]) continue;
                grounded[j]=true;
                if (j>=MAX_BLOCKS || span>0 && !sameGrid(keys[j],span)) cut[n++]=keys[j];
                else queue[tail++]=j;
            }
        }
        long[] selected=new long[tail];
        for (int i=0;i<tail;i++) selected[i]=keys[queue[i]];
        clusters=List.of(new StructureCluster(selected));
        continuation=Arrays.copyOf(cut,n);
    }

    private int gridSpan() {
        boolean width=false,height=false,length=false;
        for (int i=1;i<MAX_BLOCKS;i++) {
            width|=x(keys[i])!=x(seed);
            height|=y(keys[i])!=y(seed);
            length|=z(keys[i])!=z(seed);
        }
        int dimensions=(width?1:0)+(height?1:0)+(length?1:0);
        return dimensions==3 ? 5 : dimensions==2 ? 12 : MAX_BLOCKS;
    }

    private boolean sameGrid(long p,int span) {
        return Math.floorDiv(x(p),span)==Math.floorDiv(x(seed),span)
                && Math.floorDiv(y(p),span)==Math.floorDiv(y(seed),span)
                && Math.floorDiv(z(p),span)==Math.floorDiv(z(seed),span);
    }

    // The table stores one-based indices into the BFS queue, so the packed origin is a valid key.
    private int slot(long p) {
        long h=(p^(p>>>32))*0x9e3779b97f4a7c15L;
        int mask=table.length-1;
        int at=(int)(h>>>32)&mask;
        while (table[at]!=0 && keys[table[at]-1]!=p) at=(at+1)&mask;
        return at;
    }
    private int find(long p){return table[slot(p)]-1;}

    private void append(long p,int kind,int depth,int dist) {
        if (count==keys.length) {
            int capacity=count*2;
            keys=Arrays.copyOf(keys,capacity);
            halo=Arrays.copyOf(halo,capacity);
            distance=Arrays.copyOf(distance,capacity);
            walls=Arrays.copyOf(walls,capacity);
            grounded=Arrays.copyOf(grounded,capacity);
            base=Arrays.copyOf(base,capacity);
            table=new int[capacity*2];
            for (int i=0;i<count;i++) table[slot(keys[i])]=i+1;
        }
        keys[count]=p;
        walls[count]=kind==WALL;
        halo[count]=(byte)depth;
        distance[count]=(byte)Math.min(SUPPORT_RADIUS+1,dist);
        table[slot(p)]=++count;
    }
}
