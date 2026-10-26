package com.yourname.radaraddon.linecharge;

/** Server-wide per-tick work allowance shared by every line charge; work that does not fit waits for the next tick. */
public final class LineChargeBudget {
    public static final int TERRAIN_PER_TICK=128,BLOCKS_PER_TICK=256;
    /** Entity box queries per tick (16 m corridor buckets). */
    public static final int BUCKETS_PER_TICK=8;
    /** Column positions tested (cheap arithmetic, no world read) per tick, so a diagonal corridor's box cannot spin. */
    public static final int SCAN_PER_TICK=8192;
    private long tick=Long.MIN_VALUE;
    private int terrain,blocks,buckets,scan;
    public void begin(long now){
        if(now==tick)return;
        tick=now;terrain=TERRAIN_PER_TICK;blocks=BLOCKS_PER_TICK;buckets=BUCKETS_PER_TICK;scan=SCAN_PER_TICK;
    }
    public int terrain(){return terrain;}
    public int blocks(){return blocks;}
    public boolean takeTerrain(){if(terrain<=0)return false;terrain--;return true;}
    public void spendBlocks(int n){blocks=Math.max(0,blocks-Math.max(0,n));}
    public boolean takeBucket(){if(buckets<=0)return false;buckets--;return true;}
    public boolean takeScan(){if(scan<=0)return false;scan--;return true;}
}
