package com.yourname.radaraddon.mixin.vmod;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.Set;
import java.util.function.LongPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** Only VMod 1.3.0's server tool ray. Keep the original VS clip for all known terrain and ships. */
@Pseudo
@Mixin(targets="net.spaceeye.vmod.utils.RaycastFunctions",remap=false)
abstract class MixinLoadedToolRay {
    @Unique private static final String radaraddon$ray =
        "raycast(Lnet/minecraft/world/level/Level;Lnet/spaceeye/vmod/utils/RaycastFunctions$Source;DLjava/util/Set;"
        +"Lkotlin/jvm/functions/Function2;Lkotlin/jvm/functions/Function2;Lkotlin/jvm/functions/Function3;"
        +"Lkotlin/jvm/functions/Function3;)Lnet/spaceeye/vmod/utils/RaycastFunctions$RaycastResult;";

    @WrapOperation(method=radaraddon$ray,require=1,at=@At(value="INVOKE",
        target="Lnet/spaceeye/vmod/utils/RaycastFunctions;clipIncludeShips(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/level/ClipContext;Ljava/util/Set;)Lnet/minecraft/world/phys/BlockHitResult;"))
    private BlockHitResult radaraddon$clip(@Coerce Object self, Level world, ClipContext ray, Set<?> excluded,
                                           Operation<BlockHitResult> original) {
        if (!(world instanceof ServerLevel level) || !level.getServer().isSameThread())
            return original.call(self,world,ray,excluded);
        Vec3 a=ray.getFrom(), b=ray.getTo();
        double t=radaraddon$loaded(a.x,a.z,b.x,b.z,
            k->level.getChunkSource().getChunkNow(ChunkPos.getX(k),ChunkPos.getZ(k))!=null);
        if(t>=1)return original.call(self,world,ray,excluded);
        if(t>0){
            ClipContext prefix=new ClipContext(a,a.lerp(b,t),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,null);
            BlockHitResult hit=original.call(self,world,prefix,excluded);
            if(hit.getType()!=HitResult.Type.MISS)return hit;
        }
        // Unknown terrain is not a selectable block. Preserve the original miss distance.
        return BlockHitResult.miss(b,Direction.getNearest(a.x-b.x,a.y-b.y,a.z-b.z),BlockPos.containing(b));
    }

    // VMod reads the endpoint even on a miss. A normal getBlockState there would load it again.
    @WrapOperation(method=radaraddon$ray,require=1,at=@At(value="INVOKE",
        target="Lnet/minecraft/world/level/Level;m_8055_(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState radaraddon$state(Level world, BlockPos pos, Operation<BlockState> original,
            @com.llamalad7.mixinextras.sugar.Local BlockHitResult result){
        if(world instanceof ServerLevel && result.getType()==HitResult.Type.MISS)return Blocks.AIR.defaultBlockState();
        return original.call(world,pos);
    }

    /** DDA on the chunk grid. Include vanilla's slight extension and both sides of a corner. */
    @Unique
    private static double radaraddon$loaded(double x,double z,double endX,double endZ,LongPredicate ready){
        double dx=endX-x,dz=endZ-z,eps=1e-7;
        if(!Double.isFinite(dx)||!Double.isFinite(dz))return 0;
        int cx=(int)Math.floor((x-dx*eps)/16),cz=(int)Math.floor((z-dz*eps)/16);
        if(!ready.test(ChunkPos.asLong(cx,cz)))return 0;
        int sx=dx>0?1:-1,sz=dz>0?1:-1;
        for(int n=0;n<4096;n++){
            double tx=dx==0?Double.POSITIVE_INFINITY:((cx+(sx>0?1:0))*16.0-x)/dx;
            double tz=dz==0?Double.POSITIVE_INFINITY:((cz+(sz>0?1:0))*16.0-z)/dz;
            double t=Math.min(tx,tz);
            if(t>1+eps)return 1;
            boolean crossX=tx<=tz+1e-10,crossZ=tz<=tx+1e-10;
            if(crossX&&crossZ&&(!ready.test(ChunkPos.asLong(cx+sx,cz))||!ready.test(ChunkPos.asLong(cx,cz+sz))))
                return Math.max(0,t-2*eps);
            if(crossX)cx+=sx;
            if(crossZ)cz+=sz;
            if(!ready.test(ChunkPos.asLong(cx,cz)))return Math.max(0,t-2*eps);
        }
        return 0;
    }
}
