package com.yourname.radaraddon.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;

/**
 * Beyond Oxygen 软依赖兼容层（运行时反射，编译期不依赖 BO jar）。
 *
 * BO 负责：密封舱判定、水下气室遮水（water surface suppression）、密封体积浮力。
 * BO 不负责：渐进式水位上涨淹没、进水增重下沉、淹没区专用减速（未密封时仅走原版水物理）。
 *
 * 建议搭配：VS 2.3.x 用面向 2.3 的 BO 0.12.6 经典 jar；VS 2.4.x 用 BO 0.12.7+。
 */
public final class BeyondOxygenCompat {

    public static final String MOD_ID = "beyond_oxygen";

    private static Boolean loaded;
    private static Method isBlockPosInsideBreathableArea;
    private static Method isInBreathableEnvironment;
    private static Method getHermeticAreaContaining;
    private static boolean resolveFailed;

    private BeyondOxygenCompat() {}

    public static boolean isLoaded() {
        if (loaded == null) {
            loaded = ModList.get().isLoaded(MOD_ID);
        }
        return loaded;
    }

    private static void ensureResolved() {
        if (!isLoaded() || resolveFailed) return;
        if (isBlockPosInsideBreathableArea != null || isInBreathableEnvironment != null) return;
        try {
            ClassLoader cl = BeyondOxygenCompat.class.getClassLoader();
            Class<?> oxygenHelper = Class.forName("com.sierravanguard.beyond_oxygen.utils.OxygenHelper", true, cl);
            try {
                isBlockPosInsideBreathableArea = oxygenHelper.getMethod(
                        "isBlockPosInsideBreathableArea", ServerLevel.class, BlockPos.class);
            } catch (NoSuchMethodException ignored) {}
            try {
                isInBreathableEnvironment = oxygenHelper.getMethod(
                        "isInBreathableEnvironment", LivingEntity.class);
            } catch (NoSuchMethodException ignored) {}

            Class<?> hermeticManager = Class.forName(
                    "com.sierravanguard.beyond_oxygen.utils.HermeticAreaManager", true, cl);
            try {
                getHermeticAreaContaining = hermeticManager.getMethod(
                        "getHermeticAreaContaining", LivingEntity.class);
            } catch (NoSuchMethodException ignored) {}
        } catch (ClassNotFoundException | ExceptionInInitializerError e) {
            resolveFailed = true;
            System.err.println("[RadarAddon] BeyondOxygenCompat resolve failed: " + e.getMessage());
        }
    }

    /** 方块位置是否在 BO 可呼吸/密封相关区域内（通风口加压气室等）。 */
    public static boolean isBlockBreathable(ServerLevel level, BlockPos pos) {
        if (!isLoaded()) return false;
        ensureResolved();
        if (isBlockPosInsideBreathableArea == null) return false;
        try {
            Object result = isBlockPosInsideBreathableArea.invoke(null, level, pos);
            return result instanceof Boolean b && b;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 实体是否处于 BO 可呼吸环境。 */
    public static boolean isEntityBreathable(LivingEntity entity) {
        if (!isLoaded() || entity == null) return false;
        ensureResolved();
        if (isInBreathableEnvironment == null) return false;
        try {
            Object result = isInBreathableEnvironment.invoke(null, entity);
            return result instanceof Boolean b && b;
        } catch (Throwable t) {
            return false;
        }
    }

    /** 实体是否位于某个 HermeticArea 内（反射返回 BO 内部对象，可能为 null）。 */
    public static Object getHermeticAreaContaining(LivingEntity entity) {
        if (!isLoaded() || entity == null) return null;
        ensureResolved();
        if (getHermeticAreaContaining == null) return null;
        try {
            return getHermeticAreaContaining.invoke(null, entity);
        } catch (Throwable t) {
            return null;
        }
    }
}
