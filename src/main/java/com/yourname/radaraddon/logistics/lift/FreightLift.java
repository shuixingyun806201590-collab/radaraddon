package com.yourname.radaraddon.logistics.lift;

import com.yourname.radaraddon.campaign.CampaignChunks;
import com.yourname.radaraddon.campaign.CampaignRoadQuery;
import com.yourname.radaraddon.campaign.road.RoadDeck;
import com.yourname.radaraddon.farshell.FarUnits;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

/** The manifest owns movement and hp. Entity unload, a viewer leaving and a real transport loss are distinct. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class FreightLift {
    private static final Map<ServerLevel, FreightWorld> WORLDS = new IdentityHashMap<>();

    static {
        FarUnits.onDamage(FreightLift::farHit);
    }

    private FreightLift() {}

    /** Once per server tick per active job. Pass the job's own persisted compound; speed = 0 pauses a closed road.
     * Deck heights are first free Y. Carrier endpoints are shipyard coordinates, never physical spawn positions. */
    public static FreightStep tick(ServerLevel level, UUID job, UUID owner, FreightKind kind, CompoundTag state,
                                   Vec3 start, Vec3 waypoint, boolean finalLeg, double speed) {
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return paused(state);
        FreightWorld world = WORLDS.computeIfAbsent(level, l -> new FreightWorld());
        long source = FreightTrack.sourceId(job);
        FreightTrack track = world.jobs.get(source);
        if (track != null && (!track.job.equals(job) || !track.owner.equals(owner) || track.kind != kind))
            return paused(state);
        FreightDock target = FreightDock.resolve(level, waypoint);
        boolean fresh = !state.contains("deckY");
        boolean onPad = kind == FreightKind.HELICOPTER && state.getInt("stage") == FreightMotion.START;
        FreightDock departure = fresh || onPad ? FreightDock.resolve(level, start) : null;
        boolean waiting = target == null || (fresh || onPad) && departure == null;
        state.putBoolean("waitingForDock", waiting);
        if (fresh && waiting) return paused(state);
        if (track == null || track.state != state) {
            if (track != null) remove(level, job);
            track = new FreightTrack(job, owner, kind, state, departure == null ? Vec3.ZERO : departure.position(),
                    target == null ? Vec3.ZERO : target.position());
            world.jobs.put(source, track);
        }
        FreightMotion motion = track.motion;
        if (state.getBoolean("redirectHome")) {
            state.remove("redirectHome");
            if (track.hp() > 0 && motion.crashTicks == 0) motion.recall(kind);
        }
        boolean lost = false;
        boolean paused = false;
        if (!(track.hp() > 0) || motion.crashTicks > 0) {
            motion.reached = false;
            lost = motion.crash(kind, ground(level, track));
        } else if (target == null || onPad && departure == null || !Double.isFinite(speed) || speed <= 0) {
            motion.reached = false;
            paused = true;
            // Preserve airspeed through a temporary endpoint outage. A truck restarts from rest.
            if (kind == FreightKind.TRUCK) motion.roadSpeed = motion.vx = motion.vy = motion.vz = 0;
        } else {
            if (onPad) {
                Vec3 pad = departure.position();
                Vec3 inherit = departure.velocity();
                motion.x = pad.x;
                motion.y = motion.deckY = pad.y;
                motion.z = pad.z;
                motion.vx = inherit.x;
                motion.vy = inherit.y;
                motion.vz = inherit.z;
            }
            Vec3 goal = target.position(), velocity = target.velocity();
            motion.step(kind, goal.x, goal.y, goal.z, finalLeg, speed, velocity.x, velocity.y, velocity.z);
            if (kind == FreightKind.TRUCK && track.model != null &&
                    world.distanceSquared(level, new Vec3(motion.x, motion.y, motion.z)) <= 2000 * 2000)
                suspension(level, track);
        }
        track.save();
        Vec3 pos = new Vec3(motion.x, motion.y, motion.z);
        Vec3 velocity = paused ? Vec3.ZERO : new Vec3(motion.vx, motion.vy, motion.vz);
        if (lost || (finalLeg && motion.reached)) {
            remove(level, job);
        } else {
            present(level, world, source, track, pos, velocity);
        }
        return new FreightStep(pos, velocity, motion.reached, lost, track.entity != null);
    }

    private static FreightStep paused(CompoundTag state) {
        return new FreightStep(new Vec3(state.getDouble("x"), state.getDouble("y"), state.getDouble("z")),
                Vec3.ZERO, false, false, false);
    }

    /** Release only the transient projection. The dispatcher may keep the NBT or finish the job. */
    public static void remove(ServerLevel level, UUID job) {
        FreightWorld world = WORLDS.get(level);
        if (world == null) return;
        long source = FreightTrack.sourceId(job);
        FreightTrack track = world.jobs.get(source);
        if (track == null || !track.job.equals(job)) return;
        world.jobs.remove(source);
        track.discard();
        hide(level, source, track);
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        FreightWorld world = WORLDS.remove(level);
        if (world != null) world.jobs.forEach((id, t) -> hide(level, id, t));
    }

    private static void hide(ServerLevel level, long source, FreightTrack track) {
        if (track.lastPose != Long.MIN_VALUE) FarUnits.remove(level, source);
        track.lastPose = Long.MIN_VALUE;
        track.lastEntity = -1;
        track.state.remove("target");
    }

    private static void present(ServerLevel level, FreightWorld world, long source, FreightTrack track,
                                Vec3 bottom, Vec3 velocity) {
        double distance = world.distanceSquared(level, bottom);
        if (distance > 2000 * 2000) {
            track.discard();
            hide(level, source, track);
            return;
        }
        if (track.model == null) track.model = FreightBlueprint.forKind(track.kind);
        FreightBlueprint model = track.model;
        if (model == null) return;
        FreightMotion m = track.motion;
        Vec3 center = bottom.add(0, model.box.getYsize() * .5, 0);
        if (world.distanceSquared(level, center) < 256 * 256 && CampaignChunks.loaded(level, BlockPos.containing(center))) {
            if (track.entity != null && track.entity.isRemoved()) track.entity = null;
            if (track.entity == null) {
                FreightEntity view = FreightEntity.create(level, source, model);
                view.pose(m, center, velocity);
                if (level.addFreshEntity(view)) track.entity = view;
            } else track.entity.pose(m, center, velocity);
            effects(level, track, bottom);
        } else track.discard();
        if (m.crashTicks > 0) {
            hide(level, source, track);
            return;
        }
        int entity = track.entity == null ? -1 : track.entity.getId();
        long now = level.getGameTime();
        boolean moving = velocity.lengthSqr() > 1e-8;
        if (track.lastPose != Long.MIN_VALUE && entity == track.lastEntity && moving == track.moving
                && now - track.lastPose < 10) return;
        if (world.registered.add(model.key)) FarUnits.define(level, model.key, model.cells);
        // The common shell owns the external OBB and VirtualTargetRegistry id. Never create a duplicate target.
        long target = FarUnits.dynamic(level, source, model.key, center,
                FreightPose.rotation(model.nose, m.yaw, m.pitch, m.roll), velocity, track.hp() / track.kind.health, entity);
        if (target > 0 && track.kind == FreightKind.HELICOPTER)
            com.yourname.radaraddon.farshell.ShellServer.appearance(level, target, model.rotorLayout(), m.spin);
        track.lastPose = now;
        track.lastEntity = entity;
        track.moving = moving;
        if (target > 0) track.state.putLong("target", target);
        else track.state.remove("target");
    }

    static boolean hit(ServerLevel level, long source, FreightEntity view, float power) {
        FreightWorld world = WORLDS.get(level);
        FreightTrack track = world == null ? null : world.jobs.get(source);
        return track != null && track.entity == view && track.damage(power);
    }

    private static void farHit(ServerLevel level, long source, Vec3 at, float power, int disabled) {
        FreightWorld world = WORLDS.get(level);
        FreightTrack track = world == null ? null : world.jobs.get(source);
        if (track != null) track.damage((disabled & FarUnits.DESTROYED) != 0 ? track.kind.health : power);
    }

    private static double ground(ServerLevel level, FreightTrack track) {
        FreightMotion m = track.motion;
        if (track.kind == FreightKind.TRUCK) return m.y;
        int x = Mth.floor(m.x), z = Mth.floor(m.z);
        var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
        if (chunk == null) return m.deckY;
        return chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1;
    }

    private static void suspension(ServerLevel level, FreightTrack track) {
        FreightMotion m = track.motion;
        double angle = Math.toRadians(m.yaw);
        double fx = -Math.sin(angle), fz = Math.cos(angle);
        double axle = track.model.wheelbase * .5, side = track.model.track * .5;
        double ax = fx * axle, az = fz * axle, sx = fz * side, sz = -fx * side;
        m.suspension(wheel(level, m, ax + sx, az + sz), wheel(level, m, ax - sx, az - sz),
                wheel(level, m, -ax + sx, -az + sz), wheel(level, m, -ax - sx, -az - sz),
                2 * axle, 2 * side);
    }

    private static double wheel(ServerLevel level, FreightMotion truck, double dx, double dz) {
        int y = CampaignRoadQuery.deckY(level, Mth.floor(truck.x + dx), Mth.floor(truck.z + dz));
        return y == RoadDeck.NONE ? truck.y : y;
    }

    private static void effects(ServerLevel level, FreightTrack track, Vec3 bottom) {
        FreightMotion m = track.motion;
        if ((level.getGameTime() & 1) != 0) return;
        if (m.crashTicks > 0) {
            level.sendParticles(ParticleTypes.LARGE_SMOKE, bottom.x, bottom.y + 2, bottom.z, 6, 1, .7, 1, .035);
        } else if (track.kind == FreightKind.HELICOPTER && m.spin > .15 &&
                (m.stage <= FreightMotion.RISE || m.stage == FreightMotion.LAND)) {
            level.sendParticles(ParticleTypes.POOF, m.x, m.y + .12, m.z, (int) (m.spin * 7), 3, .1, 3, .08);
        } else if (track.kind == FreightKind.PLANE && (m.stage == FreightMotion.START || m.stage == FreightMotion.BRAKE)) {
            double length = track.model.box.getZsize() * .39;
            double yaw = Math.toRadians(m.yaw);
            level.sendParticles(ParticleTypes.CLOUD, m.x + length * Math.sin(yaw), m.y + .4,
                    m.z - length * Math.cos(yaw), 4, 2, .35, 2, .04);
        }
    }
}
