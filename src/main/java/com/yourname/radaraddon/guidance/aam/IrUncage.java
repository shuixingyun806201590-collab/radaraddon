package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.aam.AamRackSettings;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/**
 * FOX-2 出膛后缩圈：先宽视场，延迟后收到最终半锥。独立顶层类。
 */
public final class IrUncage {

    public static final String NBT_UNCAGE = "radaraddon_ir_uncage";
    public static final String NBT_FINAL_FOV = "radaraddon_ir_final_fov";
    /** 打开时半锥（全视场 50°） */
    public static final double HALF_OPEN = 25.0;
    /** 缩圈持续约 1s */
    public static final int SHRINK_TICKS = 20;

    private IrUncage() {}

    public static void stamp(Entity missile, AamRackSettings.Data cfg) {
        if (missile == null) {
            return;
        }
        AamKind k = AamKind.fromEntity(missile);
        if (!k.isIrOnly()) {
            return;
        }
        AamRackSettings.Data s = cfg == null ? AamRackSettings.defaults() : cfg.sanitized();
        CompoundTag nbt = missile.getPersistentData();
        nbt.putInt(NBT_UNCAGE, s.uncageTicks());
        nbt.putFloat(NBT_FINAL_FOV, s.finalFovDeg());
    }

    public static double liveHalfCone(@Nullable Entity missile, @Nullable AamProfile profile) {
        if (profile == null) {
            return HALF_OPEN;
        }
        if (missile == null || !profile.kind().isIrOnly()) {
            return profile.seekerHalfConeDeg();
        }
        int delay = AamRackSettings.UNCAGE_DEFAULT;
        float finalFull = AamRackSettings.FINAL_FOV_DEFAULT;
        CompoundTag nbt = missile.getPersistentData();
        if (nbt.contains(NBT_UNCAGE)) {
            delay = Mth.clamp(nbt.getInt(NBT_UNCAGE), AamRackSettings.UNCAGE_MIN, AamRackSettings.UNCAGE_MAX);
        }
        if (nbt.contains(NBT_FINAL_FOV)) {
            finalFull = Mth.clamp(nbt.getFloat(NBT_FINAL_FOV), AamRackSettings.FINAL_FOV_MIN, AamRackSettings.FINAL_FOV_MAX);
        }
        double finalHalf = finalFull * 0.5;
        int age = Math.max(0, missile.tickCount - AamDropSafe.freefallTicks(missile));
        if (age <= delay) {
            return HALF_OPEN;
        }
        double t = (age - delay) / (double) SHRINK_TICKS;
        t = Mth.clamp(t, 0.0, 1.0);
        return Mth.lerp(t, HALF_OPEN, finalHalf);
    }
}
