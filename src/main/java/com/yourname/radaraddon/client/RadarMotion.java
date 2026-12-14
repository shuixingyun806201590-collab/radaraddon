package com.yourname.radaraddon.client;

import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity.AirborneMode;
import com.yourname.radaraddon.client.display.AirbornePpiGeom;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.display.SensorFeedCache.AirborneFeed;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Per rendered block. Never keep the block or level alive through the mesh cache. */
final class RadarMotion {
    private long checked = Long.MIN_VALUE;
    private double last = Double.NaN;
    private AirborneFeed feed;
    float yaw, pitch, roll;

    private static AirborneFeed resolve(AesaArrayBlockEntity be, long now) {
        AirborneFeed best = null;
        int rank = 0;
        for (var f : SensorFeedCache.airborneFeeds()) {
            if (!f.fromRadar || f.scan.profileId != be.radarProfile().id
                    || now - f.observationUpdatedAtMs > 2000) continue;
            var console = AntennaIndex.existingBlockEntity(be.getLevel(), f.pos);
            var bound = console instanceof AirborneRadarBlockEntity radar ? radar.getBoundAntennaPos() : null;
            int score;
            if (bound != null) {
                if (!bound.equals(be.getBlockPos())) continue;
                score = 3;
            } else if (SensorFeedCache.sameAirframe(f.pos, be.getBlockPos())) {
                score = 2;
            } else if (f.radarPos != null && f.radarPos.distanceToSqr(be.worldCenter()) < 0.16) {
                // Ground installations can receive their picture before the binding tag.
                score = 1;
            } else continue;
            if (score > rank || (score == rank && f.observationUpdatedAtMs > best.observationUpdatedAtMs)) {
                best = f;
                rank = score;
            }
        }
        return best;
    }

    // Only these models have exposed moving parts. HUD sampling is independent.
    static boolean hasMovingParts(AirborneRadarProfile fit) {
        return fit == AirborneRadarProfile.ZHUK_ME || fit == AirborneRadarProfile.N011M_BARS
                || fit == AirborneRadarProfile.N035_IRBIS;
    }

    void update(AesaArrayBlockEntity be, Direction facing, float partial) {
        if (!hasMovingParts(be.radarProfile())) return;
        long tick = be.getLevel().getGameTime();
        double time = tick + partial;
        if (last == time) return;
        double dt = Double.isNaN(last) || time < last ? 0.25 : Math.min(3, time - last);
        last = time;
        long now = System.currentTimeMillis();
        if (tick != checked) {
            checked = tick;
            feed = resolve(be, now);
        }
        var f = feed;
        boolean live = f != null && f.powered && f.fromRadar && f.scan.rfReady
                && f.mode != AirborneMode.HMS && now - f.observationUpdatedAtMs <= 2000;
        var fit = be.radarProfile();
        boolean bars = fit == AirborneRadarProfile.N011M_BARS;
        boolean irbis = fit == AirborneRadarProfile.N035_IRBIS;
        boolean electronic = bars || irbis;
        float x = 0, y = 0;
        if (live) {
            var w = f.scan;
            boolean track = f.mode == AirborneMode.STT && f.primaryLockedId != 0;
            boolean raster = !track && Float.isFinite(w.volAzWorld);
            live = raster || track;
            if (live) {
                float az = raster ? w.volAzWorld : AirbornePpiGeom.scanAzCenter(f, (float) f.antennaAngle);
                float el = raster ? w.volElWorld : AirbornePpiGeom.scanElCenter(f);
                // A brief electronic dwell should not drag the physical carriage across the nose.
                if (raster && electronic && w.interleaved && Float.isFinite(w.userAzWorld)) {
                    az = w.userAzWorld;
                    el = w.userElWorld;
                }
                if (raster && !electronic) {
                    float[] beam = AirborneBeam.sample(w, time);
                    az += beam[0];
                    el += beam[1];
                }
                if (Float.isFinite(az) && Float.isFinite(el)) {
                    // Project the HUD world ray onto the aircraft axes, including bank.
                    var ship = VS2ReflectionHelper.getShipManagingPos(be.getLevel(), be.getBlockPos());
                    Vec3 front = Vec3.atLowerCornerOf(facing.getNormal());
                    Vec3 up = new Vec3(0, 1, 0);
                    if (ship != null) {
                        Vec3 a = VS2ReflectionHelper.transformDirectionToWorld(ship, front);
                        Vec3 b = VS2ReflectionHelper.transformDirectionToWorld(ship, up);
                        if (a != null && b != null) {
                            front = a.normalize();
                            up = b.normalize();
                        }
                    }
                    double h = Math.toRadians(az), v = Math.toRadians(el);
                    Vec3 ray = new Vec3(Math.cos(h)*Math.cos(v), Math.sin(v), Math.sin(h)*Math.cos(v));
                    double right = ray.dot(front.cross(up)), forward = ray.dot(front);
                    x = (float) Math.toDegrees(Math.atan2(right, forward)) / fit.maxAzHalf;
                    y = (float) Math.toDegrees(Math.atan2(ray.dot(up), Math.hypot(right, forward))) / fit.maxElHalf;
                } else live = false;
            }
        }
        x = Mth.clamp(x, -1, 1);
        y = Mth.clamp(y, -1, 1);
        // Art limits in model space. Leave small offsets to the electronic beam.
        float targetYaw, targetPitch = 0, targetRoll = 0;
        if (irbis) {
            // Roll the plate in its own plane, independently of the yaw pedestal.
            targetYaw = -18 * beyondCenter(x);
            targetRoll = -24 * beyondCenter(y);
        } else if (bars) {
            targetYaw = -14 * beyondCenter(x);
        } else {
            float travel = 11; // Zhuk-ME
            targetYaw = -travel * x;
            targetPitch = travel * 0.52f * y;
        }
        float blend = (float) -Math.expm1(-dt * (live ? (electronic ? 0.20 : 1.5) : 0.35));
        float step = 3 * (float) dt;
        yaw += Mth.clamp((targetYaw - yaw) * blend, -step, step);
        pitch += (targetPitch - pitch) * blend;
        roll += (targetRoll - roll) * blend;
    }

    private static float beyondCenter(float offset) {
        return Math.copySign(Math.max(0, Math.abs(offset) - 0.20f) / 0.80f, offset);
    }
}
