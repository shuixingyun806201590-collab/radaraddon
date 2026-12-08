package com.yourname.radaraddon.vs2;

import org.joml.Matrix4dc;
import org.joml.Vector3d;

/** Immutable relative segment, captured on the server thread; no mutable ship pose crosses threads. */
public record NativeShipRayFrame(double ax,double ay,double az,double bx,double by,double bz) {
    public static NativeShipRayFrame capture(Matrix4dc previousWorldToShip, Matrix4dc currentWorldToShip,
            double ax,double ay,double az,double bx,double by,double bz) {
        var a=previousWorldToShip.transformPosition(new Vector3d(ax,ay,az));
        var b=currentWorldToShip.transformPosition(new Vector3d(bx,by,bz));
        if(!Double.isFinite(a.x+a.y+a.z+b.x+b.y+b.z))throw new IllegalArgumentException("non-finite ship ray pose");
        return new NativeShipRayFrame(a.x,a.y,a.z,b.x,b.y,b.z);
    }
}
