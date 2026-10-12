package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;

/**
 * 对战 AI：禁止「附近无玩家 / expireDistance」导致的 OUT_OF_RANGE 删除。
 * 质量过低判毁仍走原逻辑。主世界未登记船不受影响。
 * 织进 taov 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = AIManagerBlockEntity.class, remap = false)
public abstract class MixinAIManagerArenaKeep {

    @Unique
    private static boolean radar$resolved;
    @Unique
    private static Method radar$isActive;
    @Unique
    private static Method radar$sideOf;
    @Unique
    private static Method radar$resolveSide;

    @Inject(method = "hasPlayersAround", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$arenaAlwaysHasPlayers(CallbackInfoReturnable<Boolean> cir) {
        if (isArenaShip()) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "evaluateDiscardCondition", at = @At("RETURN"), remap = false)
    private void radar$arenaResetNoPlayer(CallbackInfo ci) {
        if (!isArenaShip()) return;
        try {
            var f = this.getClass().getDeclaredField("noPlayerCounts");
            f.setAccessible(true);
            f.setInt(this, 0);
        } catch (Throwable ignored) {}
    }

    private boolean isArenaShip() {
        try {
            radar$resolve();
            if (radar$isActive == null || !Boolean.TRUE.equals(radar$isActive.invoke(null))) return false;
            Object id = this.getClass().getMethod("getShipOrGroundID").invoke(this);
            long shipId = id instanceof Number n ? n.longValue() : -1L;
            if (radar$sideOf != null) {
                Object side = radar$sideOf.invoke(null, shipId);
                if (side instanceof Enum<?> e && !"NONE".equals(e.name())) return true;
            }
            if (radar$resolveSide != null) {
                Object side = radar$resolveSide.invoke(null, shipId, null);
                return side instanceof Enum<?> e && !"NONE".equals(e.name());
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    @Unique
    private static void radar$resolve() {
        if (radar$resolved) return;
        radar$resolved = true;
        try {
            Class<?> reg = Class.forName("com.yourname.radaraddon.arena.ArenaTeamRegistry", true, radar$cl());
            radar$isActive = reg.getMethod("isActive");
            radar$sideOf = reg.getMethod("sideOfShipRaw", long.class);
            radar$resolveSide = reg.getMethod("resolveShipSide", long.class, Object.class);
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
