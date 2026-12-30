package com.yourname.radaraddon.siren;

import net.minecraft.nbt.CompoundTag;

public record DiveSirenConfig(int triggerSpeedMps, int diveAngleDeg, DiveSirenMode mode,
                              DiveSirenStyle style, float volumeScale) {
    public static final float REST_SPOOL = .015f;
    public static final DiveSirenConfig DEFAULT = new DiveSirenConfig(35, 20, DiveSirenMode.AUTO_DIVE,
            DiveSirenStyle.COMPACT_FAIRING, 1);

    public DiveSirenConfig {
        triggerSpeedMps = Math.max(15, Math.min(200, triggerSpeedMps));
        diveAngleDeg = Math.max(5, Math.min(60, diveAngleDeg));
        volumeScale = Float.isFinite(volumeScale) ? Math.max(.2f, Math.min(1.5f, volumeScale)) : 1;
    }

    void save(CompoundTag tag) {
        tag.putInt("triggerSpeedMps", triggerSpeedMps);
        tag.putInt("diveAngleDeg", diveAngleDeg);
        tag.putString("mode", mode.name());
        tag.putString("style", style.name());
        tag.putFloat("volumeScale", volumeScale);
    }

    static DiveSirenConfig read(CompoundTag tag) {
        var mode = DEFAULT.mode;
        var style = DEFAULT.style;
        for (var candidate : DiveSirenMode.values()) if (candidate.name().equals(tag.getString("mode"))) mode = candidate;
        for (var candidate : DiveSirenStyle.values()) if (candidate.name().equals(tag.getString("style"))) style = candidate;
        return new DiveSirenConfig(tag.contains("triggerSpeedMps") ? tag.getInt("triggerSpeedMps") : DEFAULT.triggerSpeedMps,
                tag.contains("diveAngleDeg") ? tag.getInt("diveAngleDeg") : DEFAULT.diveAngleDeg, mode, style,
                tag.contains("volumeScale") ? tag.getFloat("volumeScale") : DEFAULT.volumeScale);
    }
}
