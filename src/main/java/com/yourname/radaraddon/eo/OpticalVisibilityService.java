package com.yourname.radaraddon.eo;

import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.guidance.FarOptics;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractGlassBlock;
import net.minecraft.world.level.block.StainedGlassPaneBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;

/** Server-thread EO measurements, independent of radar availability and rendering state. */
public final class OpticalVisibilityService {
    public static final double MAX_RANGE = OpticalTuning.ACQUIRE_RANGE;
    private static final Map<ServerLevel, LinkedHashMap<Long, OpticalClimate>> CLIMATE = new IdentityHashMap<>();
    private OpticalVisibilityService() {}

    public static OpticalObservation acquire(ServerLevel level, Vec3 origin, Vec3 direction, double range,
                                              OpticalChannel channel, long skipShipId) {
        return acquire(level, origin, direction, range, channel, skipShipId, OpticalSensorSpec.DEFAULT);
    }
    public static OpticalObservation acquire(ServerLevel level, Vec3 origin, Vec3 direction, double range,
                                              OpticalChannel channel, long skipShipId, OpticalSensorSpec spec) {
        return acquire(level, origin, direction, range, channel, skipShipId, spec, false);
    }
    static OpticalObservation acquire(ServerLevel level, Vec3 origin, Vec3 direction, double range,
                                      OpticalChannel channel, long skipShipId, OpticalSensorSpec spec, boolean designation) {
        return acquire(level,origin,direction,range,channel,skipShipId,spec,designation,false);
    }
    static OpticalObservation acquire(ServerLevel level, Vec3 origin, Vec3 direction, double range,
                                      OpticalChannel channel, long skipShipId, OpticalSensorSpec spec, boolean designation, boolean flight) {
        if (!valid(level, origin) || !OpticalTargetRef.finite(direction) || direction.lengthSqr() < 1e-12
                || !Double.isFinite(range) || range <= 0 || channel == null)
            return failed(level, null, channel, origin, OpticalVisibility.UNKNOWN, "invalid_input");
        Vec3 end = origin.add(direction.normalize().scale(Math.min(MAX_RANGE, range)));
        OpticalRayHit hit = scene(level, origin, end, channel, skipShipId, flight);
        // Only a pod acquisition or laser ray consults the distant OBB directory. The first
        // terrain/ship/unknown boundary limits the segment, even when a box straddles it.
        if (designation || channel == OpticalChannel.LASER) {
            Vec3 shell = FarOptics.pick(level, origin, hit.point());
            if (shell != null && origin.distanceToSqr(shell) <= Math.min(MAX_RANGE * MAX_RANGE, range * range))
                return measured(level, origin, OpticalTargetRef.world(level.dimension().location(), shell),
                        shell, channel, hit.transmission(), spec);
        }
        if (hit.visibility() != OpticalVisibility.CLEAR || hit.target() == null)
            return failed(level, null, channel, hit.point(), hit.visibility(), hit.reason());
        return measured(level, origin, hit.target(), hit.point(), channel, hit.transmission(), spec);
    }

    public static OpticalVisibilityResult trace(ServerLevel level, Vec3 origin, Vec3 direction, double range,
                                                OpticalChannel channel, long skipShipId) {
        return acquire(level, origin, direction, range, channel, skipShipId).visibility();
    }

