package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.AntiRadiationHelper;
import com.yourname.radaraddon.MissileChaseChunkSupport;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.company.MissionEntityRecord;
import com.yourname.radaraddon.fleet.FleetLaunch;
import com.yourname.radaraddon.fleet.FleetLauncherBlockEntity;
import com.yourname.radaraddon.flight.MunitionKinematics;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** A single local intercept track, owned and advanced by the rack's live contract. */
final class DailyIntercept {
    private DailyIntercept() {}

    private static Entity threat(ServerLevel l, UUID id, BlockPos radar) {
        Entity e = ActiveMissileIndex.resolve(l, id);
        return e != null && e.isAlive() && !e.isRemoved() && !AntiRadiationHelper.hasLostLock(e)
                && radar.equals(AntiRadiationHelper.getEmitterBlockPos(e)) ? e : null;
    }

    static boolean online(CompoundTag memory, long now, int count, int capacity, long lastArrival) {
        long silent = memory.getLong("silentUntil");
        if (now < silent) return false;
        if (silent > 0) {
            memory.remove("silentUntil");
            memory.putLong("guardUntil", now + CampaignEmcon.REARM);
        }
        if (now >= memory.getLong("guardUntil") && CampaignEmcon.shouldShut(count, capacity, 0, 1)) {
            memory.putLong("silentUntil", CampaignEmcon.restartAt(now, lastArrival));
            return false;
        }
        return true;
    }

    static boolean scan(ServerLevel l, MissionEntityRecord radar, FleetLauncherBlockEntity rack) {
        long now = l.getGameTime();
        CompoundTag memory = radar.memory;
        memory.remove("incoming");
        if (now < memory.getLong("silentUntil")) return false;
        int count = 0;
        long earliest = Long.MAX_VALUE, latest = now;
        Vec3 origin = radar.pos.add(0, 6, 0);
        for (var contact : ActiveMissileIndex.query(l, origin, CampaignEmcon.RANGE)) {
            Entity e = threat(l, contact.id(), radar.root());
            if (e == null) continue;
            Vec3 pos = MunitionKinematics.worldPos(e), vel = MunitionKinematics.worldDelta(e);
            Vec3 to = origin.subtract(pos);
            if (vel.lengthSqr() < 1e-6 || vel.dot(to) <= 0 || !SensorScanOps.irClear(l, origin, pos)) continue;
            long arrival = now + Math.round(to.length() / vel.length());
            if (arrival < earliest) {
                earliest = arrival;
                memory.putUUID("incoming", contact.id());
            }
            latest = Math.max(latest, arrival);
            count++;
        }
        int capacity = rack != null && (rack.ammo() > 0 || rack.getPersistentData().contains("DailyFlight")) ? 1 : 0;
        return online(memory, now, count, capacity, latest);
    }

    static boolean engage(ServerLevel l, MissionEntityRecord radar, FleetLauncherBlockEntity rack) {
        CompoundTag data = rack.getPersistentData();
        if (data.contains("DailyFlight")) {
            if (!advance(l, data.getCompound("DailyFlight"))) abort(data);
            return false;
        }
        if (!radar.memory.hasUUID("incoming") || !rack.launchReady()) return false;
        var shot = FleetLaunch.create(l, rack.kind().round);
        if (shot == null) return false;
        CompoundTag n = shot.getPersistentData();
        n.putUUID("DailyBank", data.getUUID("DailyUnit"));
        n.putUUID("DailyIntercept", radar.memory.getUUID("incoming"));
        n.putLong("DailyRadar", radar.root().asLong());
        return rack.requestCampaign(shot);
    }

    static boolean begin(ServerLevel l, FleetLauncherBlockEntity rack, CompoundTag shot, Vec3 origin, Vec3 dir) {
        UUID id = shot.getUUID("DailyIntercept");
        Entity e = threat(l, id, BlockPos.of(shot.getLong("DailyRadar")));
        if (e == null || rack.getPersistentData().contains("DailyFlight")) return false;
        CompoundTag track = new CompoundTag();
        track.putUUID("target", id);
        track.putLong("radar", shot.getLong("DailyRadar"));
        track.putLong("tick", l.getGameTime());
        CampaignUnit.vector(track, "p", origin);
        CampaignUnit.vector(track, "d", dir);
        CampaignUnit.vector(track, "t", MunitionKinematics.worldPos(e));
        rack.getPersistentData().put("DailyFlight", track);
        l.playSound(null, origin.x, origin.y, origin.z, ModSounds.MISSILE_LAUNCH.get(), SoundSource.BLOCKS, 2, 1);
        return true;
    }

    static void abort(CompoundTag data) {
        data.remove("DailyFlight");
    }

    static boolean meets(Vec3 from, Vec3 to, Vec3 targetFrom, Vec3 targetTo) {
        Vec3 rel = from.subtract(targetFrom), move = to.subtract(targetTo).subtract(rel);
        double t = Math.max(0, Math.min(1, -rel.dot(move) / Math.max(1e-9, move.lengthSqr())));
        return rel.add(move.scale(t)).lengthSqr() <= 4;
    }

    private static boolean advance(ServerLevel l, CompoundTag track) {
        long now = l.getGameTime(), ticks = now - track.getLong("tick");
        int age = track.getInt("age");
        if (ticks < 0 || ticks > 10 || age + ticks > 320 || !track.hasUUID("target")) return false;
        Entity e = threat(l, track.getUUID("target"), BlockPos.of(track.getLong("radar")));
        if (e == null) return false;
        Vec3 pos = CampaignUnit.vector(track, "p"), dir = CampaignUnit.vector(track, "d");
        Vec3 start = CampaignUnit.vector(track, "t"), end = MunitionKinematics.worldPos(e);
        for (int i = 0; i < ticks; i++) {
            age++;
            Vec3 aim = start.lerp(end, (i + 1d) / ticks);
            if (age > 2) dir = dir.lerp(aim.subtract(pos).normalize(), age < 8 ? .3 : .65).normalize();
            Vec3 next = pos.add(dir.scale(Math.min(CombatRangeConfig.VLS_SAM_MAX_BPT, 1 + age * .42)));
            if (age > 2) {
                var wall = WorldShipRayClip.clip(l, pos, next, 0);
                if (wall != null && !wall.miss()) return false;
                if (meets(pos, next, start.lerp(end, (double)i / ticks), aim)) {
                    ActiveMissileIndex.remove(l, e.getUUID());
                    MissileChaseChunkSupport.notifyDestroyed(l, e.getId());
                    e.discard();
                    l.sendParticles(ParticleTypes.EXPLOSION, aim.x, aim.y, aim.z, 2, .3, .3, .3, 0);
                    l.playSound(null, aim.x, aim.y, aim.z, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 2, .91f);
                    return false;
                }
            }
            if ((age & 1) == 0) {
                l.sendParticles(ParticleTypes.FLAME, pos.x, pos.y, pos.z, 1, .06, .06, .06, .015);
                l.sendParticles(ParticleTypes.CLOUD, pos.x, pos.y, pos.z, 2, .24, .24, .24, .008);
            }
            pos = next;
        }
        track.putLong("tick", now);
        track.putInt("age", age);
        CampaignUnit.vector(track, "p", pos);
        CampaignUnit.vector(track, "d", dir);
        CampaignUnit.vector(track, "t", end);
        return true;
    }
}
