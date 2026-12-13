package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Create strips handleBlockChange on dedicated servers; only the client mixin list may target it. */
@Mixin(value=AbstractContraptionEntity.class,remap=false)
public abstract class MixinContraptionWeaponClientState {
    @Inject(method="handleBlockChange",at=@At("TAIL"),require=1)
    private void radaraddon$weaponClientState(BlockPos pos,BlockState state,CallbackInfo ci) {
        radaraddon$invalidateWeaponClient(this);
    }

    @Unique private static java.lang.reflect.Method radaraddon$weaponClientStateHook;
    @Unique private static boolean radaraddon$weaponClientStateHookFailed;
    @Unique private static void radaraddon$invalidateWeaponClient(Object self) {
        try {
            if(radaraddon$weaponClientStateHook==null) {
                if(net.minecraftforge.fml.ModList.get()==null)return;
                Object mod=net.minecraftforge.fml.ModList.get().getModObjectById("radaraddon").orElse(null);
                if(mod==null)return;
                Class<?> hooks=Class.forName("com.yourname.radaraddon.contraption.weapon.WeaponHooks",true,mod.getClass().getClassLoader());
                radaraddon$weaponClientStateHook=hooks.getMethod("invoke",String.class,Object.class,Object.class,Object.class,Object.class,Object.class);
            }
            radaraddon$weaponClientStateHook.invoke(null,"invalidate",self,null,null,null,null);
        } catch(ReflectiveOperationException | RuntimeException failure) {
            if(!radaraddon$weaponClientStateHookFailed) {
                radaraddon$weaponClientStateHookFailed=true;
                com.mojang.logging.LogUtils.getLogger().error("[contraption-weapons] Client state invalidation failed",failure);
            }
        }
    }
}