    public static OpticalObservation observe(ServerLevel level, Vec3 origin, OpticalTargetRef target,
                                              OpticalChannel channel, long skipShipId) {
        return observe(level, origin, target, channel, skipShipId, OpticalSensorSpec.DEFAULT);
    }
    public static OpticalObservation observe(ServerLevel level, Vec3 origin, OpticalTargetRef target,
                                              OpticalChannel channel, long skipShipId, OpticalSensorSpec spec) {
        return observe(level,origin,target,channel,skipShipId,spec,false);
    }
    static OpticalObservation observe(ServerLevel level, Vec3 origin, OpticalTargetRef target,
                                      OpticalChannel channel, long skipShipId, OpticalSensorSpec spec, boolean flight) {
        if (!valid(level, origin) || target == null || channel == null || !level.dimension().location().equals(target.dimension()))
            return failed(level, target, channel, origin, OpticalVisibility.UNKNOWN, "invalid_target");
        // A helicopter round remembers only the contact id. Re-observe at the missile's
        // own origin each sample, including TV / IR. Ordinary world points have id zero.
        if (target.kind() == OpticalTargetKind.WORLD_POINT && target.shipId() > 0) {
            var far = HeliFarSight.current(level, target.shipId());
            if (far == null || origin.distanceToSqr(far.center) > MAX_RANGE * MAX_RANGE)
                return failed(level, target, channel, origin, OpticalVisibility.BLOCKED, "target_missing");
            var boundary = scene(level, origin, far.center, channel, skipShipId, flight);
            Vec3 surface = HeliFarSight.firstSurface(level, origin, boundary.point(), far);
            if (surface == null)
                return failed(level, target, channel, origin,
                        boundary.visibility() == OpticalVisibility.UNKNOWN ? OpticalVisibility.UNKNOWN : OpticalVisibility.BLOCKED, "occluded");
            var ref = new OpticalTargetRef(target.dimension(), OpticalTargetKind.WORLD_POINT, far.id, null, surface);
            var sample = measured(level, origin, ref, surface, channel, boundary.transmission(), spec);
            if (!sample.visibility().clear()) return sample;
            return new OpticalObservation(ref, surface, HeliFarSight.velocity(far), sample.tick(), channel,
                    sample.quality(), sample.visibility());
        }
        Vec3 point = OpticalTargets.position(level, target);
        if (point == null) return failed(level, target, channel, origin, OpticalVisibility.BLOCKED, "target_missing");
        if (target.kind() == OpticalTargetKind.MUNITION) {
            var runtime = MunitionRuntime.find(level);
            if (runtime == null || runtime.resolve(target.entityId()) == null)
                return failed(level, target, channel, origin, OpticalVisibility.UNKNOWN, "target_geometry_pending");
        }
        if (origin.distanceTo(point) > MAX_RANGE) return failed(level, target, channel, origin, OpticalVisibility.BLOCKED, "range");
        boolean emptyAnchor = false, pendingAnchor = false;
        // A destroyed world/ship anchor must not silently become a valid patch of air.
        if (target.kind() == OpticalTargetKind.WORLD_POINT || target.kind() == OpticalTargetKind.SHIP) {
            Level targetLevel = level;
            if (target.kind() == OpticalTargetKind.SHIP) targetLevel = VsPhysics.shipLevel(level, VsPhysics.shipById(level, target.shipId()));
            OpticalBlockView view = new OpticalBlockView(targetLevel, target.kind() == OpticalTargetKind.WORLD_POINT);
            BlockPos anchor = BlockPos.containing(target.point());
            BlockState state = view.state(anchor);
            if (state == null) {
                // Nobody can break blocks in a chunk nobody has loaded: an unloaded hull keeps its anchor, and a
                // ground point there must still sit at or under the estimated surface.
                if (target.kind() == OpticalTargetKind.WORLD_POINT) {
                    int surface = OpticalTerrainEstimate.surface(level, anchor.getX(), anchor.getZ());
                    pendingAnchor = surface == OpticalTerrainEstimate.NONE;
                    emptyAnchor = pendingAnchor || anchor.getY() >= surface;
                }
            } else emptyAnchor = state.isAir();
        }
        OpticalRayHit hit = scene(level, origin, point, channel, skipShipId, flight);
        if (emptyAnchor) {
            // A far contact has no voxel. Revalidate it from this observer, never accept arbitrary air.
            Vec3 shell = target.kind() == OpticalTargetKind.WORLD_POINT ? FarOptics.pick(level, origin, hit.point()) : null;
            if (shell != null && shell.distanceToSqr(point) < OpticalTuning.SURFACE_HIT_TOLERANCE_SQ)
                return measured(level, origin, target, point, channel, hit.transmission(), spec);
            if (pendingAnchor || hit.visibility() == OpticalVisibility.UNKNOWN)
                return failed(level, target, channel, origin, OpticalVisibility.UNKNOWN, "terrain_pending");
            if (hit.visibility() == OpticalVisibility.BLOCKED || origin.distanceToSqr(hit.point()) + .04 < origin.distanceToSqr(point))
                return failed(level, target, channel, hit.point(), OpticalVisibility.BLOCKED, "occluded");
            return failed(level, target, channel, origin, OpticalVisibility.BLOCKED, "anchor_destroyed");
        }
        if (hit.visibility() != OpticalVisibility.CLEAR)
            return failed(level, target, channel, hit.point(), hit.visibility(), hit.reason());
        OpticalVisibility visible = OpticalVisibilityRules.observed(target.kind(), hit.visibility(), hit.target() != null,
                sameTarget(target, hit.target()), hit.point().distanceToSqr(point));
        if (visible != OpticalVisibility.CLEAR) return failed(level, target, channel, hit.point(), visible, "occluded");
        return measured(level, origin, target, point, channel, hit.transmission(), spec);
    }

