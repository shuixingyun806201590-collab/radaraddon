package com.yourname.radaraddon.destruction;

import net.minecraft.world.phys.Vec3;

/** Pure face-entry geometry for {@link ImpactPoint}; no level access, tested by test_weapon_destruction.py. */
public final class ImpactGeometry {
    private ImpactGeometry(){}
    /** Stand-off from the face, in blocks: outside the struck block, still inside the cell in front of it. */
    static final double STANDOFF=.25;

    /**
     * Point just outside the face of block (bx,by,bz) that the segment from {@code from} to the block centre
     * enters through. {@code from} inside the block (or degenerate) gives the block centre.
     */
    public static Vec3 entry(Vec3 from,int bx,int by,int bz){
        Vec3 center=new Vec3(bx+.5,by+.5,bz+.5);
        if(from==null||!Double.isFinite(from.x)||!Double.isFinite(from.y)||!Double.isFinite(from.z))return center;
        Vec3 d=center.subtract(from);
        double length=Math.sqrt(d.lengthSqr());
        if(length<1e-9)return center;
        double enter=0;
        double[] o={from.x,from.y,from.z},v={d.x,d.y,d.z},lo={bx,by,bz};
        for(int i=0;i<3;i++){
            if(Math.abs(v[i])<1e-12){if(o[i]<lo[i]||o[i]>lo[i]+1)return center;continue;}
            double a=(lo[i]-o[i])/v[i],b=(lo[i]+1-o[i])/v[i];
            enter=Math.max(enter,Math.min(a,b));
        }
        if(enter<=0)return center; // already inside the block
        Vec3 face=from.add(d.scale(enter));
        return face.subtract(d.scale(STANDOFF/length));
    }

}
