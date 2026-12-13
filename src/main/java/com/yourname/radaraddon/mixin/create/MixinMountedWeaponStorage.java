package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.contraptions.MountedStorage;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** These devices retain their own inventory. Never create a second mutable mounted-storage owner. */
@Mixin(value=MountedStorage.class,remap=false)
public abstract class MixinMountedWeaponStorage {
    @Inject(method="canUseAsStorage",at=@At("HEAD"),cancellable=true,require=1)
    private static void radaraddon$weaponInventory(BlockEntity be,CallbackInfoReturnable<Boolean> cir) {
        if(Boolean.TRUE.equals(radaraddon$weapon("storage",be,null,null,null,null)))cir.setReturnValue(false);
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

