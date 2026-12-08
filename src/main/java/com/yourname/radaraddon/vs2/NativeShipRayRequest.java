package com.yourname.radaraddon.vs2;

public final class NativeShipRayRequest {
    final long targetShip,deadline=System.nanoTime()+500_000_000L;
    final double ax,ay,az,bx,by,bz;
    volatile NativeShipRayResult result;
    private volatile boolean cancelled;
    NativeShipRayRequest(long targetShip,double ax,double ay,double az,double bx,double by,double bz){
        this.targetShip=targetShip;this.ax=ax;this.ay=ay;this.az=az;this.bx=bx;this.by=by;this.bz=bz;
    }
    /** Null means pending. Expiration is never reported as a geometric miss. */
    public NativeShipRayResult result(){
        if (cancelled) return new NativeShipRayResult("cancelled",null,0,0,0);
        NativeShipRayResult ready=result;
        return System.nanoTime()>deadline?new NativeShipRayResult("expired",null,0,0,0):ready;
    }
    public void cancel(){cancelled=true;}
    boolean inactive(){return cancelled || System.nanoTime()>deadline;}
    void fail(String reason){result=new NativeShipRayResult(reason,null,0,0,0);}
}
