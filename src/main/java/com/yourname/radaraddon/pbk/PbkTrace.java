package com.yourname.radaraddon.pbk;

import com.yourname.radaraddon.vs2.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;

public final class PbkTrace {
    private PbkTrace(){}
    public static boolean worldReady(Level level,Vec3 a,Vec3 b){
        return PbkVoxelTrace.count(a.x,a.y,a.z,b.x,b.y,b.z,(x,y,z)->
                level.getChunkSource().getChunkNow(x>>4,z>>4)==null?3:0)==0;
    }
    public static WorldShipRayCheck contact(Level level,Vec3 a,Vec3 b,long skip){
        if(!VsPhysics.isLiveLevel(level))return null;
        // The voxel sweep visits resident world sections and still checks ship geometry.
        if(!com.yourname.radaraddon.world.RiderChunkGate.chunkFree()&&!worldReady(level,a,b))return null;
        var ships=new ArrayList<WorldShipRayTarget>();
        for(Object ship:VsPhysics.rayShips(level,a,b))ships.add(new WorldShipRayTarget(ship,VsPhysics.shipId(ship),VsPhysics.worldBounds(ship)));
        return WorldShipRayClip.clipMunition(level,a,b,skip,ships);
    }
    /** 自 at 向下 depth 格内先遇到流体（而非实心方块）即为水面上空。只读已加载区块，未加载返回 false。 */
    public static boolean waterBelow(Level level,Vec3 at,double depth){
        int x=(int)Math.floor(at.x),z=(int)Math.floor(at.z),top=(int)Math.floor(at.y);
        var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
        if(chunk==null)return false;
        for(int y=top;y>=top-(int)depth;y--){
            var state=chunk.getBlockState(new BlockPos(x,y,z));
            if(!state.getFluidState().isEmpty())return true;
            if(!state.isAir())return false;
        }
        return false;
    }
    public static int armor(Level level,Vec3 a,Vec3 b){
        if(!VsPhysics.isLiveLevel(level))return 3;
        int n=localArmor(level,a,b);
        if(n>=3)return 3;
        for(Object ship:VsPhysics.rayShips(level,a,b)){
            AABB bounds=VsPhysics.localBounds(ship);
            Vec3 la=VsPhysics.pointToLocal(ship,a,false),lb=VsPhysics.pointToLocal(ship,b,false);
            if(bounds==null||la==null||lb==null)return 3;
            double[] interval=PbkVoxelTrace.interval(new double[]{la.x,la.y,la.z},new double[]{lb.x,lb.y,lb.z},
                    new double[]{bounds.minX,bounds.minY,bounds.minZ},new double[]{bounds.maxX,bounds.maxY,bounds.maxZ});
            if(interval==null)continue;
            Vec3 delta=lb.subtract(la);
            n+=localArmor(VsPhysics.shipLevel(level,ship),la.add(delta.scale(interval[0])),la.add(delta.scale(interval[1])));
            if(n>=3)return 3;
        }
        return n;
    }
    private static int localArmor(Level level,Vec3 a,Vec3 b){
        return PbkVoxelTrace.count(a.x,a.y,a.z,b.x,b.y,b.z,(x,y,z)->{
            var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
            if(chunk==null)return 3;
            var p=new BlockPos(x,y,z);var state=chunk.getBlockState(p);
            if(state.is(Blocks.IRON_BLOCK))return 1;
            if(state.getDestroySpeed(level,p)<0)return 3;
            return 0;
        });
    }
}
