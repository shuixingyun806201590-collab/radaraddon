package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.util.TaovBattleUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

/**
 * 清剿合同：AI 舰沉没时计数。不改 TAOV 战斗逻辑。
 * 织进 taov 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = TaovBattleUtils.class, remap = false)
public abstract class MixinTaovBattleDestruction {

    @Unique
    private static boolean radar$resolved;
    @Unique
    private static Method radar$company;
    @Unique
    private static Method radar$tech;
    @Unique
    private static Method radar$diag;
    @Unique
    private static Method radar$kill;

    @Inject(method = "updateDestruction", at = @At("HEAD"), remap = false, require = 0)
    private static void radar$companySweep(AIVehicleBlackboard data, AIDestroyType destruction,
                                           ServerLevel level, long shipId, BlockPos destructionPos,
                                           CallbackInfo ci) {
        try {
            radar$resolve();
            if (radar$company != null) {
                radar$company.invoke(null, level, data, destruction, destructionPos);
            }
            if (radar$tech != null) {
                radar$tech.invoke(null, level, data, destruction, destructionPos);
            }
            if (radar$diag != null) {
                radar$diag.invoke(null, level, data, destruction, destructionPos, shipId);
            }
        } catch (Throwable ignored) {}
        try {   // kill notice for any enemy AI (user 10-22); separate so a missing company/diag class cannot disable it
            if (radar$kill != null) radar$kill.invoke(null, level, data, destruction, destructionPos, shipId);
        } catch (Throwable ignored) {}
    }

    @Unique
    private static void radar$resolve() {
        if (radar$resolved) return;
        radar$resolved = true;
        try {
            radar$kill = Class.forName("com.yourname.radaraddon.campaign.KillFeed", true, radar$cl())
                    .getMethod("onAiDestroyed", ServerLevel.class, Object.class, Object.class, BlockPos.class, long.class);
        } catch (Throwable ignored) {}
        try {
            ClassLoader cl = radar$cl();
            Class<?>[] sig = {ServerLevel.class, Object.class, Object.class, BlockPos.class};
            radar$company = Class.forName("com.yourname.radaraddon.company.CompanyOps", true, cl)
                    .getMethod("onAiDestroyed", sig);
            radar$tech = Class.forName("com.yourname.radaraddon.company.tech.WorldTechOps", true, cl)
                    .getMethod("onAiDestroyed", sig);
            radar$diag = Class.forName("com.yourname.radaraddon.diag.RadarDiagWeapons", true, cl)
                    .getMethod("onAiSink", ServerLevel.class, Object.class, Object.class, BlockPos.class, long.class);
        } catch (Throwable ignored) {}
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
        } catch (Throwable ignored) {}
        return Thread.currentThread().getContextClassLoader();
    }
}
