package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munitions.EmpPulseTracker;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * TAOV PlayerHelm 水下惩罚修正。必须是独立顶层类：
 * EventBus {@code ServerEvents} 硬引用本包类会 Forge ModuleClassLoader CNF（jar 里有 class 也会）。
 */
public final class TaovHelmPenaltyFix {

    private static Class<?> taovHelmClass;
    private static Class<?> taovContextClass;
    private static int taovReflectFailCount;
    private static final int MAX_REFLECT_FAIL = 5;

    private static final Map<Object, Double> normalMaxThrust = new WeakHashMap<>();
    private static final Map<Object, Double> normalMaxPivot = new WeakHashMap<>();
    private static final Map<Object, Double> normalCruiseMaxAcc = new WeakHashMap<>();
    private static final Map<Object, Double> normalCruiseAccRate = new WeakHashMap<>();
    private static final Map<Object, Double> normalCruiseMaxAngularAcc = new WeakHashMap<>();

    private static Field taovInFluidField;
    private static boolean taovInFluidResolved;

    static {
        try {
            Class.forName("com.yourname.radaraddon.vs2.TaovHelmIndex", true,
                    TaovHelmPenaltyFix.class.getClassLoader());
        } catch (Throwable ignored) {}
    }

    private TaovHelmPenaltyFix() {}

