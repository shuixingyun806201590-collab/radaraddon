package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** One real contraption lifecycle, including TAOV subclasses that never tick Create actors. */
@Mixin(value=AbstractContraptionEntity.class,remap=false)
public abstract class MixinContraptionWeapons {
    @Inject(method={"tick","m_8119_"},at=@At("TAIL"),require=1)
    private void radaraddon$weaponsTick(CallbackInfo ci) {radaraddon$weapon("tick",this,null,null,null,null);}
    @Inject(method="setContraption",at=@At("TAIL"),require=1)
    private void radaraddon$weaponsAttach(com.simibubi.create.content.contraptions.Contraption value,CallbackInfo ci) {
        radaraddon$weapon("admit",this,null,null,null,null);
    }
    @Inject(method="readAdditional",at=@At("TAIL"),require=1)
    private void radaraddon$weaponsRead(CompoundTag tag,boolean spawn,CallbackInfo ci) {
        radaraddon$weapon("admit",this,null,null,null,null);
    }
    @Inject(method="writeAdditional",at=@At("HEAD"),require=1)
    private void radaraddon$weaponsSave(CompoundTag tag,boolean spawn,CallbackInfo ci) {
        radaraddon$weapon("flush",this,null,null,null,null);
    }
    @Inject(method="disassemble",at=@At("HEAD"),require=1)
    private void radaraddon$weaponsDisassemble(CallbackInfo ci) {radaraddon$weapon("flush",this,null,null,null,null);}
    @Inject(method="setBlock",at=@At("TAIL"),require=1)
    private void radaraddon$weaponsState(BlockPos pos,net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo info,CallbackInfo ci) {
        radaraddon$weapon("invalidate",this,null,null,null,null);
    }
    @Inject(method="handleBlockChange",at=@At("TAIL"),require=1)
    private void radaraddon$weaponsClientState(BlockPos pos,net.minecraft.world.level.block.state.BlockState state,CallbackInfo ci) {
        radaraddon$weapon("invalidate",this,null,null,null,null);
    }
    @Inject(method={"remove","m_142687_"},at=@At("HEAD"),require=1)
    private void radaraddon$weaponsRemove(Entity.RemovalReason reason,CallbackInfo ci) {
        radaraddon$weapon("flush",this,null,null,null,null);
        radaraddon$weapon("forget",this,null,null,null,null);
    }
    @Inject(method="handlePlayerInteraction",at=@At("RETURN"),cancellable=true,require=1)
    private void radaraddon$weaponsClick(Player player,BlockPos pos,Direction side,InteractionHand hand,CallbackInfoReturnable<Boolean> cir) {
        if(!cir.getReturnValueZ() && Boolean.TRUE.equals(radaraddon$weapon("interact",this,player,pos,hand,side)))cir.setReturnValue(true);
    }
    @Unique private static java.lang.reflect.Method radaraddon$weaponHook;
    @Unique private static boolean radaraddon$weaponHookFailed;
    @Unique private static Object radaraddon$weapon(String operation,Object self,Object a,Object b,Object c,Object d) {
        try {
            if(radaraddon$weaponHook==null) {
                if(net.minecraftforge.fml.ModList.get()==null)return null;
                Object mod=net.minecraftforge.fml.ModList.get().getModObjectById("radaraddon").orElse(null);
                if(mod==null)return null;
                Class<?> hooks=Class.forName("com.yourname.radaraddon.contraption.weapon.WeaponHooks",true,mod.getClass().getClassLoader());
                radaraddon$weaponHook=hooks.getMethod("invoke",String.class,Object.class,Object.class,Object.class,Object.class,Object.class);
            }
            return radaraddon$weaponHook.invoke(null,operation,self,a,b,c,d);
        } catch(ReflectiveOperationException | RuntimeException failure) {
            if(!radaraddon$weaponHookFailed) {
                radaraddon$weaponHookFailed=true;
                com.mojang.logging.LogUtils.getLogger().error("[contraption-weapons] Foreign-class bridge failed: "+operation,failure);
            }
            return null;
        }
    }
}

