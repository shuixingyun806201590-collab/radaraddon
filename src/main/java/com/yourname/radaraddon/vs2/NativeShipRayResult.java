package com.yourname.radaraddon.vs2;

/** Immutable result only; never contains a world, entity, or native resource. */
public record NativeShipRayResult(String status,NativeVoxelRayHit voxel,double worldX,double worldY,double worldZ,
        double localX,double localY,double localZ) {
    public NativeShipRayResult(String status,NativeVoxelRayHit voxel,double worldX,double worldY,double worldZ){
        this(status,voxel,worldX,worldY,worldZ,Double.NaN,Double.NaN,Double.NaN);
    }
    public boolean hit(){return "hit".equals(status)&&voxel!=null&&voxel.hit();}
}
