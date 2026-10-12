package com.yourname.radaraddon.compat.create;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import javax.annotation.Nullable;

/**
 * Create 转速 → 飞艇动力系数 0..1（256 RPM = 满功率）。
 * 反射读 {@code KineticBlockEntity#getSpeed()}，无 Create 时返回 0。
 */
public final class CreateKineticPower {

    public static final float FULL_SPEED = 256f;

    private static volatile Boolean present;
    private static Class<?> kineticClz;
    private static java.lang.reflect.Method getSpeed;
    private static java.lang.reflect.Method isOverStressed;

    private CreateKineticPower() {}

    public static boolean isPresent() {
        Boolean p = present;
        if (p != null) return p;
        try {
            kineticClz = Class.forName("com.simibubi.create.content.kinetics.base.KineticBlockEntity");
            getSpeed = kineticClz.getMethod("getSpeed");
            try {
                isOverStressed = kineticClz.getMethod("isOverStressed");
            } catch (NoSuchMethodException ignored) {
                isOverStressed = null;
            }
            present = true;
        } catch (Throwable t) {
            present = false;
        }
        return present;
    }

    /** 邻接动能方块的最大 |转速|/256。 */
    public static float factorAt(@Nullable Level level, @Nullable BlockPos pos) {
        if (level == null || pos == null || !isPresent()) return 0f;
        float max = 0f;
        for (Direction d : Direction.values()) {
            max = Math.max(max, speedAbs(level.getBlockEntity(pos.relative(d))));
        }
        max = Math.max(max, speedAbs(level.getBlockEntity(pos)));
        return Mth.clamp(max / FULL_SPEED, 0f, 1f);
    }

    public static float factorOf(@Nullable BlockEntity be) {
        if (!isPresent()) return 0f;
        return Mth.clamp(speedAbs(be) / FULL_SPEED, 0f, 1f);
    }

    /** 自身或六邻任一动能块过载应力。 */
    public static boolean overStressedAt(@Nullable Level level, @Nullable BlockPos pos) {
        if (level == null || pos == null || !isPresent() || isOverStressed == null) return false;
        if (overStressed(level.getBlockEntity(pos))) return true;
        for (Direction d : Direction.values()) {
            if (overStressed(level.getBlockEntity(pos.relative(d)))) return true;
        }
        return false;
    }

    private static boolean overStressed(@Nullable BlockEntity be) {
        if (be == null || kineticClz == null || isOverStressed == null) return false;
        if (!kineticClz.isInstance(be)) return false;
        try {
            return Boolean.TRUE.equals(isOverStressed.invoke(be));
        } catch (Throwable t) {
            return false;
        }
    }

    private static float speedAbs(@Nullable BlockEntity be) {
        if (be == null || kineticClz == null || getSpeed == null) return 0f;
        if (!kineticClz.isInstance(be)) return 0f;
        try {
            return Math.abs(((Number) getSpeed.invoke(be)).floatValue());
        } catch (Throwable t) {
            return 0f;
        }
    }
}
