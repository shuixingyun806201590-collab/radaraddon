package com.yourname.radaraddon.vs2;

/** Immutable result only; never contains a world, entity, or native resource. */
public record NativeShipRayResult(String status,NativeVoxelRayHit voxel,double worldX,double worldY,double worldZ) {
    public boolean hit(){return "hit".equals(status)&&voxel!=null&&voxel.hit();}
}
