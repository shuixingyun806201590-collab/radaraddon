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

                double maxThrust = (Double) helmMethod("maxThrust").invoke(be);
                double maxPivot = (Double) helmMethod("maxPivot").invoke(be);
                double cruiseMaxAcc = (Double) helmMethod("cruiseMaxAcceleration").invoke(be);
                double cruiseAccRate = (Double) helmMethod("cruiseAccelerationRate").invoke(be);
                double cruiseMaxAngularAcc = (Double) helmMethod("cruiseMaxAngularAcceleration").invoke(be);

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
                    helmMethod("setMaxThrust", double.class).invoke(be, correctedMaxThrust);
                    changed = true;
                }

                cached = normalMaxPivot.get(be);
                if (cached != null && cached > 0 && maxPivot > 0 && maxPivot < cached * 0.5) {
                    correctedMaxPivot = cached * 5.0 / 6.0;
                    helmMethod("setMaxPivot", double.class).invoke(be, correctedMaxPivot);
                    changed = true;
                }

                cached = normalCruiseMaxAcc.get(be);
                if (cached != null && cached > 0 && cruiseMaxAcc > 0 && cruiseMaxAcc < cached * 0.5) {
                    helmMethod("setCruiseMaxAcceleration", double.class).invoke(be, cached * 5.0 / 6.0);
                    changed = true;
                }

                cached = normalCruiseAccRate.get(be);
                if (cached != null && cached > 0 && cruiseAccRate > 0 && cruiseAccRate < cached * 0.5) {
                    helmMethod("setCruiseAccelerationRate", double.class).invoke(be, cached * 5.0 / 6.0);
                    changed = true;
                }

                cached = normalCruiseMaxAngularAcc.get(be);
                if (cached != null && cached > 0 && cruiseMaxAngularAcc > 0 && cruiseMaxAngularAcc < cached * 0.5) {
                    helmMethod("setCruiseMaxAngularAcceleration", double.class).invoke(be, cached * 5.0 / 6.0);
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

    /** PlayerHelmBlockEntity methods, looked up once: getMethod on every helm every tick was most of this fix's cost (spark rQynPgudQC). */
    private static final java.util.Map<String, java.lang.reflect.Method> HELM_METHODS = new java.util.concurrent.ConcurrentHashMap<>();

    private static java.lang.reflect.Method helmMethod(String name, Class<?>... args) throws NoSuchMethodException {
        String key = args.length == 0 ? name : name + "/" + args.length;
        java.lang.reflect.Method m = HELM_METHODS.get(key);
        if (m == null) {
            m = taovHelmClass.getMethod(name, args);
            HELM_METHODS.put(key, m);
        }
        return m;
    }

    private static void rescanTaovHelms(ServerLevel level) {
        List<BlockPos> found = new ArrayList<>();
        boolean ok = LoadedChunkScan.forEachLoadedChunk(level, chunk -> {
            for (BlockEntity be : chunk.getBlockEntities().values()) {
                if (be == null || !taovHelmClass.isInstance(be)) continue;
                found.add(be.getBlockPos().immutable());
            }
        });
        if (ok) {
            TaovHelmIndex.replaceAll(level, found);
        } else {
            // 扫描失败（已记日志）：保留旧索引，只推迟下次全扫，不再用空表覆盖
            TaovHelmIndex.markFullScan(level);
        }
    }
}
