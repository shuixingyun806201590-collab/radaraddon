package com.yourname.radaraddon.mixin.create;

import com.simibubi.create.content.contraptions.ContraptionHandlerClient;
import net.minecraftforge.network.simple.SimpleChannel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Keep native nearest-cell ray testing, replacing only supported weapon packets before the native send. */
@Mixin(value=ContraptionHandlerClient.class,remap=false)
public abstract class MixinContraptionWeaponClicks {
    @Redirect(method="rightClickingOnContraptionsGetsHandledLocally",
        at=@At(value="INVOKE",target="Lnet/minecraftforge/network/simple/SimpleChannel;sendToServer(Ljava/lang/Object;)V"),
        require=1)
    private static void radaraddon$weaponClick(SimpleChannel channel,Object message) {
        if(!Boolean.TRUE.equals(radaraddon$weapon(message)))channel.sendToServer(message);
    }
    @Unique private static java.lang.reflect.Method radaraddon$weaponHook;
    @Unique private static boolean radaraddon$weaponHookFailed;
    @Unique private static Object radaraddon$weapon(Object packet) {
        try {
            if(radaraddon$weaponHook==null) {
                if(net.minecraftforge.fml.ModList.get()==null)return null;
                Object mod=net.minecraftforge.fml.ModList.get().getModObjectById("radaraddon").orElse(null);
                if(mod==null)return null;
                Class<?> hooks=Class.forName("com.yourname.radaraddon.contraption.weapon.WeaponHooks",true,mod.getClass().getClassLoader());
                radaraddon$weaponHook=hooks.getMethod("invoke",String.class,Object.class,Object.class,Object.class,Object.class,Object.class);
            }
            return radaraddon$weaponHook.invoke(null,"sendClick",packet,null,null,null,null);
        } catch(ReflectiveOperationException | RuntimeException failure) {
            if(!radaraddon$weaponHookFailed) {
                radaraddon$weaponHookFailed=true;
                com.mojang.logging.LogUtils.getLogger().error("[contraption-weapons] Native click replacement failed",failure);
            }
            return null;
        }
    }
}

