package com.yourname.radaraddon.vs2;

public final class NativeShipRayRequest {
    final long targetShip,deadline=System.nanoTime()+500_000_000L;
    final double ax,ay,az,bx,by,bz;
    final NativeShipRayFrame frame;
    private static final NativeShipRayResult CANCELLED = new NativeShipRayResult("cancelled",null,0,0,0);
    private static final NativeShipRayResult EXPIRED = new NativeShipRayResult("expired",null,0,0,0);
    private volatile NativeShipRayResult result;
    private volatile boolean cancelled;
    NativeShipRayRequest(long targetShip,double ax,double ay,double az,double bx,double by,double bz){
        this(targetShip,ax,ay,az,bx,by,bz,null);
    }
    NativeShipRayRequest(long targetShip,double ax,double ay,double az,double bx,double by,double bz,NativeShipRayFrame frame){
        this.targetShip=targetShip;this.ax=ax;this.ay=ay;this.az=az;this.bx=bx;this.by=by;this.bz=bz;
        this.frame=frame;
    }
    /** Null means pending. Expiration is never reported as a geometric miss. */
    public NativeShipRayResult result(){
        if (cancelled) return CANCELLED;
        NativeShipRayResult ready=result;
        // A server stall must not erase a contact already computed in time. The
        // server queue separately bounds segment age and checks entity identity.
        return ready != null ? ready : expired() ? EXPIRED : null;
    }
    public void cancel(){cancelled=true;}
    private boolean expired(){return System.nanoTime()-deadline>=0;}
    boolean inactive(){return cancelled || expired();}
    void complete(NativeShipRayResult value){
        if (result == null) result = cancelled ? CANCELLED : expired() ? EXPIRED : value;
    }
    void fail(String reason){complete(new NativeShipRayResult(reason,null,0,0,0));}
}
