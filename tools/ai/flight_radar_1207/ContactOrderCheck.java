package com.yourname.radaraddon.world;

/** Completion order must not become impact order; definite misses must not be retried. */
public final class ContactOrderCheck {
    static int checks;
    static void check(boolean value){checks++;if(!value)throw new AssertionError("check "+checks);}
    static ChunkFreeImpact impact(long tick,double fraction,long ship){return new ChunkFreeImpact(tick,fraction,null,ship);}
    public static void main(String[] args){
        var earlyGround=impact(10,.2,0);var lateHull=impact(10,.7,8);
        check(ChunkFreeImpact.first(earlyGround,lateHull)==earlyGround);
        check(ChunkFreeImpact.first(lateHull,earlyGround)==earlyGround);
        var oldHull=impact(9,.99,8);check(ChunkFreeImpact.first(earlyGround,oldHull)==oldHull);
        var oldGround=impact(9,.99,0);check(ChunkFreeImpact.first(lateHull,oldGround)==oldGround);
        var coincidentHull=impact(10,.2,8);check(ChunkFreeImpact.first(earlyGround,coincidentHull)==coincidentHull);
        check(ChunkFreeImpact.first(null,earlyGround)==earlyGround);
        for(String transientStatus:new String[]{"expired","queue-full","target-absent","incomplete","no-active-driver"}){
            check(ChunkFreePolicy.retryHull(transientStatus,1,100,101));
            check(ChunkFreePolicy.retryHull(transientStatus,2,100,110));
            check(!ChunkFreePolicy.retryHull(transientStatus,3,100,101));
            check(!ChunkFreePolicy.retryHull(transientStatus,1,100,111));
            check(!ChunkFreePolicy.retryHull(transientStatus,1,100,99));
        }
        for(String status:new String[]{"hit","miss","cancelled","invalid-target-dimension","invalid-segment","unsupported-shape"})
            check(!ChunkFreePolicy.retryHull(status,1,100,101));
        var sweep=new ChunkFreeGroundSweep();
        check(sweep.sweep(0,100,1,32,50,1,(x,z)->x==0?Integer.MIN_VALUE:80));
        check(sweep.missing); // The later known hit cannot erase the earlier unknown column.
        check(sweep.hitFraction>=.5 && sweep.hitFraction<=1);
        check(sweep.sweep(0,100,1,32,50,1,(x,z)->90));
        check(!sweep.missing && Math.abs(sweep.hitFraction-.2)<1e-12);
        check(!sweep.sweep(0,100,1,32,50,1,(x,z)->x==0?Integer.MAX_VALUE:Integer.MIN_VALUE,.25));
        check(!sweep.missing); // Unknown columns beyond an exact loaded hit are irrelevant.
        check(!sweep.sweep(0,100,1,32,50,1,(x,z)->Integer.MIN_VALUE,.25));
        check(sweep.missing); // Unknown prefix still delays the known hit.
        System.out.println("ContactOrderCheck PASS "+checks);
    }
}
