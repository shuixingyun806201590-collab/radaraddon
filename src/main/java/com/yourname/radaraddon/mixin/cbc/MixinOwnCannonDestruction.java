package com.yourname.radaraddon.mixin.cbc;

import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.phys.BlockHitResult;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;
import rbasamoyai.createbigcannons.munitions.ProjectileContext;
import rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;

/** CBC keeps its penetration calculation. Only radaraddon's successful contacts change settlement. */
@Mixin(value=AbstractBigCannonProjectile.class,remap=false)
public abstract class MixinOwnCannonDestruction {
    @Unique private static Method radaraddon$contact;
    @Unique private boolean radaraddon$contactDenied;
    @Inject(method="calculateBlockPenetration",at=@At("HEAD"),remap=false)
    private void radaraddon$beginContact(ProjectileContext ctx,BlockState state,BlockHitResult hit,CallbackInfoReturnable<AbstractCannonProjectile.ImpactResult> cir){radaraddon$contactDenied=false;}
    @Inject(method="calculateBlockPenetration",at=@At("RETURN"),cancellable=true,remap=false)
    private void radaraddon$protectedContact(ProjectileContext ctx,BlockState state,BlockHitResult hit,CallbackInfoReturnable<AbstractCannonProjectile.ImpactResult> cir){
        if(radaraddon$contactDenied)cir.setReturnValue(new AbstractCannonProjectile.ImpactResult(AbstractCannonProjectile.ImpactResult.KinematicOutcome.STOP,false));
    }
    @Redirect(method="calculateBlockPenetration",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/Level;m_7731_(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"),require=0,remap=false)
    private boolean radaraddon$srg(Level level,BlockPos pos,BlockState state,int flags){return radaraddon$settle(level,pos,state,flags);}
    @Redirect(method="calculateBlockPenetration",at=@At(value="INVOKE",target="Lnet/minecraft/world/level/Level;setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;I)Z"),require=0,remap=false)
    private boolean radaraddon$dev(Level level,BlockPos pos,BlockState state,int flags){return radaraddon$settle(level,pos,state,flags);}
    @Unique private boolean radaraddon$settle(Level level,BlockPos pos,BlockState state,int flags){
        var self=(AbstractBigCannonProjectile)(Object)this;
        if(!state.isAir()||!"radaraddon".equals(BuiltInRegistries.ENTITY_TYPE.getKey(self.getType()).getNamespace()))return level.setBlock(pos,state,flags);
        try{
            if(radaraddon$contact==null)radaraddon$contact=Class.forName("com.yourname.radaraddon.destruction.OwnCannonDestructionBridge").getMethod("passedContact",Level.class,BlockPos.class);
            boolean cleared=Boolean.TRUE.equals(radaraddon$contact.invoke(null,level,pos));
            radaraddon$contactDenied|=!cleared;
            return cleared;
        }catch(ReflectiveOperationException exception){throw new IllegalStateException("Own cannon destruction adapter unavailable",exception);}
    }
}
