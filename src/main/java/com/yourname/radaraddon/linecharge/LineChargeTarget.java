package com.yourname.radaraddon.linecharge;

import java.util.UUID;

/** A world object the corridor may hit, copied out of the level (handle is the live object for the adapter only). */
public final class LineChargeTarget {
    public static final int LIVING=0,VEHICLE=1,NAVAL_MINE=2,SHIP=3,GHOST_MINE=4;
    public final int kind;
    public final UUID uuid;
    public final long id;
    public final double x,y,z,halfWidth;
    /** World box (ships). */
    public final double minX,minY,minZ,maxX,maxY,maxZ;
    public final Object handle;
    public LineChargeTarget(int kind,UUID uuid,long id,double x,double y,double z,double halfWidth,Object handle){
        this(kind,uuid,id,x,y,z,halfWidth,x-halfWidth,y,z-halfWidth,x+halfWidth,y,z+halfWidth,handle);
    }
    public LineChargeTarget(int kind,UUID uuid,long id,double x,double y,double z,double halfWidth,
                            double minX,double minY,double minZ,double maxX,double maxY,double maxZ,Object handle){
        this.kind=kind;this.uuid=uuid;this.id=id;this.x=x;this.y=y;this.z=z;this.halfWidth=halfWidth;
        this.minX=minX;this.minY=minY;this.minZ=minZ;this.maxX=maxX;this.maxY=maxY;this.maxZ=maxZ;this.handle=handle;
    }
}
