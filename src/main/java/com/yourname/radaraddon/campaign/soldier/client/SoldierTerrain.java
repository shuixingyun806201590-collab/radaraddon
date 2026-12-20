package com.yourname.radaraddon.campaign.soldier.client;

import com.yourname.radaraddon.campaign.soldier.SoldierFooting;
import com.yourname.radaraddon.campaign.soldier.SoldierMob;
import com.yourname.radaraddon.campaign.soldier.SoldierRigState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Client-only. Probe collision surfaces once per tick for nearby visible bodies. */
final class SoldierTerrain {
    private SoldierTerrain(){}
    private static float surface(Level level,double x,double y,double z){
        BlockPos p=BlockPos.containing(x,y+.61,z);
        if(level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)==null)return 0;
        for(int i=0;i<3;i++,p=p.below()){
            VoxelShape shape=level.getBlockState(p).getCollisionShape(level,p);
            if(shape.isEmpty())continue;
            double top=shape.max(Direction.Axis.Y,z-p.getZ(),x-p.getX())+p.getY()-y;
            if(top>=-.61 && top<=.61)return (float)top;
            if(top>.61)return 0;
        }
        return 0;
    }
    private static boolean wall(Level level,double x,double y,double z){
        BlockPos p=BlockPos.containing(x,y,z);
        return level.getChunkSource().getChunkNow(p.getX()>>4,p.getZ()>>4)!=null
                && !level.getBlockState(p).getCollisionShape(level,p).isEmpty();
    }
    static void sample(SoldierMob s,SoldierRigState r,float age,float dt,int lod){
        SoldierFooting f=s.fieldPose.feet;
        if(dt==0)return;
        if(f.sampled!=s.tickCount){
            f.sampled=s.tickCount;
            f.grounded=s.onGround();
            f.water=s.isInWater() && !s.isUnderWater()?1:0;
            f.left=f.right=f.grade=f.passage=0;
            if(lod==0 && !s.isPassenger() && r.flat<.99f && f.water==0){
                double yaw=Math.toRadians(r.pelvisYaw+r.legOffset);
                double c=Math.cos(yaw),d=Math.sin(yaw),x=s.getX(),y=s.getY(),z=s.getZ();
                Level l=s.level();
                if(f.grounded){
                    float a=SoldierFooting.reach(r,0),b=SoldierFooting.reach(r,1);
                    f.right=surface(l,x+.125*c-d*a,y,z+.125*d+c*a);
                    f.left=surface(l,x-.125*c-d*b,y,z-.125*d+c*b);
                    f.grade=surface(l,x-.48*d,y,z+.48*c)-surface(l,x+.48*d,y,z-.48*c);
                }
                if(wall(l,x+.64*c,y+1,z+.64*d) && wall(l,x-.64*c,y+1,z-.64*d))f.passage=1;
            }
        }
        f.advance(age,dt,(float)Math.min(s.getY()-s.yo,s.getDeltaMovement().y));
    }
}
