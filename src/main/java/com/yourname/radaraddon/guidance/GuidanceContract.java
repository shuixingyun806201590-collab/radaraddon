package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.GuidanceMode;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/**
 * 发射时生成的制导合同：弹种能力 + 目标航迹 + 失锁策略。
 * 枚举/快照全部是顶层类，禁止再写内部 enum/record。
 */
public final class GuidanceContract {

    public static final String NBT_CONTRACT = "radaraddon_contract";
    public static final String NBT_OWNS = "radaraddon_owns_steering";

    private GuidanceContract() {}

    public static GuidanceContractSpec fromGuidanceMode(long trackId, long shipId, GuidanceMode mode,
                                        boolean arm, @Nullable BlockPos armEmitter,
                                        boolean laserIllum) {
        GuidanceMode m = mode == null ? GuidanceMode.PROPORTIONAL : mode;
        GuidanceTerminal term;
        GuidanceMidcourse mid;
        GuidanceLostPolicy lost;
        if (arm) {
            term = GuidanceTerminal.ANTI_RADIATION;
            mid = GuidanceMidcourse.INERTIAL_DATALINK;
            lost = GuidanceLostPolicy.MEMORY_THEN_HOJ;
        } else if (laserIllum) {
            term = GuidanceTerminal.LASER_SPOT;
            mid = GuidanceMidcourse.BEAM_RIDER;
            lost = GuidanceLostPolicy.MEMORY_THEN_LOST;
        } else if (m == GuidanceMode.PURSUIT) {
            term = GuidanceTerminal.PURSUIT;
            mid = GuidanceMidcourse.INERTIAL_DATALINK;
            lost = GuidanceLostPolicy.BALLISTIC_WOBBLE;
        } else if (m == GuidanceMode.APN) {
            term = GuidanceTerminal.APN;
            mid = GuidanceMidcourse.INERTIAL_DATALINK;
            lost = GuidanceLostPolicy.BALLISTIC_WOBBLE;
        } else {
            term = GuidanceTerminal.PROPORTIONAL;
            mid = GuidanceMidcourse.INERTIAL_DATALINK;
            lost = GuidanceLostPolicy.BALLISTIC_WOBBLE;
        }
        return new GuidanceContractSpec(trackId, shipId, m, mid, term, lost,
                laserIllum || arm, arm, armEmitter, true);
    }

    public static void applyToEntity(Entity entity, GuidanceContractSpec spec) {
        if (entity == null || spec == null) return;
        if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(entity)) return;
        CompoundTag nbt = entity.getPersistentData();
        nbt.putLong(TrackFile.NBT_TRACK_ID, spec.trackId());
        nbt.putLong("target_ship", spec.shipId());
        nbt.putString("radaraddon_guidance", spec.mode().name());
        nbt.putBoolean("radaraddon_guided", true);
        nbt.putBoolean(NBT_OWNS, spec.ownsSteering());
        nbt.putString(NBT_CONTRACT, encode(spec));
        if (spec.arm() && spec.armEmitter() != null
                && com.yourname.radaraddon.AntiRadiationHelper.isArmCapable(entity)) {
            com.yourname.radaraddon.AntiRadiationHelper.tagMissile(entity, spec.armEmitter());
        }
    }

    public static String encode(GuidanceContractSpec s) {
        return s.trackId() + "|" + s.shipId() + "|" + s.mode().name() + "|"
                + s.midcourse().name() + "|" + s.terminal().name() + "|" + s.lostPolicy().name()
                + "|" + (s.requiresIllumination() ? 1 : 0)
                + "|" + (s.arm() ? 1 : 0)
                + "|" + (s.armEmitter() == null ? "" : Long.toString(s.armEmitter().asLong()))
                + "|" + (s.ownsSteering() ? 1 : 0);
    }

    @Nullable
    public static GuidanceContractSpec decode(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        try {
            String[] p = raw.split("\\|", -1);
            if (p.length < 10) return null;
            BlockPos emitter = null;
            if (!p[8].isEmpty()) {
                long packed = Long.parseLong(p[8]);
                emitter = BlockPos.of(packed);
            }
            return new GuidanceContractSpec(
                    Long.parseLong(p[0]),
                    Long.parseLong(p[1]),
                    GuidanceMode.fromString(p[2]),
                    GuidanceMidcourse.valueOf(p[3]),
                    GuidanceTerminal.valueOf(p[4]),
                    GuidanceLostPolicy.valueOf(p[5]),
                    "1".equals(p[6]),
                    "1".equals(p[7]),
                    emitter,
                    "1".equals(p[9]));
        } catch (Exception e) {
            return null;
        }
    }

    @Nullable
    public static GuidanceContractSpec fromEntity(Entity entity) {
        if (entity == null) return null;
        GuidanceContractSpec s = decode(entity.getPersistentData().getString(NBT_CONTRACT));
        if (s != null) return s;
        long ship = entity.getPersistentData().getLong("target_ship");
        if (ship == 0L) ship = entity.getPersistentData().getLong("ai_target_ship");
        if (ship == 0L) return null;
        long tid = entity.getPersistentData().getLong(TrackFile.NBT_TRACK_ID);
        GuidanceMode mode = GuidanceMode.fromString(
                entity.getPersistentData().getString("radaraddon_guidance"));
        boolean arm = com.yourname.radaraddon.AntiRadiationHelper.isArm(entity);
        BlockPos emitter = null;
        if (arm) {
            var nbt = entity.getPersistentData();
            emitter = new BlockPos(
                    nbt.getInt(com.yourname.radaraddon.AntiRadiationHelper.NBT_ARM_X),
                    nbt.getInt(com.yourname.radaraddon.AntiRadiationHelper.NBT_ARM_Y),
                    nbt.getInt(com.yourname.radaraddon.AntiRadiationHelper.NBT_ARM_Z));
        }
        return fromGuidanceMode(tid, ship, mode, arm, emitter, false);
    }

    public static boolean ownsSteering(Entity entity) {
        if (entity == null) return false;
        var nbt = entity.getPersistentData();
        if (nbt.getBoolean(NBT_OWNS)) return true;
        return nbt.getLong("target_ship") != 0L || nbt.getBoolean("radaraddon_guided");
    }
}