    public static void tickStart(ServerLevel level) {
        if (level == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        try {
            fixTaovPlayerHelmPenalty(level);
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.debug("[TAOV] helm penalty skipped: {}", t.toString());
        }
    }

    private static void fixTaovPlayerHelmPenalty(ServerLevel level) {
        if (taovReflectFailCount >= MAX_REFLECT_FAIL) return;

        if (taovHelmClass == null) {
            try {
                ClassLoader cl = TaovHelmPenaltyFix.class.getClassLoader();
                taovHelmClass = Class.forName("com.verr1.taov.blocks.player_helm.PlayerHelmBlockEntity", true, cl);
                taovContextClass = Class.forName("com.verr1.taov.blocks.player_helm.PlayerHelmControlContext", true, cl);
                RadarAddonMod.LOGGER.info("[TAOV] PlayerHelmBlockEntity loaded");
            } catch (ClassNotFoundException e) {
                taovReflectFailCount++;
                RadarAddonMod.LOGGER.error("[TAOV] class not found (attempt {}/{})", taovReflectFailCount, MAX_REFLECT_FAIL);
                return;
            }
        }

        if (!taovInFluidResolved) {
            taovInFluidResolved = true;
            try {
                taovInFluidField = taovHelmClass.getDeclaredField("inFluid");
                taovInFluidField.setAccessible(true);
                RadarAddonMod.LOGGER.info("[TAOV] inFluid field loaded");
            } catch (NoSuchFieldException e) {
                taovInFluidField = null;
                RadarAddonMod.LOGGER.warn("[TAOV] inFluid field not found, falling back to numeric detection");
            }
        }

        if (TaovHelmIndex.shouldFullScan(level)) {
            rescanTaovHelms(level);
        }

        int[] fixed = new int[2];
        TaovHelmIndex.forEachPresent(level, taovHelmClass, (pos, helmBe) -> {
            try {
                try {
                    if (EmpPulseTracker.isBlockPosAffected(level, pos)) {
                        return;
                    }
                } catch (Throwable ignored) {}
                Object be = helmBe;
                if (taovInFluidField != null) {
                    try {
                        if (taovInFluidField.getBoolean(be)) {
                            taovInFluidField.setBoolean(be, false);
                            fixed[0]++;
                        }
                    } catch (Exception ignored) {}
                }

                double maxThrust = (Double) taovHelmClass.getMethod("maxThrust").invoke(be);
                double maxPivot = (Double) taovHelmClass.getMethod("maxPivot").invoke(be);
                double cruiseMaxAcc = (Double) taovHelmClass.getMethod("cruiseMaxAcceleration").invoke(be);
                double cruiseAccRate = (Double) taovHelmClass.getMethod("cruiseAccelerationRate").invoke(be);
                double cruiseMaxAngularAcc = (Double) taovHelmClass.getMethod("cruiseMaxAngularAcceleration").invoke(be);

                Double cached;
                cached = normalMaxThrust.get(be);
                if (maxThrust > 0 && (cached == null || maxThrust > cached * 1.2)) {
                    normalMaxThrust.put(be, maxThrust);
                }
                cached = normalMaxPivot.get(be);
                if (maxPivot > 0 && (cached == null || maxPivot > cached * 1.2)) {
                    normalMaxPivot.put(be, maxPivot);
                }
                cached = normalCruiseMaxAcc.get(be);
                if (cruiseMaxAcc > 0 && (cached == null || cruiseMaxAcc > cached * 1.2)) {
                    normalCruiseMaxAcc.put(be, cruiseMaxAcc);
                }
                cached = normalCruiseAccRate.get(be);
                if (cruiseAccRate > 0 && (cached == null || cruiseAccRate > cached * 1.2)) {
                    normalCruiseAccRate.put(be, cruiseAccRate);
                }
                cached = normalCruiseMaxAngularAcc.get(be);
                if (cruiseMaxAngularAcc > 0 && (cached == null || cruiseMaxAngularAcc > cached * 1.2)) {
                    normalCruiseMaxAngularAcc.put(be, cruiseMaxAngularAcc);
                }

                boolean changed = false;
                double correctedMaxThrust = maxThrust;
                double correctedMaxPivot = maxPivot;

                cached = normalMaxThrust.get(be);
                if (cached != null && cached > 0 && maxThrust > 0 && maxThrust < cached * 0.5) {
                    correctedMaxThrust = cached * 5.0 / 6.0;
                    taovHelmClass.getMethod("setMaxThrust", double.class).invoke(be, correctedMaxThrust);
                    changed = true;
                }

                cached = normalMaxPivot.get(be);
                if (cached != null && cached > 0 && maxPivot > 0 && maxPivot < cached * 0.5) {
                    correctedMaxPivot = cached * 5.0 / 6.0;
                    taovHelmClass.getMethod("setMaxPivot", double.class).invoke(be, correctedMaxPivot);
                    changed = true;
                }

                cached = normalCruiseMaxAcc.get(be);
                if (cached != null && cached > 0 && cruiseMaxAcc > 0 && cruiseMaxAcc < cached * 0.5) {
                    taovHelmClass.getMethod("setCruiseMaxAcceleration", double.class).invoke(be, cached * 5.0 / 6.0);
                    changed = true;
                }

                cached = normalCruiseAccRate.get(be);
                if (cached != null && cached > 0 && cruiseAccRate > 0 && cruiseAccRate < cached * 0.5) {
                    taovHelmClass.getMethod("setCruiseAccelerationRate", double.class).invoke(be, cached * 5.0 / 6.0);
                    changed = true;
                }

                cached = normalCruiseMaxAngularAcc.get(be);
                if (cached != null && cached > 0 && cruiseMaxAngularAcc > 0 && cruiseMaxAngularAcc < cached * 0.5) {
                    taovHelmClass.getMethod("setCruiseMaxAngularAcceleration", double.class).invoke(be, cached * 5.0 / 6.0);
                    changed = true;
                }

                if (changed) {
                    try {
                        Field contextField = taovHelmClass.getDeclaredField("context");
                        contextField.setAccessible(true);
                        Object context = contextField.get(be);

                        Field lerpedThrustField = taovContextClass.getDeclaredField("lerpedThrust");
                        lerpedThrustField.setAccessible(true);
                        double lerpedThrust = lerpedThrustField.getDouble(context);

                        Field lerpedPivotField = taovContextClass.getDeclaredField("lerpedPivot");
                        lerpedPivotField.setAccessible(true);
                        double lerpedPivot = lerpedPivotField.getDouble(context);

                        if (Math.abs(lerpedThrust) > correctedMaxThrust * 0.9) {
                            lerpedThrustField.setDouble(context,
                                    Math.signum(lerpedThrust) * correctedMaxThrust * 0.9);
                        }
                        if (Math.abs(lerpedPivot) > correctedMaxPivot * 0.9) {
                            lerpedPivotField.setDouble(context,
                                    Math.signum(lerpedPivot) * correctedMaxPivot * 0.9);
                        }
                        fixed[1]++;
                    } catch (Exception e) {
                        RadarAddonMod.LOGGER.debug("[TAOV] Failed to fix context: {}", e.getMessage());
                    }
                }
            } catch (Exception ignored) {}
        });

        if ((fixed[0] > 0 || fixed[1] > 0) && level.getGameTime() % 100 == 0) {
            RadarAddonMod.LOGGER.debug("[TAOV] Fixed {} inFluid + {} numeric PlayerHelm penalties", fixed[0], fixed[1]);
        }
    }

    private static void rescanTaovHelms(ServerLevel level) {
        List<BlockPos> found = new ArrayList<>();
        try {
            Object chunkSource = level.getClass().getMethod("getChunkSource").invoke(level);
            Object chunkMap = chunkSource.getClass().getDeclaredField("chunkMap").get(chunkSource);
            Map<?, ?> visibleChunkMap =
                    (Map<?, ?>) chunkMap.getClass().getDeclaredField("visibleChunkMap").get(chunkMap);

            for (Object holder : visibleChunkMap.values()) {
                Object chunk = holder.getClass().getMethod("getFullChunk").invoke(holder);
                if (chunk == null) continue;
                Map<?, ?> blockEntities =
                        (Map<?, ?>) chunk.getClass().getMethod("getBlockEntities").invoke(chunk);
                for (Object raw : blockEntities.values()) {
                    if (!(raw instanceof BlockEntity be)) continue;
                    if (!taovHelmClass.isInstance(be)) continue;
                    found.add(be.getBlockPos().immutable());
                }
            }
        } catch (Exception ignored) {}
        TaovHelmIndex.replaceAll(level, found);
    }
}
