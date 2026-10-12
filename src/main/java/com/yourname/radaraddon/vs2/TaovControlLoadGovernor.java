package com.yourname.radaraddon.vs2;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.lang.reflect.Field;
import java.util.Map;

/**
 * 游戏线程侧：过载时压低 TAOV PlayerHelm / AIHelm 的 lerpedThrust·Pivot，
 * 让下一物理帧控制学算出的驱动力更小（与 PhysShipWrapper Mixin 双保险）。
 * 不碰 EMP 锁死窗口；不删船。
 */
public final class TaovControlLoadGovernor {

    private static Class<?> playerHelmClz;
    private static Class<?> aiHelmClz;
    private static Class<?> playerCtxClz;
    private static Class<?> aiCtxClz;
    private static Field playerCtxField;
    private static Field aiCtxField;
    private static Field playerLerpedThrust;
    private static Field playerLerpedPivot;
    private static Field aiLerpedThrust;
    private static Field aiLerpedPivot;
    private static boolean resolved;
    private static boolean present;
    private static int failStreak;

    private TaovControlLoadGovernor() {}

    public static void tick(ServerLevel level) {
        if (!PhysicsLoadGovernor.isExtremeMode()) return;
        if (PhysicsLoadGovernor.load() == PhysicsLoad.OK) return;
        if (level.getGameTime() % 5 != 0) return;
        if (!ensureReflect()) return;

        double scale = PhysicsLoadGovernor.forceScale();
        // CRITICAL 时额外压控制输入，避免控制环继续猛推
        if (PhysicsLoadGovernor.load() == PhysicsLoad.CRITICAL) {
            scale *= 0.5;
        }
        if (scale >= 0.999) return;

        try {
            Object chunkSource = level.getChunkSource();
            Object chunkMap = chunkSource.getClass().getDeclaredField("chunkMap").get(chunkSource);
            @SuppressWarnings("unchecked")
            Map<?, ?> visible = (Map<?, ?>) chunkMap.getClass().getDeclaredField("visibleChunkMap").get(chunkMap);
            for (Object holder : visible.values()) {
                Object chunk = holder.getClass().getMethod("getFullChunk").invoke(holder);
                if (!(chunk instanceof LevelChunk lc)) continue;
                for (BlockEntity be : lc.getBlockEntities().values()) {
                    if (be == null) continue;
                    // EMP 生效时别改，避免和 EmpPulseTracker 抢
                    if (com.yourname.radaraddon.munitions.EmpPulseTracker.isBlockPosAffected(level, be.getBlockPos())) {
                        continue;
                    }
                    if (playerHelmClz != null && playerHelmClz.isInstance(be)) {
                        scaleContext(be, playerCtxField, playerLerpedThrust, playerLerpedPivot, scale);
                    } else if (aiHelmClz != null && aiHelmClz.isInstance(be)) {
                        scaleContext(be, aiCtxField, aiLerpedThrust, aiLerpedPivot, scale);
                    }
                }
            }
        } catch (Throwable ignored) {
            failStreak++;
            if (failStreak > 20) present = false;
        }
    }

    private static void scaleContext(Object helm, Field ctxField, Field thrustF, Field pivotF, double scale) {
        if (ctxField == null || thrustF == null || pivotF == null) return;
        try {
            Object ctx = ctxField.get(helm);
            if (ctx == null) return;
            double t = thrustF.getDouble(ctx);
            double p = pivotF.getDouble(ctx);
            if (Math.abs(t) > 1e-6) thrustF.setDouble(ctx, t * scale);
            if (Math.abs(p) > 1e-6) pivotF.setDouble(ctx, p * scale);
        } catch (Throwable ignored) {}
    }

    private static boolean ensureReflect() {
        if (resolved) return present;
        resolved = true;
        try {
            ClassLoader cl = TaovControlLoadGovernor.class.getClassLoader();
            playerHelmClz = Class.forName("com.verr1.taov.blocks.player_helm.PlayerHelmBlockEntity", true, cl);
            playerCtxClz = Class.forName("com.verr1.taov.blocks.player_helm.PlayerHelmControlContext", true, cl);
            playerCtxField = playerHelmClz.getDeclaredField("context");
            playerCtxField.setAccessible(true);
            playerLerpedThrust = playerCtxClz.getDeclaredField("lerpedThrust");
            playerLerpedThrust.setAccessible(true);
            playerLerpedPivot = playerCtxClz.getDeclaredField("lerpedPivot");
            playerLerpedPivot.setAccessible(true);
            try {
                aiHelmClz = Class.forName("com.verr1.taov.blocks.ai_helm.AIHelmBlockEntity", true, cl);
                aiCtxClz = Class.forName("com.verr1.taov.blocks.ai_helm.HelmControlContext", true, cl);
                aiCtxField = aiHelmClz.getDeclaredField("context");
                aiCtxField.setAccessible(true);
                aiLerpedThrust = aiCtxClz.getDeclaredField("lerpedThrust");
                aiLerpedThrust.setAccessible(true);
                aiLerpedPivot = aiCtxClz.getDeclaredField("lerpedPivot");
                aiLerpedPivot.setAccessible(true);
            } catch (Throwable t) {
                aiHelmClz = null;
            }
            present = true;
        } catch (Throwable t) {
            present = false;
        }
        return present;
    }
}
