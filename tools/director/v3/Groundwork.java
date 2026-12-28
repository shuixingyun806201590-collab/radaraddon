package field92probe;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Site preparation only on the new, verified private world. No walls, ditches, units or effects. */
final class Groundwork {
    private static int plants,stones,wood;
    private Groundwork(){}
    static boolean prepare(ServerLevel level,BlockPos center,int age) {
        if(age>96)return true;
        if(age==1) {
            // Terrain decoration can still populate herds with doMobSpawning=false.
            // Keep animals away from the construction crew in this newly generated private set.
            var yard=new net.minecraft.world.phys.AABB(center).inflate(Pickup.front?165:142,20,Pickup.front?165:142);
            var herd=level.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,yard,
                    a->!a.isPersistenceRequired() && !a.hasCustomName() && !a.isLeashed());
            for(var animal:herd)animal.discard();
            V3.note("SITE_ANIMALS "+herd.size());
        }
        int end=Pickup.wide?222:101;
        for(int x=center.getX()-96+2*(age-1);x<center.getX()-96+2*age;x++)
            for(int dz=-end;dz<=end;dz++){
                if(Math.abs(dz)<14 && !V3.replay && !V3.pickup)continue;
                int z=center.getZ()+dz;
                var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
                if(chunk==null)continue;
                if(V3.pickup || V3.replay){
                    // Clear sightlines to the muzzle and damaged joint, retaining ground level and all trench blocks.
                    for(int h=Math.min(128,chunk.getHeight(Heightmap.Types.WORLD_SURFACE,x&15,z&15));h>=64;h--){
                        BlockPos pos=new BlockPos(x,h,z);
                        var state=chunk.getBlockState(pos);
                        if((state.is(BlockTags.LOGS)||state.is(BlockTags.LEAVES))&&!state.hasBlockEntity()&&
                            level.setBlock(pos,Blocks.AIR.defaultBlockState(),2|16))wood++;
                    }
                    if(Math.abs(dz)<14 || Math.abs(dz)>101)continue;
                }
                int top=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15);
                BlockPos at=new BlockPos(x,top,z);
                int y=0;
                while(y<16 && chunk.getBlockState(at.below(y)).is(BlockTags.LOGS))y++;
                at=at.below(y);
                if(!chunk.getBlockState(at).is(Blocks.GRASS_BLOCK) && !chunk.getBlockState(at).is(Blocks.DIRT))continue;
                for(int h=16;h>=1;h--){
                    BlockPos p=at.above(h);
                    BlockState state=chunk.getBlockState(p);
                    if(state.isAir()||!state.getFluidState().isEmpty()||state.hasBlockEntity())continue;
                    boolean tree=state.is(BlockTags.LEAVES)||state.is(BlockTags.LOGS);
                    if(!tree && (h>3 || state.is(Blocks.GRASS) || state.is(Blocks.TALL_GRASS)
                            || !state.getCollisionShape(level,p).isEmpty()))continue;
                    if(level.setBlock(p,Blocks.AIR.defaultBlockState(),2|16)){
                        if(tree)wood++;else plants++;
                    }
                }
                // FrontSurvey requires natural soil throughout the bearing layer.
                // Backfill isolated ore and stone inclusions, preserving the original surface elevation.
                for(int h=1;h<=4;h++){
                    BlockPos p=at.below(h);
                    var s=chunk.getBlockState(p);
                    if(s.hasBlockEntity()||!s.getFluidState().isEmpty())continue;
                    if(s.is(Blocks.DIORITE)||s.is(Blocks.GRANITE)||s.is(Blocks.ANDESITE)
                            ||s.is(net.minecraftforge.common.Tags.Blocks.ORES)
                            ||BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().startsWith("ore_")){
                        if(level.setBlock(p,Blocks.DIRT.defaultBlockState(),2|16))stones++;
                    }
                }
            }
        if(age==96){
            String status="SITE_PREP brush="+plants+" timber="+wood+" subsoil="+stones+" grade=unchanged";
            V3.report(status);V3.note(status);
        }
        return false;
    }
}
