package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.Random;

/**
 * 时间相关的导引误差。误差缓慢漂移，避免每 tick 白噪声造成蛇形抖动。
 */
public final class SeekerTrackError {

    private static final String X = "radaraddon_seek_ex";
    private static final String Y = "radaraddon_seek_ey";
    private static final String Z = "radaraddon_seek_ez";
    private static final String TX = "radaraddon_seek_etx";
    private static final String TY = "radaraddon_seek_ety";
    private static final String TZ = "radaraddon_seek_etz";
    private static final String STAMP = "radaraddon_seek_est";
    private static final int UPDATE_TICKS = 8;

    private SeekerTrackError() {}

    public static Vec3 apply(ServerLevel level, Entity missile, Vec3 trueAim,
                             AamProfile profile, AamSeekerResult result) {
        if (level == null || missile == null || trueAim == null || profile == null
                || profile.kind() == AamKind.NONE || result == null
                || result.outcome() == AamSeekerOutcome.SEDUCED
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return trueAim;
        }
        // Unified radar measurements already contain correlated position/velocity error and bounded coast.
        if (com.yourname.radaraddon.guidance.RadarGuidanceLink.managed(missile)) return trueAim;
        double dist = missile.position().distanceTo(trueAim);
        double rangeFrac = Mth.clamp(dist / Math.max(80.0, profile.seekerRange()), 0.0, 1.5);
        double sigma = 0.06 + 0.55 * rangeFrac * rangeFrac;
        if (!result.datalinkFresh()) sigma += 0.35 + Math.min(7.0, result.searchInflate() * 0.12);
        long shipId = missile.getPersistentData().getLong("target_ship");
        boolean sarh = profile.requiresIllumination();
        boolean midcourse = sarh || dist > profile.pitbullRange();
        if (result.datalinkFresh() && profile.isRadar() && !profile.isIr() && midcourse && shipId != 0L) {
            sigma += com.yourname.radaraddon.radar.RadarWaveQuality.midcourseBlocks(level, shipId, dist);
        }
        if (shipId != 0L && JammingRegistry.isJamming(level, shipId, missile.position(), profile.seekerRange())) {
            sigma += 1.25;
        }
        if (dist <= 80.0 && result.datalinkFresh()) {
            sigma *= Math.max(0.12, dist / 80.0);
        }

        CompoundTag nbt = missile.getPersistentData();
        long now = level.getGameTime();
        if (!nbt.contains(STAMP) || now - nbt.getLong(STAMP) >= UPDATE_TICKS) {
            long window = Math.floorDiv(now, UPDATE_TICKS);
            long seed = missile.getUUID().getMostSignificantBits()
                    ^ Long.rotateLeft(missile.getUUID().getLeastSignificantBits(), 21)
                    ^ (window * 0x9E3779B97F4A7C15L);
            Random random = new Random(seed);
            Vec3 raw = new Vec3(random.nextGaussian(), random.nextGaussian() * 0.65, random.nextGaussian());
            Vec3 los = trueAim.subtract(missile.position());
            if (los.lengthSqr() > 1.0e-8) {
                Vec3 n = los.normalize();
                raw = raw.subtract(n.scale(raw.dot(n)));
            }
            if (raw.lengthSqr() < 1.0e-8) raw = new Vec3(1.0, 0.0, 0.0);
            raw = raw.normalize().scale(sigma * (0.55 + random.nextDouble() * 0.75));
            nbt.putDouble(TX, raw.x);
            nbt.putDouble(TY, raw.y);
            nbt.putDouble(TZ, raw.z);
            nbt.putLong(STAMP, now);
        }

        Vec3 current = new Vec3(nbt.getDouble(X), nbt.getDouble(Y), nbt.getDouble(Z));
        Vec3 target = new Vec3(nbt.getDouble(TX), nbt.getDouble(TY), nbt.getDouble(TZ));
        current = current.lerp(target, 0.14);
        nbt.putDouble(X, current.x);
        nbt.putDouble(Y, current.y);
        nbt.putDouble(Z, current.z);
        return trueAim.add(current);
    }
}
