package com.yourname.radaraddon.mixin.taov;

import com.verr1.taov.unstable.management.AIPool;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Method;

/**
 * 对战进行中禁止把已登记 AI 舰 discard 回池（防过远误删）。
 * 战后 cleanup 会先 unbind 再 release，因此不受影响。
 * <p>
 * 织进 taov 后禁止硬引用 radaraddon（CNF），走 ModList ClassLoader 反射。
 */
@Mixin(value = AIPool.class, remap = false)
public abstract class MixinAIPoolArenaKeep {

    @Unique
    private static boolean radarArena$resolved;
    @Unique
    private static Method radarArena$isActive;
    @Unique
    private static Method radarArena$sideOf;

    @Unique
    private static boolean radarCampaign$resolved;
    @Unique
    private static Method radarCampaign$blocks;

    @Unique private static Method radarHeli$retired;
    @Unique private static Method radarGa$retired;
    @Unique private static Method radarGround$pooled;
    @Unique private static Method radarMissile$pooled;
    @Unique private static Method radarStatic$pooled;

    @Inject(method = "discard", at = @At("RETURN"), remap = false)
    private void radar$retireHeli(long id, CallbackInfo ci) {
        try {
            if (radarHeli$retired == null) radarHeli$retired = Class.forName(
                    "com.yourname.radaraddon.ai.tac.HeliDriver", true, radarArena$cl()).getMethod("returnedToPool", long.class);
            radarHeli$retired.invoke(null, id);
            if (radarGa$retired == null) radarGa$retired = Class.forName(
                    "com.yourname.radaraddon.ai.tac.GaDriver", true, radarArena$cl()).getMethod("returnedToPool", long.class);
            radarGa$retired.invoke(null, id);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("radaraddon strike aircraft pool lifecycle bridge failed", failure);
        }
        // GV-12: the hull really went back (a discard cancelled at HEAD never gets here); TAOV hands its id out again on the next spawn,
        // so the ground AI drops what it keeps under that id (user 11-03: the second tank on ship 8 inherited the dead one's AI and hits)
        try {
            if (radarGround$pooled == null) radarGround$pooled = Class.forName(
                    "com.yourname.radaraddon.ai.ground.GroundShipReset", true, radarArena$cl()).getMethod("pooled", long.class);
            radarGround$pooled.invoke(null, id);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("radaraddon ground AI pool lifecycle bridge failed", failure);
        }
        // MS-ID 11-06: the same for the missile-ship state (user 11-06: after an xgetl died the next AI on its id fired VLS missiles)
        try {
            if (radarMissile$pooled == null) radarMissile$pooled = Class.forName(
                    "com.yourname.radaraddon.ai.MissileShipReset", true, radarArena$cl()).getMethod("pooled", long.class);
            radarMissile$pooled.invoke(null, id);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("radaraddon missile ship pool lifecycle bridge failed", failure);
        }
        // 11-09: a static hold kept under this id would freeze the next AI TAOV spawns on it (user: all ground AI stood still)
        try {
            if (radarStatic$pooled == null) radarStatic$pooled = Class.forName(
                    "com.yourname.radaraddon.vs2.VsPhysics", true, radarArena$cl()).getMethod("releaseHoldOnPool", long.class);
            radarStatic$pooled.invoke(null, id);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("radaraddon static hold pool lifecycle bridge failed", failure);
        }
    }

    @Inject(method = "discard", at = @At("HEAD"), cancellable = true, remap = false)
    private void radar$blockArenaDiscard(long id, CallbackInfo ci) {
        // Campaign hulls: CampaignBodies.blocksPoolDiscard keeps a live campaign hull from TAOV's sweeps (battle end, /cai resets, surrender /
        // return items; SP-1) and otherwise returns the unit to the virtual layer (the server-start pool reset is never blocked).
        try {
            if (!radarCampaign$resolved) {
                radarCampaign$resolved = true;
                radarCampaign$blocks = Class.forName("com.yourname.radaraddon.campaign.CampaignBodies", true, radarArena$cl()).getMethod("blocksPoolDiscard", long.class);
            }
            if (radarCampaign$blocks != null && Boolean.TRUE.equals(radarCampaign$blocks.invoke(null, id))) { ci.cancel(); return; }
        } catch (Throwable ignored) {}
        try {
            radarArena$bind();
            if (radarArena$isActive == null || radarArena$sideOf == null) return;
            Object active = radarArena$isActive.invoke(null);
            if (!(active instanceof Boolean b) || !b) return;
            Object side = radarArena$sideOf.invoke(null, id);
            if (side instanceof Enum<?> e && !"NONE".equals(e.name())) {
                ci.cancel();
            }
        } catch (Throwable ignored) {}
    }

    @Unique
    private static ClassLoader radarArena$cl() {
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

    @Unique
    private static void radarArena$bind() {
        if (radarArena$resolved) return;
        radarArena$resolved = true;
        try {
            Class<?> reg = Class.forName("com.yourname.radaraddon.arena.ArenaTeamRegistry", true, radarArena$cl());
            radarArena$isActive = reg.getMethod("isActive");
            radarArena$sideOf = reg.getMethod("sideOfShipRaw", long.class);
        } catch (Throwable ignored) {}
    }
}
