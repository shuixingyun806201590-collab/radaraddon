package com.yourname.radaraddon.mixin.taov;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Match TAOV's existing rendered left offset and yaw offset without shifting disassembly twice. */
@Mixin(targets="com.verr1.taov.blocks.cannon_companion.CannonCompanionContraptionEntity",remap=false)
public abstract class MixinCannonCompanionWeapons extends AbstractContraptionEntity {
    protected MixinCannonCompanionWeapons(EntityType<?> type,Level level){super(type,level);}
    @Override public Vec3 getAnchorVec() {
        Object offset=radaraddon$weapon("offset",this,null,null,null,null);
        return super.getAnchorVec().add(offset instanceof Vec3 vector?vector:Vec3.ZERO);
    }
    @Override public Vec3 getPrevAnchorVec() {
        Object offset=radaraddon$weapon("offset",this,null,null,null,null);
        return super.getPrevAnchorVec().add(offset instanceof Vec3 vector?vector:Vec3.ZERO);
    }
    @Inject(method="tickContraption",at=@At("HEAD"),require=1)
    private void radaraddon$companionServerPose(CallbackInfo ci) {radaraddon$weapon("prepare",this,null,null,null,null);}
    @Inject(method="tickContraption",at=@At("TAIL"),require=1)
    private void radaraddon$companionBounds(CallbackInfo ci) {
        if(getContraption()!=null && getContraption().bounds!=null)setBoundingBox(getContraption().bounds.move(getAnchorVec()));
    }
    @Inject(method="applyRotation",at=@At("HEAD"),cancellable=true,require=1)
    private void radaraddon$companionRotation(Vec3 point,float partial,CallbackInfoReturnable<Vec3> cir) {
        Object value=radaraddon$weapon("rotate",this,point,partial,null,null);
        if(value instanceof Vec3 result)cir.setReturnValue(result);
    }
    @Inject(method="reverseRotation",at=@At("HEAD"),cancellable=true,require=1)
    private void radaraddon$companionInverse(Vec3 point,float partial,CallbackInfoReturnable<Vec3> cir) {
        Object value=radaraddon$weapon("reverse",this,point,partial,null,null);
        if(value instanceof Vec3 result)cir.setReturnValue(result);
    }
    @Inject(method="getRotationState",at=@At("HEAD"),cancellable=true,require=1)
    private void radaraddon$companionCollision(CallbackInfoReturnable<ContraptionRotationState> cir) {
        Object value=radaraddon$weapon("rotation",this,null,null,null,null);
        if(value instanceof ContraptionRotationState result)cir.setReturnValue(result);
    }
    @Inject(method="makeStructureTransform",at=@At("HEAD"),cancellable=true,require=1)
    private void radaraddon$companionDisassembly(CallbackInfoReturnable<StructureTransform> cir) {
        Object value=radaraddon$weapon("disassembly",this,null,null,null,null);
        if(value instanceof StructureTransform result)cir.setReturnValue(result);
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

