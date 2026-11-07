package com.yourname.radaraddon.client.worldmap;

import java.util.BitSet;

/** One world-aligned battle overview. Each completed patch has 64 real generator samples at the native disk LOD. */
final class WorldMapOverview {
    static final int LOD=7, STEP=1<<LOD, PATCH=8*STEP, SECTOR=4*PATCH, SIDE=20;
    final int centerX,centerZ;
    final BitSet covered=new BitSet(SIDE*SIDE);
    int cursor;
    long expires;

    WorldMapOverview(int sectorX,int sectorZ) {
        centerX=sectorX*SECTOR+SECTOR/2;
        centerZ=sectorZ*SECTOR+SECTOR/2;
    }
    /** Visit concentric square rings so even a short recording grows a continuous central footprint. */
    long patch(int index) {
        int side=2;
        while(index>=side*side)side+=2;
        int offset=index-(side-2)*(side-2),edge=side-1,low=-side/2,high=side/2-1;
        int x,z;
        if(offset<edge){x=low+offset;z=low;}
        else if(offset<2*edge){x=high;z=low+offset-edge;}
        else if(offset<3*edge){x=high-(offset-2*edge);z=high;}
        else{x=low;z=high-(offset-3*edge);}
        return ((long)(centerX+x*PATCH)<<32)|((centerZ+z*PATCH)&0xffffffffL);
    }
    void advance(){cursor=(cursor+1)%(SIDE*SIDE);}
    boolean complete(){return covered.cardinality()==SIDE*SIDE;}
}
