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
    float yaw, pitch, band, height, intensity;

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

    void update(AesaArrayBlockEntity be, Direction facing, float partial) {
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
        boolean electronic = fit.interleavedTws;
        float x = 0, y = 0;
        if (live) {
            var w = f.scan;
            boolean track = f.mode == AirborneMode.STT && f.primaryLockedId != 0;
            boolean raster = !track && Float.isFinite(w.volAzWorld);
            live = raster || track;
            if (live) {
                float az = raster ? w.volAzWorld : AirbornePpiGeom.scanAzCenter(f, (float) f.antennaAngle);
                float el = raster ? w.volElWorld : AirbornePpiGeom.scanElCenter(f);
                if (raster) {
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
        // Gimbal travel is deliberately smaller than the electronic field of view.
        float travel = fit == AirborneRadarProfile.N036_BYELKA ? 0 :
                fit == AirborneRadarProfile.N035_IRBIS ? 10 :
                fit == AirborneRadarProfile.N011M_BARS ? 7 :
                fit == AirborneRadarProfile.ZHUK_ME ? 11 :
                fit == AirborneRadarProfile.SAPFIR_23 ? 13 : 20;
        float blend = (float) -Math.expm1(-dt * (live ? (electronic ? 0.48 : 1.5) : 0.35));
        yaw += (-travel * x - yaw) * blend;
        pitch += (travel * 0.52f * y - pitch) * blend;
        band = x;
        height = y;
        intensity += ((live && electronic ? 1 : 0) - intensity) * (float) -Math.expm1(-dt);
    }
}
