package com.yourname.radaraddon.vs2;

public final class NativeShipRayRequest {
    final long targetShip,deadline=System.nanoTime()+500_000_000L;
    final double ax,ay,az,bx,by,bz;
    volatile NativeShipRayResult result;
    NativeShipRayRequest(long targetShip,double ax,double ay,double az,double bx,double by,double bz){
        this.targetShip=targetShip;this.ax=ax;this.ay=ay;this.az=az;this.bx=bx;this.by=by;this.bz=bz;
    }
    /** Null means pending. Expiration is never reported as a geometric miss. */
    public NativeShipRayResult result(){
        NativeShipRayResult ready=result;
        return ready!=null?ready:System.nanoTime()>deadline?new NativeShipRayResult("expired",null,0,0,0):null;
    }
    void fail(String reason){result=new NativeShipRayResult(reason,null,0,0,0);}
}
