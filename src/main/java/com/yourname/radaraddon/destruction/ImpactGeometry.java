package com.yourname.radaraddon.destruction;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Pure face-entry geometry for {@link ImpactPoint}; no level access, tested by test_weapon_destruction.py. */
public final class ImpactGeometry {
    private ImpactGeometry(){}
    /**
     * Stand-off from the face, in blocks: outside the struck block, still inside the cell in front of it.
     * {@link #standoff} applies it along the face normal (the OP-01 layer table assumes this: normal incidence,
     * 0.25 outside the face, layer centres at 0.75/1.75/...). The old {@link #entry} backs off along its guessed line.
     */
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

    /**
     * First entry of the motion segment {@code from}->{@code to} into unit block (bx,by,bz) (slab method) and the
     * face it crosses. Null when the segment starts inside (or on) the block, misses it, or stops short of it.
     * Edge or corner entries (several axes enter at the same parameter) take the first axis in x, y, z order.
     */
    public static ImpactFace segmentEntry(Vec3 from,Vec3 to,int bx,int by,int bz){
        if(from==null||to==null)return null;
        double[] o={from.x,from.y,from.z},v={to.x-from.x,to.y-from.y,to.z-from.z},lo={bx,by,bz};
        for(int i=0;i<3;i++)if(!Double.isFinite(o[i])||!Double.isFinite(v[i]))return null;
        double enter=Double.NEGATIVE_INFINITY,exit=Double.POSITIVE_INFINITY;int axis=-1;
        for(int i=0;i<3;i++){
            if(Math.abs(v[i])<1e-12){
                if(o[i]<lo[i]||o[i]>lo[i]+1)return null;
                continue;
            }
            double a=(lo[i]-o[i])/v[i],b=(lo[i]+1-o[i])/v[i];
            double near=Math.min(a,b),far=Math.max(a,b);
            if(near>enter){enter=near;axis=i;}
            exit=Math.min(exit,far);
        }
        if(axis<0||enter<=0||enter>1||enter>exit)return null;
        Vec3 point=new Vec3(o[0]+v[0]*enter,o[1]+v[1]*enter,o[2]+v[2]*enter);
        Direction face=axis==0?(v[0]>0?Direction.WEST:Direction.EAST)
            :axis==1?(v[1]>0?Direction.DOWN:Direction.UP)
            :(v[2]>0?Direction.NORTH:Direction.SOUTH);
        return new ImpactFace(point,face);
    }

    /** {@code point} moved {@link #STANDOFF} out along the face normal. */
    public static Vec3 standoff(Vec3 point,Direction face){
        return point.add(face.getStepX()*STANDOFF,face.getStepY()*STANDOFF,face.getStepZ()*STANDOFF);
    }

}
