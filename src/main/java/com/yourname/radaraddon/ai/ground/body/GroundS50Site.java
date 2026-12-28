package com.yourname.radaraddon.ai.ground.body;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Loaded-only S50 clearance. The temporary WEST and rotated TAOV shapes exist at assembly
 * altitude only. The much smaller folded body needs a continuous path to its four feet. */
public final class GroundS50Site {
    private GroundS50Site(){}
    public static final int CHUNK=-1, ASSEMBLY_BLOCK=-2, SHIP_OVERLAP=-3, RESERVED=-4, MAX_ACTIVE=-5,
            SCHEMATIC_MISSING=-6, FOOTING=-7, LIVING=-8, HEIGHT=-9;
    private static final String[] REASONS={"OK","CHUNK","ASSEMBLY_BLOCK","SHIP_OVERLAP","RESERVED",
            "MAX_ACTIVE","SCHEMATIC_MISSING","FOOTING","LIVING","HEIGHT"};
    private static final int[] LIFTS={0,12,24,36,42,48};
    private static final long[] LAST=new long[REASONS.length];
    public static String reason(int code){
        return code<0 && code>-REASONS.length?REASONS[-code]:"OK";
    }
    public static void reject(ServerLevel l,Vec3 at,int code){
        if(code>=0||code<=-REASONS.length)return;
        long now=l.getGameTime()+1;
        if(LAST[-code]>0 && now>=LAST[-code] && now-LAST[-code]<100)return;
        LAST[-code]=now;
        RadarAddonMod.LOGGER.warn("[S50] spawn rejected reason={} at={}",reason(code),at);
    }
    static void reset(){java.util.Arrays.fill(LAST,0);}

    /** Direct test/command path retains its exact, non-airborne site. */
    public static boolean clear(ServerLevel l,Vec3 surface,double yaw,boolean checkFeet){
        return check(l,surface,yaw,0,checkFeet)>=0;
    }
    /** Negative values are reason codes, never heights. Do not lift over unloaded columns. */
    public static int lift(ServerLevel l,Vec3 surface,double yaw,int minimum){
        int reason=HEIGHT;
        for(int height:LIFTS){
            if(height<minimum)continue;
            int result=check(l,surface,yaw,height,true);
            if(result>=0)return result;
            if(result==HEIGHT)break;
            reason=result;
            if(result!=ASSEMBLY_BLOCK && result!=SHIP_OVERLAP)break;
        }
        return reason;
    }
    public static boolean recheck(ServerLevel l,Vec3 surface,double yaw,int lift){
        int code=check(l,surface,yaw,lift,true);
        if(code<0)reject(l,surface,code);
        return code>=0;
    }

