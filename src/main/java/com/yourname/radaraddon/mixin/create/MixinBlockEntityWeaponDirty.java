package com.yourname.radaraddon.mixin.create;

import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A captured BE's local position must never dirty or load an unrelated real-world chunk. */
@Mixin(BlockEntity.class)
public abstract class MixinBlockEntityWeaponDirty {
    @Inject(method={"setChanged()V","m_6596_()V"},remap=false,at=@At("HEAD"),cancellable=true,require=1)
    private void radaraddon$weaponDirty(CallbackInfo ci) {
        if(Boolean.TRUE.equals(radaraddon$weapon("dirty",this,null,null,null,null)))ci.cancel();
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

