package com.yourname.radaraddon.eo;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.cannon.ContraptionRackAccess;
import com.yourname.radaraddon.guidance.AgmFamily;
import com.yourname.radaraddon.guidance.GuidanceContract;
import com.yourname.radaraddon.guidance.LaserSpotGuidance;
import com.yourname.radaraddon.munition.runtime.MunitionRuntime;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Main-thread EO launch boundary. Radar never supplies or replaces this contract. */
public final class OpticalWeaponService {
    public static final String NBT_CONTEXT = "radaraddon_eo_weapon_v1";
    public static final String NBT_PRESET = "radaraddon_eo_preset_v1";
    private static final ThreadLocal<OpticalLaunchScope> LAUNCH = new ThreadLocal<>();
    private static final Map<Entity, OpticalFlightState> FLIGHTS = new WeakHashMap<>();
    private OpticalWeaponService() {}

    private static BlockEntity rackEntity(ServerLevel level,BlockPos rack) {
        var crew=com.yourname.radaraddon.crew.CrewOpticalStations.get(level,rack);
        if(crew!=null) return crew.mount().block();
        BlockEntity carried=EoWingmanStations.rackEntity(level,rack);
        if (carried != null) return carried;
        BlockEntity world = level.isLoaded(rack) ? level.getExistingBlockEntity(rack) : null;
        return world != null ? world : ContraptionRackAccess.lmurEntity(level, rack);
    }
    private static CompoundTag rackData(ServerLevel level,BlockPos rack) {
        var crew=com.yourname.radaraddon.crew.CrewOpticalStations.get(level,rack);
        if(crew!=null) return crew.rackData();
        CompoundTag carried=EoWingmanStations.rackData(level,rack);
        if(carried!=null)return carried;
        if(!level.isLoaded(rack))return null;
        BlockEntity be=level.getExistingBlockEntity(rack);
        if (be == null) be = ContraptionRackAccess.lmurEntity(level, rack);
        return be==null?null:be.getPersistentData();
    }
    public static Vec3 rackOrigin(ServerLevel level,BlockPos rack) {
        var crew=com.yourname.radaraddon.crew.CrewOpticalStations.get(level,rack);
        if(crew!=null) return crew.eoOrigin();
        Vec3 carried=EoWingmanStations.rackOrigin(level,rack);
        if (carried == null) carried = ContraptionRackAccess.lmurOptics(level, rack, false);
        return carried!=null?carried:com.yourname.radaraddon.bread.procedures.RackVsLaunch.opticalOrigin(level,rack);
    }
    public static Vec3 rackDirection(ServerLevel level,BlockPos rack) {
        var crew=com.yourname.radaraddon.crew.CrewOpticalStations.get(level,rack);
        if(crew!=null) { var frame=crew.mount().opticalFrame();return frame==null?null:frame.forward(); }
        Vec3 carried=EoWingmanStations.rackDirection(level,rack);
        if (carried == null) carried = ContraptionRackAccess.lmurOptics(level, rack, true);
        return carried!=null?carried:com.yourname.radaraddon.bread.procedures.RackVsLaunch.seekerBoresight(level,rack.getX(),rack.getY(),rack.getZ());
    }

    public static WeaponSeekerMode mode(ServerLevel level, BlockPos rack) {
        return mode(level, rack, null);
    }
    static boolean lmurRack(ServerLevel level, BlockPos rack) {
        var crew = com.yourname.radaraddon.crew.CrewOpticalStations.get(level, rack);
        var state = crew == null ? EoWingmanStations.rackState(level, rack) : crew.mount().state();
        if (state == null) state = ContraptionRackAccess.lmurState(level, rack);
        return LaserPodRackScan.isLmurKind(LaserPodRackScan.kindOf(state == null ? level.getBlockState(rack) : state));
    }