    private static int check(ServerLevel l,Vec3 surface,double yaw,int lift,boolean feet){
        int x=(int)Math.floor(surface.x), y=(int)Math.floor(surface.y), z=(int)Math.floor(surface.z);
        if(lift<0||lift>48||y<l.getMinBuildHeight()+2||y+lift+18>=l.getMaxBuildHeight())return HEIGHT;
        var nose=Direction.fromYRot(yaw);
        var cell=new BlockPos.MutableBlockPos();
        if(feet){
            int dx=nose.getStepX(),dz=nose.getStepZ();
            for(int end=-13;end<=8;end+=21)for(int side=-8;side<=8;side+=16)
                for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
                    int px=x+dx*(end+i)-dz*(side+j),pz=z+dz*(end+i)+dx*(side+j);
                    var chunk=l.getChunkSource().getChunkNow(px>>4,pz>>4);
                    if(chunk==null)return CHUNK;
                    boolean solid=false;
                    for(int py=y;py>=y-2;py--){
                        var state=chunk.getBlockState(cell.set(px,py,pz));
                        if(!state.getFluidState().isEmpty())return FOOTING;
                        if(!state.is(BlockTags.LEAVES)&&state.isFaceSturdy(l,cell,Direction.UP)){solid=true;break;}
                    }
                    if(!solid)return FOOTING;
                }
            // Feet may straddle a single block of height difference on a rooftop.
            int body=box(l,cell,x,y,z,nose,-14,12,10,1,lift+16,false);
            if(body<0)return body;
        }
        int west=assembly(l,cell,x,y+lift,z,Direction.WEST);
        if(west<0)return west;
        if(nose!=Direction.WEST){
            int rotated=assembly(l,cell,x,y+lift,z,nose);
            if(rotated<0)return rotated;
        }
        AABB body=new AABB(x-14,y,z-14,x+15,y+lift+18,z+15);
        for(Object ship:VsPhysics.allShips(l)){
            var bounds=VsPhysics.worldBounds(ship);
            if(bounds!=null && (bounds.intersects(body)||overlap(bounds,x,y+lift,z,Direction.WEST)
                    ||nose!=Direction.WEST && overlap(bounds,x,y+lift,z,nose)))return SHIP_OVERLAP;
        }
        if(feet && !l.getEntitiesOfClass(LivingEntity.class,body,e->e.isAlive()&&!e.isSpectator()).isEmpty())return LIVING;
        return lift;
    }
    // Temporary envelope is not a 37-wide solid box along the entire tail.
    static boolean overlap(AABB b,int x,int y,int z,Direction d){
        int dx=d.getStepX(),dz=d.getStepZ();
        return b.intersects(x+Math.min(-42*dx,-6*dx)-2*Math.abs(dz),y+12,z+Math.min(-42*dz,-6*dz)-2*Math.abs(dx),
                    x+Math.max(-42*dx,-6*dx)+2*Math.abs(dz)+1,y+17,z+Math.max(-42*dz,-6*dz)+2*Math.abs(dx)+1)
                || b.intersects(x-18,y+8,z-18,x+19,y+12,z+19);
    }
    private static int assembly(ServerLevel l,BlockPos.MutableBlockPos p,int x,int y,int z,Direction d){
        int reason=box(l,p,x,y,z,d,-42,-6,2,12,16,true);
        if(reason==0)reason=box(l,p,x,y,z,d,5,10,17,8,11,true);
        if(reason==0)reason=box(l,p,x,y,z,d,-7,-2,18,8,11,true);
        if(reason==0)reason=box(l,p,x,y,z,d,-7,12,6,8,17,true);
        return reason;
    }
    private static boolean soft(ServerLevel l,BlockPos.MutableBlockPos p,BlockState state){
        if(state.hasBlockEntity())return false;
        if(state.is(BlockTags.LEAVES)||state.is(BlockTags.FLOWERS)||state.is(BlockTags.SAPLINGS)
                ||state.is(BlockTags.WOOL_CARPETS))return true;
        return state.canBeReplaced()&&!state.isCollisionShapeFullBlock(l,p);
    }
    private static int box(ServerLevel l,BlockPos.MutableBlockPos p,int x,int y,int z,Direction d,
                           int from,int to,int width,int bottom,int top,boolean assembly){
        int dx=d.getStepX(),dz=d.getStepZ();
        for(int f=from;f<=to;f++)for(int r=-width;r<=width;r++){
            int px=x+dx*f-dz*r,pz=z+dz*f+dx*r;
            var chunk=l.getChunkSource().getChunkNow(px>>4,pz>>4);
            if(chunk==null)return CHUNK;
            if(!l.getWorldBorder().isWithinBounds(p.set(px,y,pz)))return ASSEMBLY_BLOCK;
            int highest=Math.min(y+top,chunk.getHeight(Heightmap.Types.WORLD_SURFACE,px&15,pz&15));
            for(int h=y+bottom;h<=highest;h++){
                var state=chunk.getBlockState(p.set(px,h,pz));
                if(state.isAir())continue;
                if(!state.getFluidState().isEmpty() || !state.getCollisionShape(l,p).isEmpty()
                        && !(assembly&&soft(l,p,state)))return assembly?ASSEMBLY_BLOCK:FOOTING;
            }
        }
        return 0;
    }
}
