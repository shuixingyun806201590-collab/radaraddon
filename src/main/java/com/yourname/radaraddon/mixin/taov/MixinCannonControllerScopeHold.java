package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.blocks.cannon_control.CannonControllerBlockEntity;
import com.verr1.taov.mixinduck.ICannonAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

/**
 * 炮镜认领期间：取消视线齐转驱动；非认领链接炮转速清零冻结；认领炮由 SteerPacket 驱动。
 * 织进 taov 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(targets = "com.verr1.taov.blocks.cannon_control.CannonControllerBlockEntity", remap = false)
public abstract class MixinCannonControllerScopeHold {

    @Unique
    private static boolean radar$resolved;
    @Unique
    private static Method radar$claimed;
    @Unique
    private static Method radar$mountFor;

    @Inject(method = "tickRotation", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$holdWhileScoped(CallbackInfo ci) {
        CannonControllerBlockEntity self = (CannonControllerBlockEntity) (Object) this;
        Level level = self.getLevel();
        if (level == null || level.isClientSide) return;
        BlockPos selfPos = self.getBlockPos();
        try {
            radar$resolve();
            if (radar$claimed == null) return;
            if (!Boolean.TRUE.equals(radar$claimed.invoke(null, level, selfPos))) return;
            BlockPos claimed = null;
            if (radar$mountFor != null) {
                Object raw = radar$mountFor.invoke(null, level, selfPos);
                if (raw instanceof BlockPos bp) claimed = bp;
            }
            for (ICannonAccess ic : self.all()) {
                if (ic == null || ic.taov$isRemoved()) continue;
                if (claimed != null && claimed.equals(ic.taov$getBlockPos())) continue;
                if (ic.taov$getPitchInterface() != null) ic.taov$getPitchInterface().setSpeed(0);
                if (ic.taov$getYawInterface() != null) ic.taov$getYawInterface().setSpeed(0);
            }
            ci.cancel();
        } catch (Throwable ignored) {
        }
    }

    @Unique
    private static void radar$resolve() {
        if (radar$resolved) return;
        radar$resolved = true;
        try {
            Class<?> br = Class.forName("com.yourname.radaraddon.cannon.ScopeTaovBridge", true, radar$cl());
            radar$claimed = br.getMethod("isControllerClaimed", Level.class, BlockPos.class);
            radar$mountFor = br.getMethod("claimedMountFor", Level.class, BlockPos.class);
        } catch (Throwable ignored) {
        }
    }

    @Unique
    private static ClassLoader radar$cl() {
        try {
            Object inst = net.minecraftforge.fml.ModList.get()
                    .getModContainerById("radaraddon")
                    .map(net.minecraftforge.fml.ModContainer::getMod)
                    .orElse(null);
            if (inst != null) {
                return inst.getClass().getClassLoader();
            }
        } catch (Throwable ignored) {
        }
        return Thread.currentThread().getContextClassLoader();
    }
}
