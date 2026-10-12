package com.yourname.radaraddon.ordnance;

import com.yourname.radaraddon.flight.MunitionProfile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;

/**
 * Spawn/load snapshot only. Unknown layout codes are rejected here and never passed through
 * {@link OrdinanceKind#fromCode}'s CHARGE fallback. A rejected layout stays on the old flight path.
 */
public final class OrdinanceAssembly {
    public static final int KIND = 5;
    static {
        if (OrdinanceKind.MOTOR.ordinal() != OrdinanceModuleMap.MOTOR
                || OrdinanceKind.FILLER.ordinal() != OrdinanceModuleMap.FILLER
                || OrdinanceKind.values().length != OrdinanceModuleMap.CODE_LIMIT) {
            throw new ExceptionInInitializerError("ordinance kind ordinals drifted from the assembly map");
        }
    }

    private OrdinanceAssembly() {}

    public static boolean eligible(Entity entity) {
        if (!(entity instanceof OrdinanceMissileEntity)) return false;
        try {
            resolve(entity.saveWithoutId(new CompoundTag()));
            return true;
        } catch (RuntimeException rejected) {
            return false;
        }
    }

    /** Rail/airborne hold from the existing flight clock. Does not add fuel or change yield. */
    public static boolean blocksDetonation(Entity entity) {
        return entity instanceof OrdinanceMissileEntity
                && entity.tickCount < OrdinanceBallisticFlight.airborneSafeTicks(entity);
    }

    public static boolean armorPiercing(byte[] layout) {
        int nose = nose(layout);
        return nose == OrdinanceModuleMap.NOSE_AP;
    }

    public static MunitionProfile resolve(CompoundTag snapshot) {
        if (snapshot == null) throw new IllegalArgumentException("missing ordinance snapshot");
        byte[] layout = layout(snapshot);
        if (!fuelPresent(snapshot) && hasMotor(layout)) {
            throw new IllegalArgumentException("unlabeled ordinance fuel stays on the old path");
        }
        CompoundTag data = forgeData(snapshot);
        int units = fuelUnits(snapshot, data);
        double mid = accel(snapshot, data, OrdinanceBallisticFlight.NBT_MID);
        double term = accel(snapshot, data, OrdinanceBallisticFlight.NBT_TERM);
        int[] codes = new int[layout.length];
        for (int i = 0; i < layout.length; i++) codes[i] = layout[i] & 0xFF;
        return OrdinanceModuleMap.profile(codes, units, mid, term);
    }

    private static boolean hasMotor(byte[] layout) {
        if (layout == null) return false;
        for (byte code : layout) if ((code & 0xFF) == OrdinanceModuleMap.MOTOR) return true;
        return false;
    }

    private static int nose(byte[] layout) {
        if (layout == null) return -1;
        int nose = -1;
        for (byte raw : layout) {
            int code = raw & 0xFF;
            if (code == OrdinanceModuleMap.NOSE || code == OrdinanceModuleMap.NOSE_AP) nose = code;
        }
        return nose;
    }

    private static byte[] layout(CompoundTag snapshot) {
        if (!snapshot.contains("ord_layout")) throw new IllegalArgumentException("ordinance layout missing");
        byte[] raw = snapshot.getByteArray("ord_layout");
        if (raw.length < 1 || raw.length > OrdinanceModuleMap.MAX_SEGMENTS) {
            throw new IllegalArgumentException("ordinance layout length");
        }
        for (byte code : raw) {
            if (!OrdinanceModuleMap.legal(code & 0xFF)) throw new IllegalArgumentException("unknown ordinance code");
        }
        return raw;
    }

    private static boolean fuelPresent(CompoundTag snapshot) {
        CompoundTag data = forgeData(snapshot);
        return snapshot.contains(OrdinanceBallisticFlight.NBT_FUEL_LEFT)
                || snapshot.contains(OrdinanceBallisticFlight.NBT_FUEL)
                || data.contains(OrdinanceBallisticFlight.NBT_FUEL_LEFT)
                || data.contains(OrdinanceBallisticFlight.NBT_FUEL);
    }

    /** Actual load. Quota {@code ord_fuel_q} is intentionally unread. */
    private static int fuelUnits(CompoundTag snapshot, CompoundTag data) {
        if (snapshot.contains(OrdinanceBallisticFlight.NBT_FUEL_LEFT)) return snapshot.getInt(OrdinanceBallisticFlight.NBT_FUEL_LEFT);
        if (data.contains(OrdinanceBallisticFlight.NBT_FUEL_LEFT)) return data.getInt(OrdinanceBallisticFlight.NBT_FUEL_LEFT);
        if (snapshot.contains(OrdinanceBallisticFlight.NBT_FUEL)) return snapshot.getInt(OrdinanceBallisticFlight.NBT_FUEL);
        if (data.contains(OrdinanceBallisticFlight.NBT_FUEL)) return data.getInt(OrdinanceBallisticFlight.NBT_FUEL);
        return 0;
    }

    private static double accel(CompoundTag snapshot, CompoundTag data, String key) {
        if (snapshot.contains(key)) return snapshot.getDouble(key);
        if (data.contains(key)) return data.getDouble(key);
        return OrdinanceBuild.DEFAULT_ACCEL;
    }

    private static CompoundTag forgeData(CompoundTag snapshot) {
        return snapshot.contains("ForgeData") ? snapshot.getCompound("ForgeData") : new CompoundTag();
    }
}
