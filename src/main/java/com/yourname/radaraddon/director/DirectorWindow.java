package com.yourname.radaraddon.director;

/**
 * Distance 2 enters ENTITY_TICKING at the ticket, FULL two chunks further out.
 * The requested radius includes both outer rings. At most 49 tickets and 121 FULL chunks.
 */
final class DirectorWindow {
    static final int DISTANCE=2, DEFAULT_RADIUS=4, MAX_RADIUS=5;
    private final DirectorTicketOps ops;
    private final int[] xs=new int[49], zs=new int[49];
    private int count, x, z, radius;

    DirectorWindow(DirectorTicketOps ops) { this.ops=ops; }
    static int clamp(int r) { return Math.max(DISTANCE,Math.min(MAX_RADIUS,r)); }
    int size() { return count; }
    int coverage() { return count==0 ? 0 : (2*radius+1)*(2*radius+1); }

    private void remove(int index) {
        ops.drop(xs[index],zs[index]);
        --count;
        xs[index]=xs[count];
        zs[index]=zs[count];
    }
    void clear() {
        while(count>0) remove(count-1);
        radius=0;
    }
    void renew() {
        for(int i=0;i<count;i++) ops.put(xs[i],zs[i]);
    }
    void move(int cx,int cz,int requested) {
        int r=clamp(requested), inner=r-DISTANCE;
        if(radius==r && cx==x && cz==z) return;
        // The intersection survives. Never hold two windows, even for a single tick on a cut.
        for(int i=count-1;i>=0;i--)
            if(Math.abs((long)xs[i]-cx)>inner || Math.abs((long)zs[i]-cz)>inner) remove(i);
        for(int dx=-inner;dx<=inner;dx++) for(int dz=-inner;dz<=inner;dz++) {
            int a=cx+dx,b=cz+dz;
            if(Math.abs((long)a-x)<=radius-DISTANCE && Math.abs((long)b-z)<=radius-DISTANCE) continue;
            // Record before insertion, so an exception half way through Forge registration is reversible.
            xs[count]=a; zs[count]=b; count++;
            ops.put(a,b);
        }
        x=cx; z=cz; radius=r;
    }
}

interface DirectorTicketOps {
    void put(int x,int z);
    void drop(int x,int z);
}