    private static boolean sameTarget(OpticalTargetRef a, OpticalTargetRef b) {
        if (a == null || b == null || a.kind() != b.kind()) return false;
        return switch (a.kind()) {
            case WORLD_POINT -> a.point().distanceToSqr(b.point()) < OpticalTuning.SURFACE_HIT_TOLERANCE_SQ;
            case SHIP -> a.shipId() == b.shipId();
            case ENTITY, MUNITION -> a.entityId().equals(b.entityId());
        };
    }
    private static OpticalObservation measured(ServerLevel level, Vec3 origin, OpticalTargetRef target, Vec3 point, OpticalChannel channel,
                                                double glassTransmission, OpticalSensorSpec spec) {
        OpticalClimate climate = climate(level, origin);
        double transmission = OpticalObscurants.transmission(level, origin, point, channel) * glassTransmission;
        double q = OpticalEnvironment.quality(channel, origin.distanceTo(point), climate.day(), climate.rain(), climate.thunder(), climate.fog(), transmission);
        double angular = (spec == null ? OpticalSensorSpec.DEFAULT : spec).targetQuality(projectedDiameter(level, target, origin, point), origin.distanceTo(point));
        q *= angular;
        // Same bar as OpticalTrack.usable: below it a "clear" sample could never be acquired.
        if (q < OpticalTrack.MIN_QUALITY) return failed(level, target, channel, origin, OpticalVisibility.BLOCKED,
                angular < OpticalTrack.MIN_QUALITY ? "resolution" : transmission < .1 ? "smoke" : "low_contrast");
        return new OpticalObservation(target, point, OpticalTargets.velocity(level, target), level.getGameTime(), channel, q,
                new OpticalVisibilityResult(OpticalVisibility.CLEAR, point, transmission, "clear"));
    }
    private static double projectedDiameter(ServerLevel level, OpticalTargetRef target, Vec3 origin, Vec3 point) {
        AABB box = null;
        if (target.kind() == OpticalTargetKind.SHIP) box = VsPhysics.worldBounds(VsPhysics.shipById(level, target.shipId()));
        else if (target.kind() == OpticalTargetKind.ENTITY) { Entity e = level.getEntity(target.entityId()); if (e != null) box = e.getBoundingBox(); }
        else if (target.kind() == OpticalTargetKind.MUNITION) {
            var runtime = MunitionRuntime.find(level); Entity e = runtime == null ? null : runtime.resolve(target.entityId());
            if (e != null) box = e.getBoundingBox();
        }
        if (box == null) return target.kind() == OpticalTargetKind.WORLD_POINT ? 1 : .1;
        Vec3 direction = point.subtract(origin).normalize();
        Vec3 right = direction.cross(Math.abs(direction.y) < .95 ? new Vec3(0,1,0) : new Vec3(1,0,0)).normalize();
        Vec3 up = direction.cross(right).normalize();
        double width = Math.abs(right.x)*box.getXsize()+Math.abs(right.y)*box.getYsize()+Math.abs(right.z)*box.getZsize();
        double height = Math.abs(up.x)*box.getXsize()+Math.abs(up.y)*box.getYsize()+Math.abs(up.z)*box.getZsize();
        return Math.sqrt(width*height);
    }
    private static OpticalObservation failed(ServerLevel level, OpticalTargetRef target, OpticalChannel channel,
                                              Vec3 point, OpticalVisibility status, String reason) {
        return new OpticalObservation(target, null, Vec3.ZERO, level == null ? 0 : level.getGameTime(), channel, 0,
                new OpticalVisibilityResult(status, point, status == OpticalVisibility.CLEAR ? 1 : 0, reason));
    }
    private static boolean valid(ServerLevel level, Vec3 point) {
        if (level == null || !VsPhysics.isLiveLevel(level) || !OpticalTargetRef.finite(point)) return false;
        if (!level.getServer().isSameThread()) throw new IllegalStateException("EO measurements require server thread");
        return Math.abs(point.x) <= 3e7 && Math.abs(point.z) <= 3e7;
    }
    private static OpticalClimate climate(ServerLevel level, Vec3 point) {
        var cache = CLIMATE.computeIfAbsent(level, unused -> new LinkedHashMap<>(16, .75f, true));
        BlockPos pos = BlockPos.containing(point); long key = net.minecraft.world.level.ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4);
        OpticalClimate old = cache.get(key); long tick = level.getGameTime();
        if (old != null && tick - old.tick() >= 0 && tick - old.tick() < 10) return old;
        double fog = 0;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk != null) {
            var biome = chunk.getNoiseBiome(pos.getX() >> 2, pos.getY() >> 2, pos.getZ() >> 2);
            if (biome.is(BiomeTags.IS_FOREST) && level.isRaining()) fog = .15;
        }
        OpticalClimate result = new OpticalClimate(tick, OpticalEnvironment.daylight(level.getDayTime()),
                level.getRainLevel(1), level.getThunderLevel(1), fog);
        cache.put(key, result); while (cache.size() > 256) cache.remove(cache.keySet().iterator().next());
        return result;
    }
    public static void clear(ServerLevel level) { CLIMATE.remove(level); OpticalEntityCandidates.clear(level); OpticalTerrainEstimate.clear(level); }
    public static void clearAll() { CLIMATE.clear(); OpticalEntityCandidates.clearAll(); OpticalTerrainEstimate.clearAll(); }
    public static int entityCellQueries(ServerLevel level) { return OpticalEntityCandidates.queries(level); }

    private static OpticalRayHit scene(ServerLevel level, Vec3 from, Vec3 to, OpticalChannel band, long skipShip, boolean flight) {
        java.util.List<OpticalGlassHit> glass = new java.util.ArrayList<>();
        OpticalRayHit aircraftMask=EoWingmanStations.ownMask(level,from,to,band,glass);
        Vec3 extent=aircraftMask==null?to:aircraftMask.point();
        OpticalTerrainCache.prepare(level, from, extent);
        OpticalRayHit best = blocks(level, from, extent, band, 0, null, level, glass, null, null);
        if(aircraftMask!=null&&from.distanceToSqr(aircraftMask.point())<=from.distanceToSqr(best.point())+1e-10)best=aircraftMask;
        // Ship AABBs are only broadphase; actual local voxel surface decides acquisition.
        for (Object ship : VsPhysics.rayShips(level, from, best.point())) {
            long id = VsPhysics.shipId(ship); if (id <= 0) continue;
            AABB box = VsPhysics.worldBounds(ship);
            if (box == null) continue;
            if (!box.contains(from) && box.clip(from, best.point()).isEmpty()) continue;
            Vec3 a = VsPhysics.pointToLocal(ship, from, false), b = VsPhysics.pointToLocal(ship, best.point(), false);
            AABB localBox = VsPhysics.localBounds(ship);
            if (a == null || b == null || localBox == null) {
                Vec3 entry = box.contains(from) ? from : box.clip(from, best.point()).orElse(from);
                best = nearer(from, best, new OpticalRayHit(null, entry, OpticalVisibility.UNKNOWN, "ship_geometry_pending")); continue;
            }
            Vec3 entry = localBox.contains(a) ? a : localBox.clip(a, b).orElse(null);
            Vec3 exit = localBox.contains(b) ? b : localBox.clip(b, a).orElse(null);
            if (entry == null || exit == null) continue;
            Vec3 inward = exit.subtract(entry).normalize().scale(1e-5);
            Level shipLevel = VsPhysics.shipLevel(level, ship);
            BlockPos ignoreMount = null;
            if (id == skipShip && localBox.contains(a)) {
                // Only the actual optical installation at the starting point may be ignored.
                // A rack origin inside another hull block remains masked, like any other ray.
                BlockPos start = BlockPos.containing(a);
                BlockState mount = new OpticalBlockView(shipLevel, false).state(start);
                if (mount != null && mount.getBlock() instanceof com.yourname.radaraddon.block.LaserTargetingPodBlock) ignoreMount = start;
            }
            boolean own = flight && com.yourname.radaraddon.radar.OwnAirframe.isOwn(level,skipShip,id);
            OpticalRayHit candidate = blocks(shipLevel, entry.add(inward), exit.subtract(inward), band, id, ship, level, glass, ignoreMount, own ? a : null);
            OpticalVisibility surface = OpticalVisibilityRules.surface(id, own ? id : skipShip, candidate.target() != null, candidate.visibility());
            if (surface != candidate.visibility()) candidate = new OpticalRayHit(null, candidate.point(), surface, "own_platform");
            if (candidate.target() != null || candidate.visibility() != OpticalVisibility.CLEAR) best = nearer(from, best, candidate);
        }
        for (Entity e : OpticalEntityCandidates.along(level, from, best.point())) {
            if (e.getBoundingBox().contains(from) || flight && EoFlightPlatform.nearTurret(level,skipShip,e,from)) continue;
            Vec3 hit = e.getBoundingBox().clip(from, best.point()).orElse(null);
            if (hit == null) continue;
            var record = MunitionRuntime.live(e);
            OpticalTargetRef target = record == null
                    ? OpticalTargetRef.entity(level.dimension().location(), e.getUUID(), hit.subtract(e.position()))
                    : OpticalTargetRef.munition(level.dimension().location(), record.id, hit.subtract(e.position()));
            best = nearer(from, best, new OpticalRayHit(target, hit, OpticalVisibility.CLEAR, "surface"));
        }
        MunitionRuntime runtime = MunitionRuntime.find(level);
        if (runtime != null) for (var snap : ActiveMissileIndex.query(level, from.lerp(best.point(), .5), from.distanceTo(best.point()) * .5 + 2)) {
            var handle = runtime.handle(snap.id()); if (handle == null) continue;
            Entity e = runtime.resolve(snap.id()); if (e == null || e.getBoundingBox().contains(from)) continue;
            Vec3 hit = e.getBoundingBox().clip(from, best.point()).orElse(null); if (hit == null) continue;
            best = nearer(from, best, new OpticalRayHit(OpticalTargetRef.munition(level.dimension().location(), snap.id(), hit.subtract(handle.position())), hit, OpticalVisibility.CLEAR, "surface"));
        }
        double transmission = 1, distanceSq = from.distanceToSqr(best.point());
        for (OpticalGlassHit pane : glass) if (from.distanceToSqr(pane.point()) < distanceSq) transmission *= .94;
        return new OpticalRayHit(best.target(), best.point(), best.visibility(), best.reason(), transmission);
    }
    private static OpticalRayHit nearer(Vec3 from, OpticalRayHit a, OpticalRayHit b) {
        return from.distanceToSqr(b.point()) < from.distanceToSqr(a.point()) - 1e-10 ? b : a;
    }
    private static OpticalRayHit blocks(Level level, Vec3 from, Vec3 to, OpticalChannel band, long shipId, Object ship, ServerLevel world,
                                        java.util.List<OpticalGlassHit> glassHits, BlockPos ignoreMount, Vec3 localEye) {
        OpticalBlockView view = new OpticalBlockView(level, ship == null);
        return BlockGetter.traverseBlocks(from, to, view, (scene, pos) -> {
            if (ignoreMount != null && ignoreMount.equals(pos)) return null;
            scene.incomplete = false; BlockState state = scene.state(pos);
            if (state == null) {
                Vec3 at = new AABB(pos).contains(from) ? from : new AABB(pos).clip(from, to).orElse(from);
                // Unloaded shipyard chunk: the hull is still there (VS keeps its transform); treat the cell as hull.
                if (ship != null) return rayHit(world, shipId, ship, at, inside(pos, at, from, to), OpticalVisibility.CLEAR, "hull_bounds");
                // Unloaded, unsaved terrain: generator surface instead of stopping the whole ray here.
                int surface = OpticalTerrainEstimate.surface(world, pos.getX(), pos.getZ());
                if (surface == OpticalTerrainEstimate.NONE) return rayHit(world, shipId, ship, at, null, OpticalVisibility.UNKNOWN, "terrain_pending");
                if (pos.getY() >= surface) return null;
                return rayHit(world, shipId, ship, at, inside(pos, at, from, to), OpticalVisibility.CLEAR, "surface_estimate");
            }
            if (state.isAir()) return null;
            // Only the pilot's own near-field mount cells, never arbitrary plating or adjacent vehicles.
            if (localEye != null && OpticalVisibilityRules.ignoreMount(true,
                    EoFlightPlatform.attachedHardware(state),pos.distToCenterSqr(localEye))) return null;
            boolean glass = state.getBlock() instanceof AbstractGlassBlock || state.getBlock() instanceof StainedGlassPaneBlock || state.is(Blocks.GLASS_PANE);
            net.minecraft.world.phys.shapes.VoxelShape shape;
            try { shape = state.getShape(scene, pos, CollisionContext.empty()); }
            catch (RuntimeException unavailable) {
                return rayHit(world, shipId, ship, new AABB(pos).clip(from, to).orElse(from), null, OpticalVisibility.UNKNOWN, "shape_unavailable");
            }
            if (scene.incomplete) return rayHit(world, shipId, ship, new AABB(pos).clip(from, to).orElse(from), null, OpticalVisibility.UNKNOWN, "shape_pending");
            BlockHitResult hit = shape.clip(from, to, pos);
            if (glass && band != OpticalChannel.THERMAL) {
                if (hit != null) {
                    Vec3 p = ship == null ? hit.getLocation() : VsPhysics.pointToWorld(ship, hit.getLocation(), false);
                    if (p != null) glassHits.add(new OpticalGlassHit(p));
                }
                hit = null;
            }
            if (!state.getFluidState().isEmpty()) {
                BlockHitResult fluid = state.getFluidState().getShape(scene, pos).clip(from, to, pos);
                if (scene.incomplete) return rayHit(world, shipId, ship, new AABB(pos).clip(from, to).orElse(from), null, OpticalVisibility.UNKNOWN, "shape_pending");
                if (fluid != null && (hit == null || from.distanceToSqr(fluid.getLocation()) < from.distanceToSqr(hit.getLocation()))) hit = fluid;
            }
            if (hit == null) return null;
            return rayHit(world, shipId, ship, hit.getLocation(), inside(pos, hit.getLocation(), from, to), OpticalVisibility.CLEAR, "surface");
        }, scene -> rayHit(world, shipId, ship, to, null, OpticalVisibility.CLEAR, "no_surface"));
    }
    /** Anchor just past the hit point, kept inside the hit block even at a precision-sensitive outer face. */
    private static Vec3 inside(BlockPos pos, Vec3 hit, Vec3 from, Vec3 to) {
        Vec3 anchor = hit.add(to.subtract(from).normalize().scale(.002));
        return new Vec3(Math.max(pos.getX()+1e-6,Math.min(pos.getX()+.999999,anchor.x)),
                Math.max(pos.getY()+1e-6,Math.min(pos.getY()+.999999,anchor.y)),
                Math.max(pos.getZ()+1e-6,Math.min(pos.getZ()+.999999,anchor.z)));
    }
    private static OpticalRayHit rayHit(ServerLevel world, long shipId, Object ship, Vec3 point, Vec3 anchor, OpticalVisibility status, String reason) {
        Vec3 actual = ship == null ? point : VsPhysics.pointToWorld(ship, point, false);
        if (actual == null) return new OpticalRayHit(null, Vec3.ZERO, OpticalVisibility.UNKNOWN, "ship_transform_pending");
        OpticalTargetRef target = anchor == null ? null : ship == null ? OpticalTargetRef.world(world.dimension().location(), anchor)
                : OpticalTargetRef.ship(world.dimension().location(), shipId, anchor);
        return new OpticalRayHit(target, actual, status, reason);
    }
}
