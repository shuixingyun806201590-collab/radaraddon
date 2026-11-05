package com.yourname.radaraddon.munitions.big_cannon;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
/** The projectile's next contact resolves the next layer. Never punch a fixed patch ahead. */
public final class NavalShellBreach {
    private NavalShellBreach(){}
    /** User 10-31: AP/APHE holes were 1x1 ("这个1x1的面太小了"); each pierced layer is now a 3x3 face across the hit face. */
    public static final int HOLE_RADIUS=1;
    public static void punchLayers(Level level,BlockPos first,Direction face,int layers){if(layers>0)punchLayer(level,first,face);}
    public static void punchLayer(Level level,BlockPos center,Direction face){
        if(level instanceof ServerLevel server)com.yourname.radaraddon.munitions.BlastDestroyPass.breakSolid(server,center);
    }
    /**
     * NG-N3 AP layer: dose x{@code doseScale} (>=1, spare energy) on the hit cell and the ring around it in the plane of the hit face
     * (3x3); true when the hit cell is now air (the ring never decides whether the shell carries on).
     */
    public static boolean punchLayer(Level level,BlockPos center,Direction face,double doseScale){
        if(!(level instanceof ServerLevel server))return false;
        com.yourname.radaraddon.munitions.BlastDestroyPass.breakSolid(server,center,doseScale);
        boolean cleared=server.getBlockState(center).isAir();
        Direction.Axis axis=face==null?Direction.Axis.Y:face.getAxis();
        for(int a=-HOLE_RADIUS;a<=HOLE_RADIUS;a++)for(int b=-HOLE_RADIUS;b<=HOLE_RADIUS;b++){
            if(a==0&&b==0)continue;
            BlockPos p=switch(axis){
                case X->center.offset(0,a,b);
                case Y->center.offset(a,0,b);
                case Z->center.offset(a,b,0);
            };
            if(!server.getBlockState(p).isAir())com.yourname.radaraddon.munitions.BlastDestroyPass.breakSolid(server,p,doseScale);
        }
        return cleared;
    }
}
