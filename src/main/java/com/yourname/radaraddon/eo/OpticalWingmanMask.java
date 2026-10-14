package com.yourname.radaraddon.eo;

import java.util.List;
import com.yourname.radaraddon.block.LaserTargetingPodBlock;
import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Own aircraft is tested against real assembled shapes, never skipped as one entity. */
final class OpticalWingmanMask {
    private OpticalWingmanMask(){}
    static OpticalRayHit trace(LoyalWingmanEntity wm,Vec3 from,Vec3 to,OpticalChannel band,List<OpticalGlassHit> glass){
        var c=wm.getContraption();if(c==null||c.bounds==null)return new OpticalRayHit(null,from,OpticalVisibility.UNKNOWN,"ship_geometry_pending");
        Vec3 zero=wm.toCameraGlobal(Vec3.ZERO,1);
        Vec3 a=wm.reverseRotation(from.subtract(zero),1),b=wm.reverseRotation(to.subtract(zero),1);
        Vec3 entry=c.bounds.contains(a)?a:c.bounds.clip(a,b).orElse(null),exit=c.bounds.contains(b)?b:c.bounds.clip(b,a).orElse(null);
        if(entry==null||exit==null)return null;
        Vec3 n=exit.subtract(entry).normalize().scale(1e-5),start=entry.add(n),end=exit.subtract(n);
        OpticalAssemblyView view=new OpticalAssemblyView(c.getBlocks());
        BlockPos mount=BlockPos.containing(a);
        boolean ignoreMount=view.getBlockState(mount).getBlock() instanceof LaserTargetingPodBlock;
        return BlockGetter.traverseBlocks(start,end,view,(scene,pos)->{
            if(ignoreMount&&pos.equals(mount))return null;
            var state=scene.getBlockState(pos);if(state.isAir())return null;
            BlockHitResult hit;
            try {hit=state.getShape(scene,pos,CollisionContext.empty()).clip(start,end,pos);}
            catch(RuntimeException unsupported){return new OpticalRayHit(null,wm.toCameraGlobal(new AABB(pos).clip(start,end).orElse(start),1),OpticalVisibility.UNKNOWN,"shape_unavailable");}
            boolean pane=state.getBlock() instanceof AbstractGlassBlock||state.getBlock() instanceof StainedGlassPaneBlock||state.is(Blocks.GLASS_PANE);
            if(pane&&band!=OpticalChannel.THERMAL){if(hit!=null)glass.add(new OpticalGlassHit(wm.toCameraGlobal(hit.getLocation(),1)));hit=null;}
            if(!state.getFluidState().isEmpty()){
                BlockHitResult fluid=state.getFluidState().getShape(scene,pos).clip(start,end,pos);
                if(fluid!=null&&(hit==null||start.distanceToSqr(fluid.getLocation())<start.distanceToSqr(hit.getLocation())))hit=fluid;
            }
            return hit==null?null:new OpticalRayHit(null,wm.toCameraGlobal(hit.getLocation(),1),OpticalVisibility.BLOCKED,"own_platform");
        },scene->null);
    }
}