    /** A station supplies live illumination. Other callers only read the saved preset. */
    static WeaponSeekerMode mode(ServerLevel level, BlockPos rack, Boolean liveLaser) {
        if (level == null || rack == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level))
            return WeaponSeekerMode.VISIBLE;
        BlockEntity be = rackEntity(level,rack);
        CompoundTag data = rackData(level,rack);
        var crew=com.yourname.radaraddon.crew.CrewOpticalStations.get(level,rack);
        var carriedState=crew==null?EoWingmanStations.rackState(level,rack):crew.mount().state();
        if (carriedState == null) carriedState = ContraptionRackAccess.lmurState(level, rack);
        var slot = LaserPodRackScan.classify(level, carriedState==null?level.getBlockState(rack):carriedState, rack, be);
        if (liveLaser != null && slot != null && LaserPodRackScan.isDualModeBombKind(slot.kind()))
            return liveLaser ? WeaponSeekerMode.LASER : WeaponSeekerMode.GPS;
        // Mixed laser racks are palette-only blocks. Physical capability must not depend on a BE.
        if (data != null && data.contains(NBT_PRESET)) {
            WeaponSeekerMode preset=WeaponSeekerMode.parse(data.getCompound(NBT_PRESET).getString("mode"));
            if (slot != null && LaserPodRackScan.supportsOpticalMode(slot.kind(), preset)) return preset;
        }
        if (data != null && (data.getBoolean("坐标模式") || data.getBoolean("radaraddon_gps_only"))
                && slot != null && LaserPodRackScan.supportsOpticalMode(slot.kind(), WeaponSeekerMode.GPS)) return WeaponSeekerMode.GPS;
        if (slot != null) {
            if (LaserPodRackScan.isLmurKind(slot.kind()) || slot.kind()==LaserPodRackScan.KIND_KH38MT) return WeaponSeekerMode.INFRARED;
            if (LaserPodRackScan.isLaserSeekerKind(slot.kind())) return WeaponSeekerMode.LASER;
            if (LaserPodRackScan.isDualModeBombKind(slot.kind())) return WeaponSeekerMode.GPS;
            if (LaserPodRackScan.isOpticalMitlKind(slot.kind())) return WeaponSeekerMode.TV;
        }
        return WeaponSeekerMode.VISIBLE;
    }
    public static void configure(ServerLevel level, BlockPos rack, WeaponSeekerMode mode) {
        if (level == null || rack == null || mode == null) return;
        prepare(level, rack, new WeaponLaunchContext(null, null, mode, null, null, Vec3.ZERO, 0, null, OpticalTuning.DEFAULT_LASER_CODE, 1));
    }
    /** Explicit persisted coordinate mission; no current sensor lock is needed for GPS. */
    public static Vec3 savedGpsAim(ServerLevel level, BlockPos rack) {
        if (level == null || rack == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return null;
        CompoundTag data=rackData(level,rack);
        if (data == null || mode(level, rack, false) != WeaponSeekerMode.GPS) return null;
        var crew=com.yourname.radaraddon.crew.CrewOpticalStations.get(level,rack);
        if(crew!=null)return crew.savedGpsAim();
        // Clearing the rack program leaves all three coordinates present and set to zero.
        if (data.contains("坐标模式") && !data.getBoolean("坐标模式") && !data.getBoolean("radaraddon_gps_only")) return null;
        return coordinates(data);
    }
    private static Vec3 coordinates(CompoundTag n) {
        String x="target_x", y="target_y", z="target_z";
        if (!n.contains(x) || !n.contains(y) || !n.contains(z)) { x="x_target"; y="y_target"; z="z_target"; }
        if (!n.contains(x) || !n.contains(y) || !n.contains(z)) return null;
        Vec3 point=new Vec3(n.getDouble(x),n.getDouble(y),n.getDouble(z));
        return Double.isFinite(point.x)&&Double.isFinite(point.y)&&Double.isFinite(point.z)?point:null;
    }
    /**
     * Before consuming a rack. Visible/IR/laser/TV launches require a validated active launch transaction (pod or
     * AI optical request). Outside one only an explicit stored GPS mission may fire: a TV round from redstone/FCR has
     * no operator to fly it and no target, so it is refused instead of flying straight (EO-R1).
     */
    public static boolean canLaunchAgm(ServerLevel level, BlockPos rack) {
        OpticalLaunchScope scope=LAUNCH.get();
        if(scope!=null&&scope.level==level&&scope.rack.equals(rack)&&validContext(level,scope.context))return true;
        return savedGpsAim(level,rack)!=null;
    }

    /** No GPS, redstone or implicit nearby lock. The operator and rack must both match this launch. */
    public static boolean canLaunchLmur(ServerLevel level, BlockPos rack) {
        OpticalLaunchScope scope = LAUNCH.get();
        if (scope == null || scope.level != level || !scope.rack.equals(rack) || scope.spawned != null) return false;
        WeaponLaunchContext c = scope.context;
        if (c.operator() == null || !validContext(level, c)) return false;
        return c.mode() == WeaponSeekerMode.INFRARED && c.target() != null && !c.podCue()
                || c.mode() == WeaponSeekerMode.TV && (c.target() == null || c.podCue());
    }

    /** Fixed imaging-IR ammunition cannot fall back to stored coordinates, TV or radar. */
    public static boolean canLaunchInfrared(ServerLevel level, BlockPos rack) {
        OpticalLaunchScope scope=LAUNCH.get();
        return scope!=null && scope.level==level && scope.rack.equals(rack)
                && scope.context.mode()==WeaponSeekerMode.INFRARED && validContext(level,scope.context);
    }

    /** Stores configuration intent only. A saved rack never stores a valid target lock. */
    public static void prepare(ServerLevel level, BlockPos rack, WeaponLaunchContext context) {
        if (rack==null || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || context == null) return;
        BlockEntity be = rackEntity(level,rack);
        CompoundTag data=rackData(level,rack);if(data==null)return;
        CompoundTag preset = new CompoundTag();
        preset.putString("mode", context.mode().name()); preset.putInt("code", context.laserCode());
        preset.putInt("config", context.configVersion());
        data.put(NBT_PRESET, preset); if(be!=null&&be.getLevel()==level)be.setChanged();
        var crew=com.yourname.radaraddon.crew.CrewOpticalStations.get(level,rack);if(crew!=null)crew.mount().changed();
    }
    /** The native exact-rack optical contract is authoritative over an older saved GPS program. */
    public static boolean launching(ServerLevel level,BlockPos rack) {
        var scope=LAUNCH.get();return scope!=null && scope.level==level && scope.rack.equals(rack) && validContext(level,scope.context);
    }
    /** Called on the actual APU-6 projectile, after rack stamping but before admission/Join. */
    public static boolean bindVikhr(ServerLevel level, BlockPos rack, Entity e) {
        WeaponLaunchContext c = flightContext(e);
        OpticalLaserSpot spot = null;
        if (owns(e)) {
            // A selected source (including an explicitly selected cooperating pod) is never substituted.
            if (c == null || c.mode() != WeaponSeekerMode.LASER || c.laserSourceId() == null) return false;
            spot = OpticalLaserSources.get(level, c.laserSourceId(), c.laserCode());
            if (spot == null) return false;
        } else {
            if (LAUNCH.get() != null) return false;
            long ship = e.getPersistentData().getLong(com.yourname.radaraddon.BreadMissileVsSafety.NBT_LAUNCH_SHIP);
            if (ship == 0) return true;
            // A direct rack release has no selected station. Only one live on-board source is unambiguous.
            for (var live : OpticalLaserSources.liveStations(level)) {
                if (live.ownerShip() != ship) continue;
                if (spot != null) return false;
                spot = live;
            }
            if (spot == null) return true;
            bind(e, new WeaponLaunchContext(spot.operator(), rack, WeaponSeekerMode.LASER, spot.target(),
                    spot.point(), Vec3.ZERO, spot.tick(), spot.sourceId(), spot.code(), 1).withPodCue());
        }
        rememberSource(e, spot);
        return true;
    }
    // Mirror the selected channel for legacy consumers. EO remains the sole steering owner.
    private static void rememberSource(Entity e, OpticalLaserSpot spot) {
        CompoundTag n = e.getPersistentData();
        n.putUUID(LaserSpotGuidance.NBT_SPOT, spot.sourceId());
        n.putInt(LaserSpotGuidance.NBT_LASER_CODE, spot.code());
        n.putInt(LaserSpotGuidance.NBT_LASER_GROUP, spot.group());
        n.putBoolean(LaserSpotGuidance.NBT_FROM_POD, true);
    }

    /** A native launcher may serialize then restore within this request. Match its UUID and immutable contract. */
    public static void committedSpawn(ServerLevel level,BlockPos rack,Entity entity) {
        var scope=LAUNCH.get();
        if(scope==null || scope.level!=level || !scope.rack.equals(rack) || scope.spawned==null || entity==null || entity.level()!=level
            || !scope.spawned.getUUID().equals(entity.getUUID()) || !scope.context.equals(flightContext(entity)))return;
        if(level.getEntity(entity.getUUID())==entity || MunitionRuntime.live(entity)!=null)scope.spawned=entity;
    }
    public static Entity fire(ServerLevel level, BlockPos rack, WeaponLaunchContext context) {
        return fireUsing(level, rack, context, () -> LaserPodRackScan.fire(level, rack));
    }
    /** Supports assembled mounts without introducing a second launch/nearby-search path. */
    public static Entity fireUsing(ServerLevel level, BlockPos rack, WeaponLaunchContext context, BooleanSupplier launcher) {
        if (level == null || rack == null || context == null || launcher == null || LAUNCH.get() != null
                || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || !validContext(level, context)
                || !canAcquire(level, rack, context)) return null;
        OpticalLaunchScope scope = new OpticalLaunchScope(level, rack, context);
        LAUNCH.set(scope);
        try {
            if (!launcher.getAsBoolean()) return null;
            Entity e = scope.spawned;
            if(e==null || level.getEntity(e.getUUID())!=e && MunitionRuntime.live(e)==null)return null;
            OpticalFlightNotifications.launched(level,e,context);
            return e;
        } finally { LAUNCH.remove(); }
    }
    /** JDAM-1 and dual-mode bombs share a channel. A GPS release has no confirmed laser return yet. */
    public static void rememberBombLaser(Entity fired, byte kind, WeaponLaunchContext c, int group) {
        if (c.laserSourceId() == null || (kind != 3 && !LaserPodRackScan.isDualModeBombKind(kind))) return;
        OpticalFlightState state = state(fired);
        if (state != null) state.laserBomb = true;
        CompoundTag n = fired.getPersistentData();
        n.putInt(LaserSpotGuidance.NBT_LASER_CODE, c.laserCode());
        n.putInt(LaserSpotGuidance.NBT_LASER_GROUP, group);
        if (c.mode() == WeaponSeekerMode.LASER) {
            n.putUUID(LaserSpotGuidance.NBT_SPOT, c.laserSourceId());
            n.putBoolean(LaserSpotGuidance.NBT_FROM_POD, true);
        }
    }
    private static boolean validContext(ServerLevel level, WeaponLaunchContext c) {
        if (c.target() != null && !level.dimension().location().equals(c.target().dimension())) return false;
        if (c.mode() == WeaponSeekerMode.TV && c.target() == null) return true;
        if (c.mode() == WeaponSeekerMode.GPS) return c.aim() != null;
        if (c.mode() == WeaponSeekerMode.LASER)
            return c.laserSourceId() != null && OpticalLaserSources.get(level, c.laserSourceId(), c.laserCode()) != null;
        return c.aim() != null && c.target() != null && c.observedTick() <= level.getGameTime()
                && level.getGameTime() - c.observedTick() <= 5;
    }
    public static boolean canAcquire(ServerLevel level, BlockPos rack, WeaponLaunchContext c) {
        if (c == null || level == null || rack == null) return false;
        if (c.mode() == WeaponSeekerMode.GPS || c.mode() == WeaponSeekerMode.LASER) return true;
        if (c.mode() == WeaponSeekerMode.TV && c.target() == null) return true;
        if (c.target() == null) return false;
        // A server-frozen pod observation authorizes launch-and-capture, not a fabricated seeker lock.
        if (c.podCue()) return validContext(level, c);
        Vec3 origin = rackOrigin(level,rack);
        Vec3 axis = rackDirection(level,rack);
        if(origin==null || axis==null) return false;
        long skip = EoWingmanStations.rackState(level,rack)!=null?0L
                :com.yourname.radaraddon.vs2.VsPhysics.shipId(com.yourname.radaraddon.vs2.VsPhysics.shipAt(level, rack));
        // A confirmed rail observation already paid for a sight test. Recheck boresight, not a second ray
        // from the same aircraft on the release tick. Unconfirmed requests still need a fresh clear ray.
        if (c.mode() == WeaponSeekerMode.INFRARED && validContext(level, c) && lmurRack(level, rack)
                && EoStations.confirmedRail(level, rack, c)) {
            Vec3 line = c.aim().subtract(origin);
            return line.lengthSqr() > 1.0e-8 && axis.normalize().dot(line.normalize())
                    >= Math.cos(Math.toRadians(OpticalTuning.RACK_FIELD_DEGREES));
        }
        var observation = OpticalVisibilityService.observe(level, origin, c.target(), c.mode().channel(), skip);
        if (observation == null || observation.position() == null || !observation.visibility().clear() || observation.quality() <= 0) return false;
        Vec3 line = observation.position().subtract(origin);
        return line.lengthSqr() < 1.0e-8 || axis.normalize().dot(line.normalize()) >= Math.cos(Math.toRadians(OpticalTuning.FLIGHT_CONE_DEGREES));
    }
    /** For AI nose launchers: validate their already acquired optical contract at the actual launch point. */
    public static boolean bindObservedAgm(Entity e, WeaponLaunchContext context) {
        if(e==null||!(e.level() instanceof ServerLevel level)||context==null||context.mode()!=WeaponSeekerMode.VISIBLE
                && !(context.mode()==WeaponSeekerMode.LASER && e.getPersistentData().getBoolean("heli_laser"))
                ||!validContext(level,context))return false;
        long skip=e.getPersistentData().getLong(com.yourname.radaraddon.BreadMissileVsSafety.NBT_LAUNCH_SHIP);
        OpticalObservation observation=OpticalVisibilityService.observe(level,e.position(),context.target(),context.mode()==WeaponSeekerMode.LASER?OpticalChannel.LASER:OpticalChannel.TV,skip);
        if(observation==null||observation.position()==null||!observation.visibility().clear()||observation.quality()<.1)return false;
        Vec3 delta=observation.position().subtract(e.position());
        if(delta.lengthSqr()>1e-10&&e.getLookAngle().normalize().dot(delta.normalize())<Math.cos(Math.toRadians(OpticalTuning.FLIGHT_CONE_DEGREES)))return false;
        bind(e,context);return true;
    }

    /** Called after launch velocity stamping, before addFreshEntity and its Join listeners. */
    public static void bindBeforeSpawn(Entity e, BlockPos rack) {
        if (e == null || !(e.level() instanceof ServerLevel level) || rack == null || owns(e)) return;
        OpticalLaunchScope scope = LAUNCH.get();
        if (scope == null || scope.level != level || !scope.rack.equals(rack) || scope.spawned != null) return;
        bind(e, scope.context);
        if (scope.context.mode() == WeaponSeekerMode.LASER) {
            OpticalLaserSpot spot = OpticalLaserSources.get(level, scope.context.laserSourceId(), scope.context.laserCode());
            if (spot != null && spot.station()) rememberSource(e, spot);
        }
        com.yourname.radaraddon.crew.CrewOpticalStations.mark(level,rack,e);scope.spawned = e;
    }
    /** Returns false before spawn when a fresh imaging weapon has no independently acquired target. */
    public static boolean defaultAgmBeforeSpawn(Entity e, BlockPos rack) {
        if (e == null || !(e.level() instanceof ServerLevel level)) return false;
        if (AgmFamily.role(e) == AgmFamily.NONE) return true;
        if (owns(e)) { WeaponLaunchContext context=flightContext(e); return context!=null&&validContext(level,context); }
        CompoundTag n = e.getPersistentData();
        // Old airborne saves never call this fresh-spawn gate. Explicit coordinates remain fixed missions.
        Vec3 gps=(n.getBoolean("radaraddon_gps_only") || n.getBoolean("坐标模式")) ? coordinates(n) : null;
        if(gps==null && rack!=null)gps=savedGpsAim(level,rack);
        WeaponSeekerMode mode = gps==null?WeaponSeekerMode.VISIBLE:WeaponSeekerMode.GPS;
        int code = OpticalTuning.DEFAULT_LASER_CODE, config = 1;
        if (rack != null) {
            CompoundTag data=rackData(level,rack);
            if (data != null && data.contains(NBT_PRESET)) {
                CompoundTag p = data.getCompound(NBT_PRESET);
                if(gps==null)mode = WeaponSeekerMode.parse(p.getString("mode"));
                code = p.getInt("code"); config = Math.max(1, p.getInt("config"));
            }
        }
        // Only an explicit coordinate mission flies without a launch transaction (no targetless TV/visible rounds).
        if(gps==null)return false;
        bind(e, new WeaponLaunchContext(null, rack, mode, gps==null?null:OpticalTargetRef.world(level.dimension().location(),gps),
                gps, Vec3.ZERO, level.getGameTime(), null, code, config));
        return true;
    }
    private static void bind(Entity e, WeaponLaunchContext context) {
        CompoundTag n = e.getPersistentData();
        n.put(NBT_CONTEXT, context.save());
        n.remove(GuidanceContract.NBT_CONTRACT); n.remove(GuidanceContract.NBT_OWNS);
        n.remove("target_ship"); n.remove("ai_target_ship"); n.remove("radaraddon_guided");
        n.remove("radaraddon_track_id"); n.remove("radaraddon_gps_only");
        n.putBoolean("坐标模式", false); n.putBoolean("锁定模式", false);
        n.remove(LaserSpotGuidance.NBT_FROM_POD); n.remove(LaserSpotGuidance.NBT_SPOT);
        FLIGHTS.put(e, new OpticalFlightState(context));
    }
    /** The tag, including corrupt/unsupported versions, reserves ownership; fail inertial, never radar. */
    public static boolean owns(Entity e) { return e != null && e.getPersistentData().contains(NBT_CONTEXT); }
    public static WeaponLaunchContext flightContext(Entity e) {
        OpticalFlightState state = state(e); return state == null ? null : state.context;
    }
    static OpticalFlightState state(Entity e) {
        if (!owns(e)) return null;
        OpticalFlightState state = FLIGHTS.get(e);
        if (state == null) {
            WeaponLaunchContext c = WeaponLaunchContext.load(e.getPersistentData().getCompound(NBT_CONTEXT));
            if (c != null) {
                state = new OpticalFlightState(c);
                state.laserBomb = e.getPersistentData().contains(LaserSpotGuidance.NBT_LASER_GROUP)
                        && (c.mode() == WeaponSeekerMode.GPS || LaserSpotGuidance.isBomb(e));
                if (e instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity) {
                    restoreLmurMemory(e, state);
                } else if (c.mode() != WeaponSeekerMode.GPS) {
                    // Other seekers require a fresh observation after a reload.
                    state.point = null;
                    state.observedTick = Long.MIN_VALUE;
                }
                FLIGHTS.put(e, state);
            }
        }
        return state;
    }

    /** Preserve only the last measured sample. Reloading never resets its age or refreshes a cue. */
    static void rememberLmurSample(Entity e, OpticalFlightState s) {
        CompoundTag data = e.getPersistentData();
        data.remove("lmur_lock_released");
        CompoundTag m = data.getCompound("lmur_sample");
        if (!data.contains("lmur_sample")) data.put("lmur_sample", m);
        m.putLong("tick", s.observedTick);
        m.putDouble("x", s.point.x); m.putDouble("y", s.point.y); m.putDouble("z", s.point.z);
        m.putDouble("vx", s.velocity.x); m.putDouble("vy", s.velocity.y); m.putDouble("vz", s.velocity.z);
    }

    static boolean frozenLmurCue(OpticalFlightState s) {
        return s.context.mode() == WeaponSeekerMode.TV && s.context.target() == null && s.anchor == null;
    }

    // A coordinate has no sensor to refresh it. Never promote a released track to a coordinate.
    static boolean liveLmurCue(Entity e, OpticalFlightState s) {
        return !s.lost && OpticalTargetRef.finite(s.point) && !e.getPersistentData().getBoolean("lmur_lock_released")
                && s.observedTick <= e.level().getGameTime() && com.yourname.radaraddon.munition.MissileBurnout.engineOn(e);
    }

    private static void restoreLmurMemory(Entity e, OpticalFlightState s) {
        CompoundTag data = e.getPersistentData();
        if (data.getBoolean("lmur_lock_released")) {
            releaseLmurLock(e, s);
            return;
        }
        if (frozenLmurCue(s)) return;
        if (data.contains("lmur_sample") && s.anchor != null) {
            CompoundTag m = data.getCompound("lmur_sample");
            s.point = new Vec3(m.getDouble("x"), m.getDouble("y"), m.getDouble("z"));
            s.velocity = new Vec3(m.getDouble("vx"), m.getDouble("vy"), m.getDouble("vz"));
            s.observedTick = m.getLong("tick");
            s.captured = true;
        }
        if (!OpticalTargetRef.finite(s.point)
                || !OpticalTargetRef.finite(s.velocity) || s.observedTick < s.context.observedTick()
                || OpticalTuning.extrapolationTicks(e.level().getGameTime() - s.observedTick,
                    OpticalTuning.CUE_MEMORY_TICKS) < 0) {
            s.point = null;
            s.velocity = Vec3.ZERO;
            s.captured = false;
            s.lost = true;
        }
    }

    static void releaseLmurLock(Entity e, OpticalFlightState state) {
        e.getPersistentData().remove("lmur_sample");
        state.anchor = null;
        state.point = null;
        state.lost = true;
        state.captured = false;
        e.getPersistentData().putBoolean("lmur_lock_released", true);
    }

    public static boolean hasLmurAim(Entity e) {
        OpticalFlightState s = state(e);
        return s != null && (s.manualDirection != null && e.level().getGameTime() <= s.manualExpires
                || !s.lost && s.point != null && (!frozenLmurCue(s) || liveLmurCue(e, s)));
    }

    public static boolean guide(Entity e) { return OpticalSeekerAdapter.guide(e); }
    /** Network intent only. The next authoritative tick submits this direction to the existing flight owner. */
    public static boolean steerTelevision(Entity e, UUID operator, Vec3 direction) {
        if (e == null || operator == null || direction == null || !(e.level() instanceof ServerLevel level)
                || !Double.isFinite(direction.x) || !Double.isFinite(direction.y) || !Double.isFinite(direction.z)
                || direction.lengthSqr() < 1.0e-12 || !Double.isFinite(direction.lengthSqr())) return false;
        OpticalFlightState state = state(e);
        if (state == null || state.context.mode() != WeaponSeekerMode.TV || !operator.equals(state.context.operator())) return false;
        if (e instanceof com.yourname.radaraddon.bread.entity.Lmur305TvguidedtansheEntity lmur) {
            if (lmur.stalled()) return false;
            // Give up the frozen launch cue permanently on the first accepted TV input.
            if (!state.lost || state.anchor != null) releaseLmurLock(e, state);
        }
        state.manualDirection = direction.normalize(); state.manualExpires = level.getGameTime() + 5;
        return true;
    }
}
