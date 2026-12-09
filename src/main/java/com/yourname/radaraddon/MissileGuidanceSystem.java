package com.yourname.radaraddon;

import com.yourname.radaraddon.guidance.EmitterArmCheck;
import com.yourname.radaraddon.guidance.EmitterWatch;
import com.yourname.radaraddon.guidance.GuidanceContract;
import com.yourname.radaraddon.guidance.GuidanceContractSpec;
import com.yourname.radaraddon.guidance.GuidanceTerminal;
import com.yourname.radaraddon.guidance.MissileSeekerRuntime;
import com.yourname.radaraddon.guidance.ProportionalNav;
import com.yourname.radaraddon.guidance.ProportionalNavCmd;
import com.yourname.radaraddon.guidance.SeekerPhase;
import com.yourname.radaraddon.guidance.SharedTargetPredict;
import com.yourname.radaraddon.guidance.SharedTargetPredictSnap;
import com.yourname.radaraddon.guidance.TrackFile;
import com.yourname.radaraddon.guidance.TrackFileSource;
import com.yourname.radaraddon.guidance.WeaponAssignment;
import com.yourname.radaraddon.guidance.WeaponLockHit;
import com.yourname.radaraddon.guidance.RadarGuidanceLink;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.guidance.aam.AamProfile;
import com.yourname.radaraddon.guidance.aam.AamSalvoCoordinator;
import com.yourname.radaraddon.guidance.aam.AamSeekerLogic;
import com.yourname.radaraddon.guidance.aam.AamSeekerOutcome;
import com.yourname.radaraddon.guidance.aam.AamSeekerPhaseContext;
import com.yourname.radaraddon.guidance.aam.SeekerTrackError;
import com.yourname.radaraddon.guidance.AgmSeaSkim;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.bread.procedures.Nuke_dynamite_explodeProcedure;
import com.yourname.radaraddon.magazine.MagazineBreadNuke;
import com.yourname.radaraddon.munitions.TaovNukeStrike;
import com.yourname.radaraddon.munitions.WeaponSpectacle;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.ShipAimContact;
import com.yourname.radaraddon.vs2.ShipAimSelector;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Method;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 面包军火库导弹的 VS2 船目标叠加制导。
 * <p>架构：{@link TrackFile} 航迹 → {@link GuidanceContract} 合同 →
 * {@link MissileSeekerRuntime} 状态机（Boost/Mid/Terminal/Lost）→ 本类角速度/近炸。
 * 优化：Mid 分频、同 track 共享预测、ARM {@link EmitterWatch} 抽样、末制导预算。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class MissileGuidanceSystem {

    /** 末段切纯追踪的距离（格）；略收紧，让 PN/APN 提前量多飞一段 */
    private static final double TERMINAL_PURSUIT_RANGE = 14.0;
    /** 拦截提前上限（秒）；速度单位统一为块/秒 */
    private static final double LEAD_MAX_SECONDS = 8.0;
    /** 到船体表面的近炸距离 */
    private static final double PROXIMITY_FUSE = 4.0;
    private static final double STUCK_SURFACE_RANGE = 14.0;
    private static final double STUCK_SPEED = 0.45;
    private static final float FALLBACK_EXPLODE_POWER = 28.0F;
    private static final double VEL_SMOOTH_ALPHA = 0.35;

    private static final int ARM_LOST_KEEP_TICKS = 200;

    private static final Set<UUID> TRACKED_MISSILES = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, MissileTrackSnap> TRACK_DATA = new ConcurrentHashMap<>();
    private static final Map<UUID, Vec3> SMOOTH_TARGET_VEL = new ConcurrentHashMap<>();
    /** APN：上一拍目标速度（块/秒） */
    private static final Map<UUID, Vec3> PREV_TARGET_VEL_MPS = new ConcurrentHashMap<>();
    /** Join 后首几 tick 叠本舰速度（等 shoot() 写完初速）；value = 维度 */
    private static final Map<UUID, ResourceKey<Level>> PENDING_INERTIA = new ConcurrentHashMap<>();
    private static final Map<String, Method> EXPLODE_PROC_CACHE = new ConcurrentHashMap<>();
    private static final String BREAD_PROC = "com.yourname.radaraddon.bread.procedures.";

    /** 避免热替换 jar / 延迟加载嵌套类时出现 NoClassDefFoundError */
    static {
        // noinspection ResultOfMethodCallIgnored
        MissileTrackSnap.class.getName();
        MissileFlightProfile.class.getName();
        GuidanceContractSpec.class.getName();
        GuidanceTerminal.class.getName();
        EmitterArmCheck.class.getName();
        SharedTargetPredictSnap.class.getName();
        ProportionalNavCmd.class.getName();
        AamSeekerOutcome.class.getName();
        AamSeekerPhaseContext.class.getName();
        WeaponLockHit.class.getName();
        TrackFileSource.class.getName();
    }

    /**
     * GPS 坐标制导：清掉 Join 偷来的锁舰/合同，把舵还给面包 trail。
     */
    public static void releaseToBreadGps(Entity entity) {
        if (entity == null) return;
        var nbt = entity.getPersistentData();
        nbt.remove("target_ship");
        nbt.remove("ai_target_ship");
        nbt.putBoolean(GuidanceContract.NBT_OWNS, false);
        nbt.remove("radaraddon_guided");
        nbt.remove(GuidanceContract.NBT_CONTRACT);
        nbt.remove(TrackFile.NBT_TRACK_ID);
        java.util.UUID id = entity.getUUID();
        TRACKED_MISSILES.remove(id);
        TRACK_DATA.remove(id);
        MissileSeekerRuntime.remove(id);
        SMOOTH_TARGET_VEL.remove(id);
        PREV_TARGET_VEL_MPS.remove(id);
    }

    /**
     * AIR-GND-1：机载空空弹拿到地面/水面目标 → 不进航迹、不写锚点，按无锁发射飞（与"无锁发射"同一结果）。
     * 只删目标键，不 discard、不改坐标。
     */
    private static void dropSurfaceTarget(Entity entity, long shipId, String where) {
        var nbt = entity.getPersistentData();
        nbt.remove("target_ship");
        nbt.remove("ai_target_ship");
        com.yourname.radaraddon.destruction.TerminalDiag.note("aam_air_only",
                "aam-air-only drop surface target=" + shipId + " at=" + where + " cls=" + entity.getClass().getSimpleName());
    }

    /** 由 ServerEvents 在写入 target_ship 后调用，避免与 Join 事件竞态漏注册。 */
    public static void register(Entity entity, long shipId) {
        if (shipId == 0 || entity == null) return;
        // A wing-kit heavy bomb owns a fixed GPS/inertial path, never a moving radar ship lock.
        if (entity instanceof com.yourname.radaraddon.munitions.heavy.HeavyBombEntity h && h.kind().glide()) return;
        if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(entity)) return;
        // AIR-GND-1: an air-launched AAM never takes a ground / surface target (EO lock, WSO GPS, stale cue …).
        boolean surfaceTarget = entity.level() instanceof ServerLevel gateLevel
                && com.yourname.radaraddon.radar.AirTargetCheck.rejects(gateLevel, entity, shipId);
        // 纯红外：发射捕获只当导引头初始指向，不进雷达航迹（IR-R1）
        if (com.yourname.radaraddon.guidance.ir.IrSeekerFlight.owns(entity)) {
            BreadMissileVsSafety.rememberLaunchContext(entity);
            queueLaunchInertia(entity); // 冷发射继承载机速度（经验不变量）
            if (surfaceTarget) shipId = 0L; // AIR-GND-1: no ground / surface cue; the seeker searches the air
            com.yourname.radaraddon.guidance.ir.IrSeekerFlight.cue(entity, shipId);
            return;
        }
        if (surfaceTarget) {
            dropSurfaceTarget(entity, shipId, "register");
            return;
        }
        if (BreadMissileVsSafety.rejectsFireControlLock(entity)) return;
        if (entity instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity) {
            entity.getPersistentData().putLong("target_ship", shipId);
            return;
        }
        // 注意：IR_FOX2 仍可自主锥内截获舰（红外寻的）；禁止火控强锁在 FcrWeaponActionPacket / ServerEvents
        BreadMissileVsSafety.rememberLaunchContext(entity);
        queueLaunchInertia(entity);
        if (BreadMissileVsSafety.isSameAsLaunchShip(entity, shipId)) {
            entity.getPersistentData().remove("target_ship");
            return;
        }
        if (entity.getPersistentData().getLong("target_ship") == shipId
                && TRACK_DATA.containsKey(entity.getUUID())) {
            return;
        }
        entity.getPersistentData().putLong("target_ship", shipId);
        TRACKED_MISSILES.add(entity.getUUID());
        TRACK_DATA.put(entity.getUUID(),
                new MissileTrackSnap(entity.level().dimension(), shipId, entity.getClass().getName().toLowerCase(), 0, 0));
        if (entity.level() instanceof ServerLevel sl) {
            ActiveMissileIndex.put(sl, entity.getUUID(), entity.position());
            ensureContract(sl, entity, shipId);
            com.yourname.radaraddon.guidance.MissileSeekerRuntime.get(entity.getUUID());
            AamKind kind = AamKind.fromEntity(entity);
            if (kind.isAam()) {
                kind.tag(entity);
                AamSalvoCoordinator.assign(sl, entity, shipId);
            }
            if (!AntiRadiationHelper.isArm(entity)
                    && !entity.getPersistentData().getBoolean(
                    com.yourname.radaraddon.guidance.LaserSpotGuidance.NBT_FROM_POD)) {
                Vec3 anchor = RadarGuidanceLink.managed(entity)
                        ? RadarGuidanceLink.position(RadarGuidanceLink.effective(sl, entity, shipId))
                        : ShipAimSelector.resolve(sl, entity, shipId, null);
                if (anchor != null) {
                    var nbt = entity.getPersistentData();
                    nbt.putDouble("target_x", anchor.x);
                    nbt.putDouble("target_y", anchor.y);
                    nbt.putDouble("target_z", anchor.z);
                    nbt.putDouble("x_target", anchor.x);
                    nbt.putDouble("y_target", anchor.y);
                    nbt.putDouble("z_target", anchor.z);
                    nbt.putBoolean("\u5750\u6807\u6A21\u5F0F", true); // 红外弹不会走到这里（IR-R1 已分流）
                }
            }
        }
    }

    /** Runtime's staggered IR observation restores only the seeker path, never legacy trail physics. */
    public static void refreshLogicalSeeker(ServerLevel level,Entity missile) {
        if(!com.yourname.radaraddon.munition.runtime.CloseMissileCommand.owns(missile)
                || !missile.isAlive() || AamDropSafe.isDud(missile) || AamDropSafe.inFreefall(missile)
                || missile.tickCount<8) {
            return;
        }
        if(com.yourname.radaraddon.guidance.ir.IrSeekerFlight.owns(missile)){com.yourname.radaraddon.guidance.ir.IrSeekerFlight.tick(level,missile);return;}
        var logical=com.yourname.radaraddon.munition.runtime.MunitionRuntime.live(missile);
        if(logical==null)return;
        boolean restore=!logical.seekerAttached;
        logical.seekerAttached=true;
        if(TRACK_DATA.containsKey(missile.getUUID()))return;
        long target=missile.getPersistentData().getLong("target_ship");
        if(target==0)target=missile.getPersistentData().getLong("ai_target_ship");
        if(target!=0) { if(restore)register(missile,target); return; }
        AamProfile profile=AamProfile.of(AamKind.fromEntity(missile));
        tryAcquireNearestShip(missile,Math.min(CombatRangeConfig.CLOSE_AAM_LOCK,profile.seekerRange()),
            com.yourname.radaraddon.guidance.aam.IrUncage.liveHalfCone(missile,profile));
    }

    /** 若尚未有合同，用现有 ship 锁补建航迹+合同。 */
    private static void ensureContract(ServerLevel sl, Entity entity, long shipId) {
        RadarGuidanceLink.ensureBound(sl, entity, shipId);
        if (entity.getPersistentData().contains(com.yourname.radaraddon.guidance.GuidanceContract.NBT_CONTRACT)
                && entity.getPersistentData().getLong(com.yourname.radaraddon.guidance.TrackFile.NBT_TRACK_ID) != 0L) {
            return;
        }
        GuidanceMode mode = GuidanceMode.fromString(
                entity.getPersistentData().getString("radaraddon_guidance"));
        BlockPos emitter = null;
        boolean arm = AntiRadiationHelper.isArm(entity);
        if (arm) {
            var nbt = entity.getPersistentData();
            emitter = new BlockPos(
                    nbt.getInt(AntiRadiationHelper.NBT_ARM_X),
                    nbt.getInt(AntiRadiationHelper.NBT_ARM_Y),
                    nbt.getInt(AntiRadiationHelper.NBT_ARM_Z));
        }
        com.yourname.radaraddon.guidance.WeaponAssignment.assign(sl, entity,
                new com.yourname.radaraddon.guidance.WeaponLockHit(
                        shipId, mode, emitter, false,
                        com.yourname.radaraddon.guidance.TrackFileSource.AUTONOMOUS,
                        entity.blockPosition()));
    }

    /** Receiver-bound RF estimates bypass the global ship-truth prediction cache. */
    static SharedTargetPredictSnap resolveTargetPrediction(ServerLevel level, Entity missile, long trackIdFinal, long shipIdFinal) {
        if (RadarGuidanceLink.managed(missile)) return RadarGuidanceLink.prediction(level, missile, shipIdFinal);
        final UUID uuidFinal = missile.getUUID();
        return SharedTargetPredict.getOrCompute(level, trackIdFinal, shipIdFinal, () -> {
                var campaign = com.yourname.radaraddon.campaign.CampaignRuntime.unit(level, shipIdFinal);
                if(campaign != null && campaign.alive()) { // observed intel only, never ground truth
                    Vec3 seen = com.yourname.radaraddon.campaign.CampaignIntel.sharedPos(level, campaign);
                    return seen == null ? null : new SharedTargetPredictSnap(seen,com.yourname.radaraddon.campaign.CampaignIntel.sharedVel(level, campaign),campaign.kind.dx,campaign.kind.dy,campaign.kind.dz,level.getGameTime());
                }
                var opt = VsShipCache.get(level, shipIdFinal);
                if (opt.isPresent()) {
                    VsShipCache.CachedShip ship = opt.get();
                    Vec3 v = smoothTargetVel(uuidFinal, ship.vel());
                    TrackFile.touchKinematics(level, trackIdFinal, ship.predictedPos(level.getGameTime()), v,
                            ship.dx(), ship.dy(), ship.dz());
                    return new SharedTargetPredictSnap(
                            ship.predictedPos(level.getGameTime()), v,
                            ship.dx(), ship.dy(), ship.dz(), level.getGameTime());
                }
                var vt = VirtualTargetRegistry.getPos(level, shipIdFinal);
                if (vt.isPresent()) {
                    return new SharedTargetPredictSnap(
                            vt.get(), Vec3.ZERO, 10, 10, 10, level.getGameTime());
                }
                return null;
            });
    }

    /**
     * 空空弹自主截获：仅红外（FOX-2）可在无火控锁时锥内截获。
     * 半主动/主动（SARH/ARH）禁止调用——惯导只服务于「已锁定过的」目标，不是搜全世界。
     */
    public static boolean tryAcquireNearestShip(Entity missile, double range, double maxConeDeg) {
        if (missile == null || missile.level().isClientSide()) return false;
        AamKind kind = AamKind.fromEntity(missile);
        // 只剩陆基垂发防空用；红外弹由 guidance/ir 导引头自己找热点，不按船号截获（IR-R1/R2）。
        if (kind != AamKind.VLS_SAM) return false;
        if (missile.getPersistentData().getLong("target_ship") != 0L) return true;
        if (!(missile.level() instanceof ServerLevel sl)) return false;

        AamProfile profile = AamProfile.of(kind);
        double useRange = Math.min(range, profile.seekerRange());
        double useCone = Math.min(maxConeDeg, profile.seekerHalfConeDeg());
        if (useRange < 8.0) useRange = profile.seekerRange();
        if (useCone < 2.0) useCone = profile.seekerHalfConeDeg();

        BreadMissileVsSafety.rememberLaunchContext(missile);
        long launch = BreadMissileVsSafety.launchShipId(missile);
        VsShipCache.update(sl);

        Vec3 pos = com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile);
        Vec3 vel = com.yourname.radaraddon.flight.MunitionKinematics.worldDelta(missile);
        // 冷发射/刚点火：视场用挂架光轴，勿用带重力下坠的速度（否则锥朝下打不中水平目标）
        Vec3 bore = AamDropSafe.getLaunchDir(missile);
        Vec3 dir;
        if (bore != null && (AamDropSafe.inFreefall(missile)
                || missile.tickCount <= AamDropSafe.freefallTicks(missile) + 25)) {
            dir = bore;
        } else if (vel.lengthSqr() > 1.0e-8) {
            dir = vel.normalize();
        } else if (bore != null) {
            dir = bore;
        } else {
            return false;
        }

        double bestDist = Double.MAX_VALUE;
        long bestId = 0L;
        for (VsShipCache.CachedShip ship : VsShipCache.query(sl, net.minecraft.core.BlockPos.containing(pos), useRange, Double.NEGATIVE_INFINITY)) {
            if (ship.id() == launch) continue;
            if (BreadMissileVsSafety.isSameAsLaunchShip(missile, ship.id())) continue;
            Vec3 to = ship.pos().subtract(pos);
            double dist = to.length();
            if (dist < 8.0 || dist > useRange) continue;
            double cos = dir.dot(to.scale(1.0 / dist));
            cos = Math.max(-1.0, Math.min(1.0, cos));
            double ang = Math.toDegrees(Math.acos(cos));
            if (ang > useCone) continue;
            if (dist < bestDist) {
                bestDist = dist;
                bestId = ship.id();
            }
        }
        if (bestId == 0L) return false;
        register(missile, bestId);
        return missile.getPersistentData().getLong("target_ship") == bestId;
    }

    public static boolean isRadarGuided(Entity missile) {
        return com.yourname.radaraddon.guidance.GuidanceAuthority.ownsSteering(missile)
                || (missile != null && (missile.getPersistentData().getLong("target_ship") != 0L
                || missile.getPersistentData().getBoolean("radaraddon_guided")));
    }

    /** Join / 威胁登记后排队叠本舰速度（等 shoot 写完初速，LevelTick 再落实） */
    public static void queueLaunchInertia(Entity entity) {
        if(com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(entity))return;
        if (entity == null || entity.level().isClientSide()) return;
        if (!BreadMissileVsSafety.isRadaraddonEntity(entity)) return;
        PENDING_INERTIA.put(entity.getUUID(), entity.level().dimension());
        BreadMissileVsSafety.applyLaunchInertia(entity);
    }

    private static void processPendingInertia(ServerLevel level) {
        if (PENDING_INERTIA.isEmpty()) return;
        Iterator<Map.Entry<UUID, ResourceKey<Level>>> it = PENDING_INERTIA.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ResourceKey<Level>> e = it.next();
            if (!e.getValue().equals(level.dimension())) continue;
            Entity entity = level.getEntity(e.getKey());
            if (entity == null || !entity.isAlive()) {
                it.remove();
                continue;
            }
            BreadMissileVsSafety.rememberLaunchContext(entity);
            BreadMissileVsSafety.applyLaunchInertia(entity);
            if (entity.getPersistentData().getBoolean(BreadMissileVsSafety.NBT_INERTIA) || entity.tickCount > 10) {
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            BreadMissileVsSafety.onClientJoin(event.getEntity());
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Entity entity = event.getEntity();
        if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(entity)) return;
        if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(entity)) return;
        if (!isBreadModMissile(entity)) return;

        BreadMissileVsSafety.rememberLaunchContext(entity);
        queueLaunchInertia(entity);
        // HUD/火控 begin() 窗口内：在 Join 偷锁之前就把锁舰/GPS 写上（激光弹/JDAM 的 rackgo 不会自己 onSpawned）
        if (com.yourname.radaraddon.crew.CrewArmLaunch.admitting(entity)) return;
        com.yourname.radaraddon.airborne.PendingPgBind.onSpawned(entity);
        if (BreadMissileVsSafety.rejectsFireControlLock(entity)) {
            releaseToBreadGps(entity);
            return;
        }
        com.yourname.radaraddon.guidance.LaserSpotGuidance.onSpawned(entity);
        if (entity.getPersistentData().getBoolean(com.yourname.radaraddon.guidance.LaserSpotGuidance.NBT_FROM_POD)) {
            return;
        }

        AamKind aamKind = AamKind.fromEntity(entity);
        // 空空：目标只来自火控 register（SARH/ARH）或红外 trail 自主截获；
        // 禁止从附近玩家 locked_ship / 附近雷达偷锁（否则无锁发射也会进「惯导」）
        String joinCn = entity.getClass().getName().toLowerCase();
        if (joinCn.contains("agm")) {
            // GPS 坐标弹：禁止偷锁。GPS 锁舰：PendingPgBind 已写入 target_ship，这里只入跟踪表
            if (entity.getPersistentData().getBoolean("radaraddon_gps_only")) return;
            long sid = entity.getPersistentData().getLong("target_ship");
            if (sid == 0L) sid = entity.getPersistentData().getLong("ai_target_ship");
            if (sid == 0L) return;
            BreadMissileVsSafety.rejectOwnShipTarget(entity);
            sid = entity.getPersistentData().getLong("target_ship");
            if (sid == 0L) sid = entity.getPersistentData().getLong("ai_target_ship");
            if (sid == 0L) return;
            if (BreadMissileVsSafety.isSameAsLaunchShip(entity, sid)) return;
            TRACKED_MISSILES.add(entity.getUUID());
            TRACK_DATA.put(entity.getUUID(),
                    new MissileTrackSnap(level.dimension(), sid, entity.getClass().getName().toLowerCase(), 0, 0));
            ActiveMissileIndex.put(level, entity.getUUID(), entity.position());
            return;
        }
        if (aamKind.isAam()) {
            if (aamKind.isIrOnly()) {
                long irLock = entity.getPersistentData().getLong("target_ship");
                if (irLock == 0L) irLock = entity.getPersistentData().getLong("ai_target_ship");
                if (irLock == 0L) return;
            }
            long shipId = entity.getPersistentData().getLong("target_ship");
            if (shipId == 0L) shipId = entity.getPersistentData().getLong("ai_target_ship");
            BreadMissileVsSafety.rejectOwnShipTarget(entity);
            shipId = entity.getPersistentData().getLong("target_ship");
            if (shipId == 0L) shipId = entity.getPersistentData().getLong("ai_target_ship");
            if (shipId == 0L) return;
            if (BreadMissileVsSafety.isSameAsLaunchShip(entity, shipId)) return;
            if (com.yourname.radaraddon.radar.AirTargetCheck.rejects(level, entity, shipId)) { // AIR-GND-1
                dropSurfaceTarget(entity, shipId, "join");
                return;
            }
            TRACKED_MISSILES.add(entity.getUUID());
            TRACK_DATA.put(entity.getUUID(),
                    new MissileTrackSnap(level.dimension(), shipId, entity.getClass().getName().toLowerCase(), 0, 0));
            ActiveMissileIndex.put(level, entity.getUUID(), entity.position());
            return;
        }

        String joinSimple = entity.getClass().getSimpleName().toLowerCase(java.util.Locale.ROOT);
        // 纯激光弹 / JDAM-1：禁止从附近玩家 locked_ship 偷锁，否则 trail 跳过光斑去跟舰
        if (joinSimple.equals("missiletansheentity") || joinSimple.contains("jdam1")
                || joinSimple.contains("antitankmissile")) {
            return;
        }

        long shipId = 0;
        // A missile that already carries its own aim (GPS / assigned ship) keeps it: a bystander's old
        // locked_ship (never cleared) used to replace it and send the round after the wrong hull (user 10-20).
        var joinNbt = entity.getPersistentData();
        boolean ownAim = joinNbt.getLong("target_ship") != 0L || joinNbt.getBoolean("\u5750\u6807\u6A21\u5F0F")
                || joinNbt.getBoolean("radaraddon_gps_only");
        Player nearest = ownAim ? null : findNearestLockingPlayer(level, entity, 10.0);
        if (nearest != null) {
            shipId = nearest.getPersistentData().getLong("locked_ship");
            if (shipId != 0) {
                entity.getPersistentData().putLong("target_ship", shipId);
            }
        }
        if (shipId == 0) shipId = entity.getPersistentData().getLong("target_ship");
        if (shipId == 0) shipId = entity.getPersistentData().getLong("ai_target_ship");
        BreadMissileVsSafety.rejectOwnShipTarget(entity);
        shipId = entity.getPersistentData().getLong("target_ship");
        if (shipId == 0) shipId = entity.getPersistentData().getLong("ai_target_ship");
        if (shipId == 0) return;
        if (BreadMissileVsSafety.isSameAsLaunchShip(entity, shipId)) return;

        TRACKED_MISSILES.add(entity.getUUID());
        TRACK_DATA.put(entity.getUUID(),
                new MissileTrackSnap(level.dimension(), shipId, entity.getClass().getName().toLowerCase(), 0, 0));
        ActiveMissileIndex.put(level, entity.getUUID(), entity.position());
    }

    /** VS 船上出膛：未武装时取消对本舰/出生点附近的撞击，避免立刻 onHitBlock 自爆。 */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        Entity projectile = event.getProjectile();
        if (projectile == null || BreadMissileVsSafety.isFlameProjectile(projectile)) return;
        if (!isBreadModMissile(projectile)) return;
        BreadMissileVsSafety.applyLaunchInertia(projectile);
        if (BreadMissileVsSafety.shouldIgnoreImpact(projectile, event.getRayTraceResult())) {
            event.setCanceled(true);
            BreadMissileVsSafety.noteIgnoredHit(projectile, event.getRayTraceResult());
            BreadMissileVsSafety.unstickLaunchCollision(projectile);
            return;
        }
        if (shouldIgnoreVlsAabbHit(projectile, event.getRayTraceResult())) {
            event.setCanceled(true);
            BreadMissileVsSafety.unstickLaunchCollision(projectile);
        }
    }

    @SubscribeEvent
    public static void onExplosionStart(ExplosionEvent.Start event) {
        var explosion = event.getExplosion();
        Entity src = explosion.getExploder();
        if (src == null || !isBreadModMissile(src)) return;
        Vec3 pos = explosion.getPosition();
        if (pos != null && BreadMissileVsSafety.isOwnShipBlast(src, pos)) {
            event.setCanceled(true);
            // TC-1: say which own-ship rule held (11-01: a target misread as the launch ship cancelled 65 hits).
            com.yourname.radaraddon.destruction.TerminalDiag.declined(src,
                    "own_ship_blast:" + BreadMissileVsSafety.ownShipBlastReason(src, pos), pos);
        }
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (event.level.isClientSide()) {
            BreadMissileVsSafety.tickClientNoclip(event.level);
            return;
        }
        if (!(event.level instanceof ServerLevel level)) return;
        long mgsT0 = System.nanoTime();

        processPendingInertia(level);
        BreadMissileVsSafety.tickLaunchNoclip(level);

        // 仅当本维度有导弹时才刷新船缓存，避免每维度每 tick 全量扫描
        boolean hasLocal = false;
        for (MissileTrackSnap t : TRACK_DATA.values()) {
            if (t.dimension().equals(level.dimension())) { hasLocal = true; break; }
        }
        if (!hasLocal) {
            // #region agent log
            com.yourname.radaraddon.debug.TickOccupancyProbe.addMgs(System.nanoTime() - mgsT0);
            // #endregion
            return;
        }
        if (level.getGameTime() % 2 == 0) {
            VsShipCache.update(level);
        }

        int terminalBudget = MissileSeekerRuntime.MAX_TERMINAL_PER_TICK;
        Iterator<UUID> it = TRACKED_MISSILES.iterator();
        while (it.hasNext()) {
            UUID uuid = it.next();
            MissileTrackSnap track = TRACK_DATA.get(uuid);
            if (track == null) {
                it.remove();
                continue;
            }
            // 跨维度：只在导弹所在维度处理，绝不因其他维度 getEntity==null 而误删
            if (!track.dimension().equals(level.dimension())) continue;

            Entity missile = ActiveMissileIndex.resolve(level,uuid);
            if (missile == null || !missile.isAlive()) {
                it.remove();
                TRACK_DATA.remove(uuid);
                SMOOTH_TARGET_VEL.remove(uuid);
                PREV_TARGET_VEL_MPS.remove(uuid);
                ActiveMissileIndex.remove(level, uuid);
                MissileSeekerRuntime.remove(uuid);
                continue;
            }

            ActiveMissileIndex.put(level, uuid, missile.position());
            if (com.yourname.radaraddon.eo.OpticalWeaponService.owns(missile)) {
                it.remove(); TRACK_DATA.remove(uuid); MissileSeekerRuntime.remove(uuid);
                SMOOTH_TARGET_VEL.remove(uuid); PREV_TARGET_VEL_MPS.remove(uuid);
                continue;
            }

            BreadMissileVsSafety.rememberLaunchContext(missile);
            if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(missile)
                    && (AamDropSafe.isDud(missile) || AamDropSafe.inFreefall(missile))) continue;
            if (!com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(missile)
                    && com.yourname.radaraddon.munition.MissileBurnout.shouldExpire(missile, 0)) {
                detonateGuidedMissile(missile, level);
                if (missile != null) com.yourname.radaraddon.guidance.aam.RadarFlightDiagnostics.ended(
                        missile, terminalBegan(missile));
                it.remove();
                TRACK_DATA.remove(uuid);
                SMOOTH_TARGET_VEL.remove(uuid);
                PREV_TARGET_VEL_MPS.remove(uuid);
                ActiveMissileIndex.remove(level, uuid);
                MissileSeekerRuntime.remove(uuid);
                continue;
            }
            if ((com.yourname.radaraddon.munition.MissileBurnout.spentInWater(missile)
                    || com.yourname.radaraddon.munition.MissileBurnout.drowned(missile))
                    && !AgmSeaSkim.wants(missile)) {
                continue;
            }
            if (BreadMissileVsSafety.rejectOwnShipTarget(missile)) {
                TRACK_DATA.remove(uuid);
                MissileSeekerRuntime.remove(uuid);
                it.remove();
                continue;
            }

            // 吊舱 MITL：线控 / 手动瞄准时不抢 VS 舰锁舵
            if (com.yourname.radaraddon.guidance.LaserSpotGuidance.shouldSkipVsGuidance(missile, level)) {
                int fadongjiKeep = track.fadongji() + 1;
                TRACK_DATA.put(uuid, new MissileTrackSnap(track.dimension(), track.shipId(), track.className(), fadongjiKeep, track.lostTicks()));
                continue;
            }
            // 钻地弹 / GBU-57 GPS：走 JdamGpsSteer 落点，不要 VS 锁舰 AABB 顶面把弹拐走
            if ((track.className().contains("earthpenetrator") || track.className().contains("heavybombentity"))
                    && (missile.getPersistentData().getBoolean("radaraddon_gps_only")
                    || com.yourname.radaraddon.guidance.JdamGpsSteer.coordMode(missile))) {
                int fadongjiKeep = track.fadongji() + 1;
                TRACK_DATA.put(uuid, new MissileTrackSnap(track.dimension(), track.shipId(), track.className(), fadongjiKeep, track.lostTicks()));
                continue;
            }

            int fadongji = track.fadongji() + 1;
            int lostTicks = track.lostTicks();

            GuidanceContractSpec contract = GuidanceContract.fromEntity(missile);
            long shipId = contract != null ? contract.shipId() : 0L;
            if (shipId == 0L) shipId = missile.getPersistentData().getLong("target_ship");
            if (shipId == 0L) shipId = missile.getPersistentData().getLong("ai_target_ship");
            if (BreadMissileVsSafety.isSameAsLaunchShip(missile, shipId)) {
                missile.getPersistentData().remove("target_ship");
                TRACK_DATA.remove(uuid);
                MissileSeekerRuntime.remove(uuid);
                it.remove();
                continue;
            }

            MissileSeekerRuntime runtime = MissileSeekerRuntime.get(uuid);

            // 反辐射 / HOJ / 记忆段
            if (AntiRadiationHelper.isArm(missile)) {
                EmitterArmCheck arm = EmitterWatch.ensureArm(level, missile, contract);
                contract = arm.contract() != null ? arm.contract() : contract;
                if (!arm.guiding()) {
                    lostTicks++;
                    runtime.markLost();
                    TRACK_DATA.put(uuid, new MissileTrackSnap(track.dimension(), track.shipId(), track.className(), fadongji, lostTicks));
                    AntiRadiationHelper.applyLostBallistics(missile);
                    if (lostTicks >= ARM_LOST_KEEP_TICKS) {
                        it.remove();
                        TRACK_DATA.remove(uuid);
                        ActiveMissileIndex.remove(level, uuid);
                        MissileSeekerRuntime.remove(uuid);
                    }
                    continue;
                }
                if (arm.memory()) {
                    runtime.markLostMemory();
                }
            }

            if (shipId == 0) {
                if (com.yourname.radaraddon.guidance.SeekerGLimit.overshot(missile)
                        || com.yourname.radaraddon.guidance.SurfacePassGate.missed(missile)) {
                    com.yourname.radaraddon.flight.FlightPublisher.hold(missile);
                    TRACK_DATA.put(uuid, new MissileTrackSnap(track.dimension(), track.shipId(), track.className(), fadongji, lostTicks));
                    continue;
                }
                if (AntiRadiationHelper.hasLostLock(missile)) {
                    lostTicks++;
                    runtime.markLost();
                    TRACK_DATA.put(uuid, new MissileTrackSnap(track.dimension(), track.shipId(), track.className(), fadongji, lostTicks));
                    AntiRadiationHelper.applyLostBallistics(missile);
                    if (lostTicks >= ARM_LOST_KEEP_TICKS) {
                        it.remove();
                        TRACK_DATA.remove(uuid);
                        ActiveMissileIndex.remove(level, uuid);
                        MissileSeekerRuntime.remove(uuid);
                    }
                    continue;
                }
                it.remove();
                TRACK_DATA.remove(uuid);
                ActiveMissileIndex.remove(level, uuid);
                MissileSeekerRuntime.remove(uuid);
                continue;
            }

            track = new MissileTrackSnap(track.dimension(), track.shipId(), track.className(), fadongji, 0);
            TRACK_DATA.put(uuid, track);

            long trackId = contract != null ? contract.trackId()
                    : missile.getPersistentData().getLong(TrackFile.NBT_TRACK_ID);
            final long shipIdFinal = shipId;
            final long trackIdFinal = trackId;
            final UUID uuidFinal = uuid;

            boolean measuredRf = RadarGuidanceLink.managed(missile);
            SharedTargetPredictSnap snap = resolveTargetPrediction(level, missile, trackIdFinal, shipIdFinal);
            boolean reacquiringRf = snap == null && measuredRf
                    && RadarGuidanceLink.canReacquireActive(missile, shipIdFinal);
            if (reacquiringRf) {
                RadarGuidanceLink.reacquireActive(level, missile, shipIdFinal);
                snap = resolveTargetPrediction(level, missile, trackIdFinal, shipIdFinal);
            }

            if (snap == null) {
                com.yourname.radaraddon.guidance.aam.RadarFlightDiagnostics.waiting(
                        missile,
                        reacquiringRf ? "active_reacquisition" : "no_observation", shipIdFinal);
                if (measuredRf) {
                    runtime.markLostMemory();
                    com.yourname.radaraddon.flight.FlightPublisher.hold(missile);
                }
                if (reacquiringRf && ++lostTicks < ARM_LOST_KEEP_TICKS) {
                    TRACK_DATA.put(uuid, new MissileTrackSnap(track.dimension(), track.shipId(),
                            track.className(), fadongji, lostTicks));
                    continue;
                }
                if (reacquiringRf || fadongji % 20 == 0) {
                    missile.getPersistentData().remove("target_ship");
                    it.remove();
                    TRACK_DATA.remove(uuid);
                    SMOOTH_TARGET_VEL.remove(uuid);
                    PREV_TARGET_VEL_MPS.remove(uuid);
                    ActiveMissileIndex.remove(level, uuid);
                    MissileSeekerRuntime.remove(uuid);
                }
                continue;
            }

            Vec3 centerPos = snap.center();
            Vec3 targetVel = snap.velSmooth();
            double shipDx = snap.dx(), shipDy = snap.dy(), shipDz = snap.dz();

            Vec3 impactAim;
            if (AntiRadiationHelper.isArm(missile)) {
                impactAim = shipImpactAim(missile.position(), centerPos, shipDx, shipDy, shipDz);
                BlockPos ep = AntiRadiationHelper.getEmitterBlockPos(missile);
                if (ep != null) {
                    // 导引头只测方向：带测向误差；目标关机后瞄点冻结，目标速度不再给提前量
                    impactAim = com.yourname.radaraddon.guidance.ArmSeeker.perceivedAim(level, missile, ep);
                    if (com.yourname.radaraddon.guidance.ArmSeeker.frozen(missile)) targetVel = Vec3.ZERO;
                }
            } else if (measuredRf) {
                impactAim = centerPos;
            } else {
                Vec3 fallback = shipImpactAim(
                        com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile),
                        centerPos, shipDx, shipDy, shipDz);
                impactAim = ShipAimSelector.resolve(level, missile, shipIdFinal, fallback);
                targetVel = ShipAimSelector.pointVelocity(level, missile, shipIdFinal, targetVel);
            }
            missile.getPersistentData().putBoolean("radaraddon_guided", true);
            missile.getPersistentData().putBoolean(GuidanceContract.NBT_OWNS, true);

            // 空空：视场锥 / 照射 / 诱饵 / 陷波 / ECM / 数据链 / 齐射错峰
            AamKind aamKind = AamKind.fromEntity(missile);
            if (AamKind.isVlsMunitionName(track.className()) && !AamKind.isVlsSamName(track.className())) {
                aamKind = AamKind.NONE;
            }
            if (!aamKind.isAam()
                    && com.yourname.radaraddon.guidance.aam.DecoyBreakLock.tryBreakMissileRadar(level, missile, centerPos)) {
                AntiRadiationHelper.applyLostBallistics(missile);
                missile.getPersistentData().remove("target_ship");
                lostTicks++;
                runtime.markLost();
                TRACK_DATA.put(uuid, new MissileTrackSnap(track.dimension(), track.shipId(), track.className(), fadongji, lostTicks));
                if (lostTicks >= ARM_LOST_KEEP_TICKS) {
                    it.remove();
                    TRACK_DATA.remove(uuid);
                    ActiveMissileIndex.remove(level, uuid);
                    MissileSeekerRuntime.remove(uuid);
                }
                continue;
            }
            if (aamKind.isAam()) {
                aamKind.tag(missile);
                AamProfile aamProf = AamProfile.of(aamKind);
                double distNow = missile.position().distanceTo(impactAim);
                boolean staggerOk = AamSalvoCoordinator.staggerReady(missile, missile.tickCount);
                if (aamKind == AamKind.ARH_FOX3_FAR) {
                    com.yourname.radaraddon.combat.MunitionFlightBudget.tickFarActiveGate(
                            missile, com.yourname.radaraddon.combat.CombatRangeConfig.FAR_AAM_ACTIVE_AFTER);
                }
                boolean farActive = aamKind == AamKind.ARH_FOX3_FAR
                        && com.yourname.radaraddon.combat.MunitionFlightBudget.isFarActiveIns(missile);
                boolean term = runtime.phase == SeekerPhase.TERMINAL
                        || (staggerOk && distNow <= aamProf.pitbullRange())
                        || aamProf.requiresIllumination()
                        || farActive;
                var aamRes = com.yourname.radaraddon.guidance.SeekerBrain.evaluate(level, missile, impactAim, targetVel, aamProf, contract,
                        AamSeekerPhaseContext.of(term));
                // TC-2 G6: the seeker's air burst goes through the same fuze gate as every other proximity burst.
                boolean airburst = aamRes.outcome() == AamSeekerOutcome.AIRBURST;
                if (airburst && !canDetonateNow(missile)) {
                    com.yourname.radaraddon.destruction.TerminalDiag.declined(missile, "aam_airburst_gated:"
                            + fuzeGateReason(missile), missile.position());
                    airburst = false;
                }
                if (airburst) {
                    com.yourname.radaraddon.guidance.aam.RadarFlightDiagnostics.sample(
                            missile, aamKind, aamRes.outcome().name(), shipIdFinal, null, distNow);
                    logMissileDetonate(missile, "aam_airburst", impactAim, centerPos, shipDx, shipDy, shipDz, shipIdFinal);
                    detonateGuidedMissile(missile, level);
                    if (missile != null) com.yourname.radaraddon.guidance.aam.RadarFlightDiagnostics.ended(
                            missile, terminalBegan(missile));
                    it.remove();
                    TRACK_DATA.remove(uuid);
                    SMOOTH_TARGET_VEL.remove(uuid);
                    PREV_TARGET_VEL_MPS.remove(uuid);
                    ActiveMissileIndex.remove(level, uuid);
                    MissileSeekerRuntime.remove(uuid);
                    continue;
                }
                if (aamRes.outcome() == AamSeekerOutcome.LOST) {
                    com.yourname.radaraddon.guidance.aam.RadarFlightDiagnostics.sample(
                            missile, aamKind, aamRes.outcome().name(), shipIdFinal, null, distNow);
                    if (fadongji % 20 == 0) {
                        RadarAddonMod.LOGGER.info(
                                "[AamSeeker] LOST skip-guide {} kind={} dist={} outCone={} illum={} mode={}",
                                missile.getType().toShortString(), aamKind.name(),
                                fmt(distNow),
                                missile.getPersistentData().getInt("aam_out_cone"),
                                AamSeekerLogic.isStillIlluminated(level, shipIdFinal, missile),
                                GuidanceMode.fromString(missile.getPersistentData()
                                        .getString("radaraddon_guidance")).shortLabel());
                    }
                    AntiRadiationHelper.applyLostBallistics(missile);
                    missile.getPersistentData().remove("target_ship");
                    lostTicks++;
                    runtime.markLost();
                    TRACK_DATA.put(uuid, new MissileTrackSnap(track.dimension(), track.shipId(), track.className(), fadongji, lostTicks));
                    if (lostTicks >= ARM_LOST_KEEP_TICKS) {
                        it.remove();
                        TRACK_DATA.remove(uuid);
                        ActiveMissileIndex.remove(level, uuid);
                        MissileSeekerRuntime.remove(uuid);
                    }
                    continue;
                }
                // A newly active seeker replaces the platform estimate with this missile's own measurement.
                measuredRf = RadarGuidanceLink.managed(missile);
                if (measuredRf) {
                    var observation = RadarGuidanceLink.effective(level, missile, shipIdFinal);
                    if (observation != null && observation.usable()) {
                        centerPos = RadarGuidanceLink.position(observation);
                        targetVel = RadarGuidanceLink.velocity(observation);
                        impactAim = centerPos;
                        RadarGuidanceLink.writeAim(missile, observation);
                    }
                    com.yourname.radaraddon.guidance.aam.RadarFlightDiagnostics.sample(
                            missile, aamKind, aamRes.outcome().name(), shipIdFinal,
                            observation, missile.position().distanceTo(impactAim));
                }
                if (aamRes.outcome() == AamSeekerOutcome.SEDUCED && aamRes.aimOverride() != null) {
                    impactAim = aamRes.aimOverride();
                } else if (!measuredRf && aamRes.searchInflate() > 0) {
                    impactAim = AamSeekerLogic.inflateAim(impactAim, missile, aamRes.searchInflate(), level);
                }
                impactAim = SeekerTrackError.apply(level, missile, impactAim, aamProf, aamRes);
            }

            double distAim = missile.position().distanceTo(impactAim);
            boolean forceTerm = runtime.phase == SeekerPhase.TERMINAL
                    || runtime.phase == SeekerPhase.LOST_MEMORY;
            boolean steerDue = runtime.shouldSteerThisTick(level.getGameTime(), distAim, forceTerm);
            // RF observations stay rate-limited, but the legacy aero controller needs a command every tick.
            // hold() aims along the current velocity: using it between PN updates cancels the turn while
            // gravity keeps acting. IR already separates observation sampling from continuous steering.
            boolean continuousRadarAam = measuredRf
                    && (aamKind == AamKind.SARH_FOX1 || aamKind == AamKind.ARH_FOX3_MED
                    || aamKind == AamKind.ARH_FOX3_FAR)
                    && com.yourname.radaraddon.fleet.FleetRound.of(missile) == null
                    && !com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(missile);
            if (!steerDue && !continuousRadarAam) {
                if (com.yourname.radaraddon.fleet.FleetRound.of(missile) != null
                        && !AamDropSafe.inFreefall(missile) && !AamDropSafe.isDud(missile)) {
                    com.yourname.radaraddon.fleet.FleetRadarGuidance.continueCommand(missile);
                    continue;
                }
                if (com.yourname.radaraddon.flight.FlightCore.enabled()
                        && !AamDropSafe.inFreefall(missile) && !AamDropSafe.isDud(missile)
                        && !BombDropSafe.suppressGuidance(missile)) {
                    com.yourname.radaraddon.flight.FlightPublisher.hold(missile);
                }
                continue;
            }
            // 冷发射窗口：仍跟踪目标，但不进 guideMissile（避免热推力打断自由落体）
            if (AamDropSafe.inFreefall(missile) || AamDropSafe.isDud(missile)) {
                if (AamDropSafe.inFreefall(missile)) {
                    missile.setNoGravity(false);
                }
                continue;
            }
            if (runtime.phase == SeekerPhase.TERMINAL) {
                if (terminalBudget <= 0) {
                    // 超预算：本 tick 降级为 mid 频率，跳过
                    if ((level.getGameTime() + uuid.getLeastSignificantBits()) % MissileSeekerRuntime.MID_PERIOD != 0) {
                        if (com.yourname.radaraddon.fleet.FleetRound.of(missile) != null)
                            com.yourname.radaraddon.fleet.FleetRadarGuidance.continueCommand(missile);
                        continue;
                    }
                } else {
                    terminalBudget--;
                }
            }

            // 面包 acos 曾写出 NaN：恢复到落点方向，避免幽灵弹
            if (isInvalidVec(missile.position()) || isInvalidVec(missile.getDeltaMovement())) {
                RadarAddonMod.LOGGER.warn("[MissileNaN] recover {} -> aim", missile.getType().toShortString());
                Vec3 fix = impactAim.subtract(
                        isInvalidVec(missile.position()) ? centerPos.add(0, 40, 0) : missile.position());
                if (isInvalidVec(fix) || fix.lengthSqr() < 1.0e-6) fix = new Vec3(0, -1, 0);
                if (!com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(missile)) {
                    missile.setPos(centerPos.x, centerPos.y + Math.max(shipDy * 0.5, 20), centerPos.z);
                    missile.setDeltaMovement(fix.normalize().scale(2.5));
                }
                logMissileDetonate(missile, "nan_recover_detonate", impactAim, centerPos, shipDx, shipDy, shipDz, shipIdFinal);
                detonateGuidedMissile(missile, level);
                if (missile != null) com.yourname.radaraddon.guidance.aam.RadarFlightDiagnostics.ended(
                        missile, terminalBegan(missile));
                it.remove();
                TRACK_DATA.remove(uuid);
                SMOOTH_TARGET_VEL.remove(uuid);
                PREV_TARGET_VEL_MPS.remove(uuid);
                ActiveMissileIndex.remove(level, uuid);
                MissileSeekerRuntime.remove(uuid);
                continue;
            }

            String fuseReason = guideMissile(missile, impactAim, centerPos, targetVel, shipDx, shipDy, shipDz,
                    track.className(), fadongji);
            long irShot = missile.getPersistentData().getLong(
                    com.yourname.radaraddon.guidance.aam.IrLaunchCueService.NBT_SHOT);
            if (irShot != 0L && (fuseReason != null || fadongji % 20 == 0)) {
                com.yourname.radaraddon.guidance.aam.IrShotTrace.note(irShot,
                        fuseReason == null ? "guide" : "result",
                        fuseReason == null ? "steer" : fuseReason);
            }
            if (fuseReason != null) {
                logMissileDetonate(missile, fuseReason, impactAim, centerPos, shipDx, shipDy, shipDz, shipIdFinal);
                detonateGuidedMissile(missile, level);
                if (missile != null) com.yourname.radaraddon.guidance.aam.RadarFlightDiagnostics.ended(
                        missile, terminalBegan(missile));
                it.remove();
                TRACK_DATA.remove(uuid);
                SMOOTH_TARGET_VEL.remove(uuid);
                PREV_TARGET_VEL_MPS.remove(uuid);
                ActiveMissileIndex.remove(level, uuid);
                MissileSeekerRuntime.remove(uuid);
            } else if (fadongji % 40 == 0 && track.className().contains("groundmissile")) {
                logMissileTrack(missile, impactAim, centerPos, shipDx, shipDy, shipDz, fadongji);
            }
        }

        if (level.getGameTime() % 100 == 0) {
            TrackFile.removeStale(level, 400);
        }
        // #region agent log
        com.yourname.radaraddon.debug.TickOccupancyProbe.addMgs(System.nanoTime() - mgsT0);
        // #endregion
    }

    /**
     * 制导近炸：直接调面包 explode Procedure（含粒子贴图/音效/震动），
     * 再补一层 {@link MagazineBreadNuke} 演出，避免只剩原版破块。
     */
    private static void detonateGuidedMissile(Entity missile, ServerLevel level) {
        if (missile == null || !missile.isAlive()) return;
        if(missile instanceof com.yourname.radaraddon.fleet.FleetCruisemissileEntity sam&&sam.round().sam()){
            com.yourname.radaraddon.fleet.NavalWarhead.explode(missile,com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile),sam.round().power);
            // TC-2 G4: a SAM the warhead refused (unarmed) is no longer tracked here; it ended as an unguided ghost.
            if(missile.isAlive()){
                com.yourname.radaraddon.destruction.TerminalDiag.declined(missile,"sam_refused_discard",missile.position());
                MissileChaseChunkSupport.notifyDestroyed(level,missile.getId());
                missile.discard();
            }
            return;
        }
        if(missile instanceof com.yourname.radaraddon.fleet.SpikeTvguidedEntity){
            com.yourname.radaraddon.fleet.SpikeWarhead.explode(missile,
                    com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile));return;
        }
        if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.managed(missile)) {
            if (AamDropSafe.isDud(missile) || AamDropSafe.inFreefall(missile)) {
                com.yourname.radaraddon.destruction.TerminalDiag.declined(missile,
                        AamDropSafe.isDud(missile) ? "mgs_runtime_dud" : "mgs_runtime_freefall", missile.position());
                return;
            }
            // TC-2 G5: a round the runtime has no record of is not swallowed; it falls through to the normal burst.
            if (com.yourname.radaraddon.munition.runtime.MunitionRuntime.interceptImpact(missile, missile.position())) return;
        }
        if (!BreadMissileVsSafety.isRadaraddonEntity(missile)) {
            com.yourname.radaraddon.destruction.TerminalDiag.declined(missile, "mgs_foreign_discard", missile.position());
            missile.discard();
            return;
        }
        Vec3 p = missile.position();
        if (Double.isNaN(p.x) || Double.isNaN(p.y) || Double.isNaN(p.z)) {
            p = new Vec3(
                    missile.getPersistentData().getDouble("x_target"),
                    missile.getPersistentData().getDouble("y_target"),
                    missile.getPersistentData().getDouble("z_target"));
            if (Double.isNaN(p.x)) p = missile.position(); // still bad — skip spectacle coords
        }
        if (Double.isNaN(p.x) || Double.isNaN(p.y) || Double.isNaN(p.z)) {
            com.yourname.radaraddon.destruction.TerminalDiag.declined(missile, "mgs_nan_discard", null);
            missile.discard();
            return;
        }
        MissileChaseChunkSupport.notifyDestroyed(level, missile.getId());
        String cn = missile.getClass().getName().toLowerCase();
        boolean nuclear = cn.contains("nuclear") || cn.contains("nuke");
        boolean airbomb = TaovNukeStrike.isNuclearAirbomb(missile);
        if (nuclear) {
            if (airbomb) {
                Nuke_dynamite_explodeProcedure.executeAirbomb(level, p.x, p.y, p.z, missile);
            } else {
                Nuke_dynamite_explodeProcedure.execute(level, p.x, p.y, p.z, missile);
            }
            TaovNukeStrike.onNuclearBomb(level, p.x, p.y, p.z, missile);
            if (missile.isAlive()) missile.discard();
            return;
        }

        boolean ok = invokeBreadExplodeProcedure(missile, level, p.x, p.y, p.z);
        // TC-1: a bread procedure that returned early (unarmed, own-ship blast, dud/freefall, drop fuse, already claimed)
        // still came back "ok" from reflection, and the round was then discarded below with no event and no line.
        // Behaviour kept (the round ends here, no fallback blast past the procedure's own guards); now it is logged.
        if (ok && !terminalBegan(missile)) {
            String why = BreadMissileVsSafety.unarmedReason(missile);
            if (why == null) why = BreadMissileVsSafety.ownShipBlastReason(missile, p);
            com.yourname.radaraddon.destruction.TerminalDiag.declined(missile,
                    "bread_procedure_declined:" + (why == null ? "other" : why), p);
        }
        if (!ok) {
            WeaponSpectacle.from(level, p.x, p.y, p.z, missile);
            com.yourname.radaraddon.munitions.TaovHeBlast.strike(level, missile, p.x, p.y, p.z,
                    FALLBACK_EXPLODE_POWER, true);
        }
        // 面包 Procedure 已自带粒子/音效；勿再叠 Magazine 演出（空空/AGM 会翻倍夸张）
        boolean aam = cn.contains("closemissile") || cn.contains("farmissile")
                || cn.contains("antiairmissiletanshe")
                || AamKind.isVlsSamName(cn);
        if (nuclear) {
            MagazineBreadNuke.playSpectacle(level, p);
        } else if (!cn.contains("agm") && !aam) {
            MagazineBreadNuke.playSmallSpectacle(level, p);
        }
        if (missile.isAlive())         missile.discard();
    }

    /**
     * TC-1: did the procedure start a terminal event? beginTerminal stamps {@code radaraddon_destruction_terminal};
     * the AAM procedures claim {@link com.yourname.radaraddon.munition.MissileDetonateGate#NBT} before any effect
     * (BvrBioBurst bursts without beginTerminal).
     */
    static boolean terminalBegan(Entity missile) {
        var tag = missile.getPersistentData();
        return tag.getBoolean("radaraddon_destruction_terminal")
                || tag.getBoolean(com.yourname.radaraddon.munition.MissileDetonateGate.NBT);
    }

    /** TC-2 rules 2+3: the fuze must not fire here (own target, or the narrow own-ship blast backstop). */
    static boolean ownFuzeBlock(Entity missile, Vec3 pos) {
        return BreadMissileVsSafety.isOwnShipBlast(missile, pos) || !fuzeTargetsOk(missile);
    }

    /** TC-2 rule 2: neither ship target of the round is its launch ship / group. */
    static boolean fuzeTargetsOk(Entity missile) {
        var n = missile.getPersistentData();
        return BreadMissileVsSafety.fuzeTargetOk(missile, n.getLong("target_ship"))
                && BreadMissileVsSafety.fuzeTargetOk(missile, n.getLong("ai_target_ship"));
    }

    /** TC-2: the one fuze gate (guideMissile proximity / contact, seeker air burst): armed and not own. */
    static boolean canDetonateNow(Entity missile) {
        Vec3 pos = com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile);
        return BreadMissileVsSafety.isArmed(missile) && !ownFuzeBlock(missile, pos);
    }

    private static String fuzeGateReason(Entity missile) {
        String why = BreadMissileVsSafety.unarmedReason(missile);
        if (why != null) return why;
        Vec3 pos = com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile);
        String own = BreadMissileVsSafety.ownShipBlastReason(missile, pos);
        return own != null ? own : "own_target";
    }

    /** 幽灵弹落地：走面包爆炸过程。 */
    public static void explodeNow(Entity missile, ServerLevel level) {
        detonateGuidedMissile(missile, level);
        if (missile != null) com.yourname.radaraddon.guidance.aam.RadarFlightDiagnostics.ended(
                missile, terminalBegan(missile));
        if (missile != null) com.yourname.radaraddon.guidance.ir.IrFlightDiagnostics.ended(missile, terminalBegan(missile));
    }

    /** 按实体类名映射到面包军火库爆炸过程并反射调用 */
    private static boolean invokeBreadExplodeProcedure(Entity missile, ServerLevel level,
                                                       double x, double y, double z) {
        String cn = missile.getClass().getSimpleName().toLowerCase();
        String full = missile.getClass().getName().toLowerCase();
        String[] procs = resolveExplodeProcedures(cn, full);
        for (String simple : procs) {
            if (tryInvokeExplode(simple, level, x, y, z, missile)) return true;
        }
        return false;
    }

    private static String[] resolveExplodeProcedures(String simple, String full) {
        if (full.contains("nuclear") || simple.contains("nuclear") || full.contains("nuke")) {
            return new String[]{"Nuke_dynamite_explodeProcedure"};
        }
        if (com.yourname.radaraddon.guidance.AgmFamily.topAttack(simple)
                || com.yourname.radaraddon.guidance.AgmFamily.topAttack(full)) {
            return new String[]{"Agm2explodeProcedure", "AgmexplodeProcedure"};
        }
        if (simple.contains("agm") || full.contains("agm")) {
            return new String[]{"AgmexplodeProcedure", "GroundMissileexplodeProcedure"};
        }
        if (simple.contains("cruise") && !full.contains("nuclear")) {
            return new String[]{"BombexplodeProcedure", "GroundMissileexplodeProcedure"};
        }
        if (simple.contains("groundmissile") || full.contains("groundmissile")) {
            return new String[]{"GroundMissileexplodeProcedure"};
        }
        if (simple.contains("jdam") || simple.contains("mediumbomb") || full.contains("earthpenetrator")
                || full.contains("highresistance")) {
            return new String[]{"MediumBombexplodeProcedure", "BombexplodeProcedure"};
        }
        if (simple.contains("farmissile") || full.contains("farmissile")
                || simple.contains("armmissile") || full.contains("arm_missile")
                || full.contains("armmissile")) {
            return new String[]{"FarMissileexplodeProcedure", "GroundMissileexplodeProcedure"};
        }
        if (simple.contains("closemissile") || full.contains("closemissile")
                || simple.contains("antiairmissiletanshe") || full.contains("antiairmissiletanshe")) {
            return new String[]{"CloseMissileexplodeProcedure", "GroundMissileexplodeProcedure"};
        }
        if (simple.contains("antitank") || full.contains("antitank")) {
            return new String[]{"Antitankmissile1explodeProcedure", "GroundMissileexplodeProcedure"};
        }
        if (simple.contains("heavyrocket") || full.contains("heavyrocket")) {
            return new String[]{"HeavyRocketexplodeProcedure", "GroundMissileexplodeProcedure"};
        }
        if (simple.contains("farrocket") || full.contains("farrocket")) {
            return new String[]{"FarRocketexplodeProcedure", "GroundMissileexplodeProcedure"};
        }
        // 通用导弹兜底
        return new String[]{"GroundMissileexplodeProcedure", "BombexplodeProcedure", "AgmexplodeProcedure"};
    }

    private static boolean tryInvokeExplode(String procSimple, ServerLevel level,
                                            double x, double y, double z, Entity missile) {
        try {
            Method m = EXPLODE_PROC_CACHE.computeIfAbsent(procSimple, name -> {
                try {
                    Class<?> cls = Class.forName(BREAD_PROC + name);
                    try {
                        Method withEnt = cls.getMethod("execute", LevelAccessor.class,
                                double.class, double.class, double.class, Entity.class);
                        withEnt.setAccessible(true);
                        return withEnt;
                    } catch (NoSuchMethodException e) {
                        Method noEnt = cls.getMethod("execute", LevelAccessor.class,
                                double.class, double.class, double.class);
                        noEnt.setAccessible(true);
                        return noEnt;
                    }
                } catch (Throwable t) {
                    return null;
                }
            });
            if (m == null) return false;
            if (m.getParameterCount() == 5) {
                m.invoke(null, level, x, y, z, missile);
            } else {
                m.invoke(null, level, x, y, z);
            }
            return true;
        } catch (Throwable t) {
            EXPLODE_PROC_CACHE.remove(procSimple);
            // A procedure that throws mid-way used to vanish silently (the fallback then found the blast already claimed).
            Throwable cause = t instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null ? ite.getCause() : t;
            RadarAddonMod.LOGGER.warn("[MissileDetonate] {} threw for {} at {} {} {}",
                    procSimple, missile.getType().toShortString(), fmt(x), fmt(y), fmt(z), cause);
            return false;
        }
    }

    private static Vec3 smoothTargetVel(UUID id, Vec3 rawMps) {
        Vec3 prev = SMOOTH_TARGET_VEL.get(id);
        if (prev == null) {
            SMOOTH_TARGET_VEL.put(id, rawMps);
            return rawMps;
        }
        Vec3 s = prev.scale(1.0 - VEL_SMOOTH_ALPHA).add(rawMps.scale(VEL_SMOOTH_ALPHA));
        SMOOTH_TARGET_VEL.put(id, s);
        return s;
    }

    private static MissileFlightProfile profileFor(String className) {
        return MissileFlightProfiles.forClass(className);
    }

    /**
     * 船体 AABB 上离 from 最近的点（在内部则推到最近面）。
     * 注意：高空导弹会得到船顶面，不宜直接当火控落点（会凌空炸）。
     */
    public static Vec3 nearestHullPoint(Vec3 from, Vec3 center, double dx, double dy, double dz) {
        double hx = Math.max(dx * 0.5, 1.0);
        double hy = Math.max(dy * 0.5, 1.0);
        double hz = Math.max(dz * 0.5, 1.0);
        double minX = center.x - hx, maxX = center.x + hx;
        double minY = center.y - hy, maxY = center.y + hy;
        double minZ = center.z - hz, maxZ = center.z + hz;

        double cx = Math.max(minX, Math.min(maxX, from.x));
        double cy = Math.max(minY, Math.min(maxY, from.y));
        double cz = Math.max(minZ, Math.min(maxZ, from.z));

        boolean inside = from.x > minX && from.x < maxX
                && from.y > minY && from.y < maxY
                && from.z > minZ && from.z < maxZ;
        if (!inside) {
            return new Vec3(cx, cy, cz);
        }

        double dl = from.x - minX, dr = maxX - from.x;
        double dd = from.y - minY, du = maxY - from.y;
        double dn = from.z - minZ, df = maxZ - from.z;
        double m = Math.min(dl, Math.min(dr, Math.min(dd, Math.min(du, Math.min(dn, df)))));
        if (m == dl) return new Vec3(minX, from.y, from.z);
        if (m == dr) return new Vec3(maxX, from.y, from.z);
        if (m == dd) return new Vec3(from.x, minY, from.z);
        if (m == du) return new Vec3(from.x, maxY, from.z);
        if (m == dn) return new Vec3(from.x, from.y, minZ);
        return new Vec3(from.x, from.y, maxZ);
    }

    /**
     * 火控/制导落点：瞄向来袭方向上的船体近面（水线/甲板带），避免永远打几何中心/中段。
     */
    public static Vec3 shipImpactAim(Vec3 center, double dx, double dy, double dz) {
        return shipImpactAim(null, center, dx, dy, dz);
    }

    public static Vec3 shipImpactAim(Vec3 from, Vec3 center, double dx, double dy, double dz) {
        if (center == null) return Vec3.ZERO;
        double hx = Math.max(dx * 0.5, 1.0);
        double hy = Math.max(dy * 0.5, 1.0);
        double hz = Math.max(dz * 0.5, 1.0);
        double deckY = center.y - Math.min(hy * 0.2, 5.0);

        if (from == null || from.distanceToSqr(center) < 4) {
            // 无来向：仍略偏甲板，但不要永远死钉中心——沿较长轴偏 35%
            boolean longX = dx >= dz;
            double ox = longX ? hx * 0.35 : 0;
            double oz = longX ? 0 : hz * 0.35;
            return new Vec3(center.x + ox, deckY, center.z + oz);
        }

        double dxh = from.x - center.x;
        double dzh = from.z - center.z;
        double ax = Math.abs(dxh) / hx;
        double az = Math.abs(dzh) / hz;
        double hitX;
        double hitZ;
        if (ax < 1e-4 && az < 1e-4) {
            hitX = center.x;
            hitZ = center.z;
        } else if (ax >= az) {
            // 打 X 向近面，Z 上保留来向比例（不回到中心线）
            hitX = center.x + Math.signum(dxh) * hx * 0.90;
            hitZ = center.z + Math.copySign(Math.min(Math.abs(dzh), hz * 0.85), dzh);
        } else {
            hitZ = center.z + Math.signum(dzh) * hz * 0.90;
            hitX = center.x + Math.copySign(Math.min(Math.abs(dxh), hx * 0.85), dxh);
        }
        // 高度：夹在甲板带，避免瞄船顶虚空
        double aimY = Math.max(center.y - hy * 0.35, Math.min(deckY + hy * 0.25, from.y));
        aimY = Math.max(center.y - hy * 0.4, Math.min(center.y + hy * 0.15, aimY));
        return new Vec3(hitX, aimY, hitZ);
    }

    /** 到船体表面的有符号距离：外部 &gt;0，内部 ≤0 */
    public static double distanceToHullSurface(Vec3 from, Vec3 center, double dx, double dy, double dz) {
        Vec3 nearest = nearestHullPoint(from, center, dx, dy, dz);
        double hx = Math.max(dx * 0.5, 1.0);
        double hy = Math.max(dy * 0.5, 1.0);
        double hz = Math.max(dz * 0.5, 1.0);
        boolean inside = from.x >= center.x - hx && from.x <= center.x + hx
                && from.y >= center.y - hy && from.y <= center.y + hy
                && from.z >= center.z - hz && from.z <= center.z + hz;
        double d = from.distanceTo(nearest);
        return inside ? -d : d;
    }

    private static void logMissileTrack(Entity missile, Vec3 impactAim, Vec3 center,
                                        double dx, double dy, double dz, int age) {
        Vec3 pos = missile.position();
        var nbt = missile.getPersistentData();
        Vec3 radar = new Vec3(
                nbt.getDouble("x_target"),
                nbt.getDouble("y_target"),
                nbt.getDouble("z_target"));
        Vec3 top = nearestHullPoint(pos, center, dx, dy, dz);
        RadarAddonMod.LOGGER.info(
                "[MissileTrack] {} age={} pos=({} {} {}) impactAim=({} {} {}) radarNBT=({} {} {}) shipCenter=({} {} {}) aabb={}x{}x{} aabbTopHint=({} {} {}) distImpact={} distRadar={} surface={}",
                missile.getType().toShortString(),
                age,
                fmt(pos.x), fmt(pos.y), fmt(pos.z),
                fmt(impactAim.x), fmt(impactAim.y), fmt(impactAim.z),
                fmt(radar.x), fmt(radar.y), fmt(radar.z),
                fmt(center.x), fmt(center.y), fmt(center.z),
                fmt(dx), fmt(dy), fmt(dz),
                fmt(top.x), fmt(top.y), fmt(top.z),
                fmt(pos.distanceTo(impactAim)),
                fmt(pos.distanceTo(radar)),
                fmt(distanceToHullSurface(pos, center, dx, dy, dz)));
    }

    private static void logMissileDetonate(Entity missile, String reason, Vec3 impactAim, Vec3 center,
                                           double dx, double dy, double dz, long shipId) {
        // surface below is an AABB hint, not a measured hull distance.
        com.yourname.radaraddon.guidance.aam.RadarFlightDiagnostics.result(
                missile, reason, shipId, Double.NaN);
        Vec3 pos = missile.position();
        var nbt = missile.getPersistentData();
        Vec3 radar = new Vec3(
                nbt.getDouble("x_target"),
                nbt.getDouble("y_target"),
                nbt.getDouble("z_target"));
        double aboveCenter = pos.y - center.y;
        double surface = distanceToHullSurface(pos, center, dx, dy, dz);
        RadarAddonMod.LOGGER.warn(
                "[MissileDetonate] reason={} {} pos=({} {} {}) explodeY-centerY={} impactAim=({} {} {}) radarNBT=({} {} {}) shipCenter=({} {} {}) aabb={}x{}x{} distImpact={} distRadar={} surface={} vel={}",
                reason,
                missile.getType().toShortString(),
                fmt(pos.x), fmt(pos.y), fmt(pos.z),
                fmt(aboveCenter),
                fmt(impactAim.x), fmt(impactAim.y), fmt(impactAim.z),
                fmt(radar.x), fmt(radar.y), fmt(radar.z),
                fmt(center.x), fmt(center.y), fmt(center.z),
                fmt(dx), fmt(dy), fmt(dz),
                fmt(pos.distanceTo(impactAim)),
                fmt(pos.distanceTo(radar)),
                fmt(surface),
                fmt(missile.getDeltaMovement().length()));
        if (com.yourname.radaraddon.diag.RadarDiagGate.on()) {
            com.yourname.radaraddon.diag.RadarDiagWeapons.detonate(missile, reason, shipId, surface);
        }
    }

    /**
     * 垂发打到 VS 大船 AABB（空盒子）时不要爆：继续往核心实心飞。
     */
    private static boolean shouldIgnoreVlsAabbHit(Entity missile, HitResult hit) {
        if (missile == null || hit == null) return false;
        String n = missile.getClass().getName().toLowerCase();
        if (!(n.contains("groundmissile") || n.contains("cruise") || n.contains("jdam")
                || n.contains("bomb") || n.contains("earthpenetrator") || n.contains("glide"))) return false;
        if (!(missile.level() instanceof ServerLevel sl) || hit.getType() == HitResult.Type.MISS) return false;
        long sid = missile.getPersistentData().getLong("target_ship");
        if (sid == 0L) sid = missile.getPersistentData().getLong("ai_target_ship");
        if (sid == 0L || ShipAimContact.placeAtDirectContact(sl, missile, sid)) return false;
        if (!ShipAimContact.isEmptyTargetAabbHit(sl, hit, sid)) return false;
        BreadMissileVsSafety.beginAabbPass(missile, sid);
        return true;
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.ROOT, "%.2f", v);
    }

    /**
     * @return 引爆原因；null = 继续飞
     */
    private static String guideMissile(Entity missile, Vec3 impactAim, Vec3 centerPos, Vec3 targetVelMps,
                                        double shipDx, double shipDy, double shipDz,
                                        String className, int fadongji) {
        Vec3 pos = com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile);
        Vec3 vel = com.yourname.radaraddon.flight.MunitionKinematics.worldDelta(missile);
        MissileFlightProfile profile = MissileFlightProfiles.forEntity(missile);
        double speed = vel.length();

        double distAim = pos.distanceTo(impactAim);
        double horiz = Math.sqrt(
                (pos.x - centerPos.x) * (pos.x - centerPos.x) + (pos.z - centerPos.z) * (pos.z - centerPos.z));

        boolean armed = BreadMissileVsSafety.isArmed(missile);
        // TC-2 (user 11-03): the launch ship's AABB+8 no longer blocks the fuze for the whole flight (G1: a big ship's box
        // covered real targets beside it). Own-ship safety = hits on own hull ignored (rule 1), fuze target never own
        // (rule 2), blast backstop within 2 blocks of a launch voxel in the first 60 ticks (rule 3).
        boolean ownHull = BreadMissileVsSafety.isOwnShipBlast(missile, pos) || !fuzeTargetsOk(missile);
        boolean canDetonate = armed && !ownHull;
        com.yourname.radaraddon.fleet.FleetRound namedRound = com.yourname.radaraddon.fleet.FleetRound.of(missile);
        boolean aam = className.contains("closemissile") || className.contains("farmissile")
                || className.contains("antiairmissiletanshe")
                || AamKind.isVlsSamName(className)
                // Named AAMs (AIM-54C / AIM-260A / R-37M) fly as fleet entities: same AAM fuse and decoy rules.
                || namedRound != null && (namedRound.airToAir()||namedRound.sam());
        // 挂架冷发射：自由落体 / 哑弹期间禁止 MGS 转向与推力（否则会 setNoGravity+thrust 抵消 DropSafe）
        if (aam && (AamDropSafe.isDud(missile) || AamDropSafe.inFreefall(missile))) {
            if (AamDropSafe.inFreefall(missile)) {
                missile.setNoGravity(false);
            }
            return null;
        }
        if (com.yourname.radaraddon.guidance.SeekerGLimit.overshot(missile)) {
            com.yourname.radaraddon.flight.FlightPublisher.hold(missile);
            return null;
        }
        // 炸弹/巡航离架窗口：禁止制导推力，保持重力下落
        if (BombDropSafe.suppressGuidance(missile)) {
            missile.setNoGravity(false);
            return null;
        }
        boolean terminalPhase = AamKind.fromEntity(missile).isAam()
                && com.yourname.radaraddon.guidance.MissileSeekerRuntime.get(missile.getUUID()).phase
                == com.yourname.radaraddon.guidance.SeekerPhase.TERMINAL;
        boolean nearFuse = distAim < Math.max(vel.length() * 2.0, 8.0);
        if (!terminalPhase && !nearFuse) {
            com.yourname.radaraddon.flight.FlightPublisher.applyPending(missile);
        }
        pos = com.yourname.radaraddon.flight.MunitionKinematics.worldPos(missile);
        vel = com.yourname.radaraddon.flight.MunitionKinematics.worldDelta(missile);
        speed = vel.length();
        boolean agm = className.contains("agm");
        boolean agm2 = className.contains("agm2") || className.contains("agm_2");
        boolean agm1 = agm && !agm2;
        if (canDetonate && AntiRadiationHelper.isArm(missile) && distAim <= 6.0) {
            return "arm_emitter_proximity";
        }
        if (canDetonate && missile.level() instanceof ServerLevel sl) {
            long sid = missile.getPersistentData().getLong("target_ship");
            if (sid == 0L) sid = missile.getPersistentData().getLong("ai_target_ship");
            if (sid != 0L && ShipAimContact.placeAtDirectContact(sl, missile, sid)) {
                if (ShipAimContact.isArmorPiercing(missile)
                        && missile instanceof AbstractArrow arrow) {
                    com.yourname.radaraddon.munitions.EarthPenetratorOps.arm(arrow);
                    BreadMissileVsSafety.clearInGround(arrow);
                    return null;
                }
                if (aam) return "aam_voxel_contact";
                if (agm1) return "agm1_voxel_contact";
                if (agm2) return "agm2_voxel_contact";
                if (className.contains("groundmissile")) return "vls_voxel_contact";
                return "ship_voxel_contact";
            }
            boolean decoyCommitted = aam
                    && com.yourname.radaraddon.guidance.aam.CountermeasureCloud.isCommitted(missile);
            if (sid != 0L && !ShipAimContact.isArmorPiercing(missile) && !decoyCommitted) {
                double radius = missile instanceof com.yourname.radaraddon.fleet.SpikeTvguidedEntity ? 2.0
                        : aam ? 5.0 : (className.contains("groundmissile") ? 4.0 : 6.0);
                double gate = radius + Math.max(8.0, vel.length() * 2.0 + 2.0);
                Vec3 closest = distAim <= gate ? ShipAimContact.proximityPoint(sl, missile, sid, radius) : null;
                if (closest != null) {
                    // TC-1: the fuze judges the whole prev->next segment, but the round used to burst where it stood,
                    // up to one tick of flight (10-14 blocks) short of the closest approach: he_anchor_proximity 6-15
                    // blocks off the hull, no-dose (log 11-02). Burst at the closest approach, as IR / PlayerAirFuze do.
                    missile.setPos(closest.x, closest.y, closest.z);
                    return aam ? "aam_anchor_proximity" : "he_anchor_proximity";
                }
                // Measured RF guidance intentionally has no ShipAimAnchor. Keep its normal 5 m fuze functional
                // without feeding physical hull coordinates back into the seeker or changing BAL1's AI-only rules.
                if (aam && distAim <= gate && AamKind.fromEntity(missile).isRadar()
                        && RadarGuidanceLink.managed(missile)) {
                    Vec3 hullClosest = ShipAimContact.hullProximityPoint(sl, missile, sid, radius);
                    if (hullClosest != null) {
                        missile.setPos(hullClosest.x, hullClosest.y, hullClosest.z);
                        return "aam_radar_hull_proximity";
                    }
                }
                // BAL1: a player's AAM at a live campaign aircraft also bursts on the real hull (the anchor is one voxel).
                if (aam && distAim <= gate
                        && com.yourname.radaraddon.campaign.PlayerAirFuze.hullPass(sl, missile, sid)) {
                    return "aam_hull_proximity";
                }
                if (VS2ReflectionHelper.getLoadedShipById(sl, sid) == null && distAim <= radius) {
                    return "unloaded_target_fallback";
                }
            }
            boolean aiFox2 = missile.getPersistentData().getBoolean("ai_controlled")
                    && AamKind.fromEntity(missile) == AamKind.IR_FOX2;
            if (aiFox2 && sid != 0L && !decoyCommitted) {
                Vec3 old = new Vec3(missile.xo, missile.yo, missile.zo);
                Vec3 nxt = pos.add(vel);
                Vec3 ab = nxt.subtract(old);
                double lenSq = ab.lengthSqr();
                Vec3 closest = old;
                if (lenSq > 1.0e-12) {
                    double t = impactAim.subtract(old).dot(ab) / lenSq;
                    t = Math.max(0.0, Math.min(1.0, t));
                    closest = old.add(ab.scale(t));
                }
                double miss = closest.distanceTo(impactAim);
                Vec3 toAim = impactAim.subtract(pos);
                double closing = 1.0;
                if (vel.lengthSqr() > 1.0e-8 && toAim.lengthSqr() > 1.0e-8) {
                    closing = vel.normalize().dot(toAim.normalize());
                }
                if (miss <= 24.0 || (closing < 0.0 && distAim <= 48.0)) {
                    return "aam_fox2_proximity";
                }
            }
        }

        GuidanceMode mode = GuidanceMode.fromString(missile.getPersistentData().getString("radaraddon_guidance"));

        long passId = missile.getPersistentData().getLong("target_ship");
        if (passId == 0L) passId = missile.getPersistentData().getLong("ai_target_ship");
        boolean shaping = com.yourname.radaraddon.fleet.FleetRadarGuidance.acquiring(missile)
                || (profile.topAttack() && horiz > 90.0)
                || AgmSeaSkim.cruise(missile, horiz)
                || (className.contains("groundmissile") && fadongji < 40 && vel.y > 0.15);
        if (com.yourname.radaraddon.guidance.AamPassGate.suppress(
                missile, impactAim, targetVelMps, shaping, passId)) {
            com.yourname.radaraddon.flight.FlightPublisher.hold(missile);
            return null;
        }
        if (com.yourname.radaraddon.guidance.SurfacePassGate.suppress(
                missile, impactAim, targetVelMps, shaping, passId)) {
            com.yourname.radaraddon.flight.FlightPublisher.hold(missile);
            return null;
        }
        if (AamKind.fromEntity(missile).isAam()) {
            Vec3 los = impactAim.subtract(pos);
            double losLen = los.length();
            double losRad = 0.0;
            if (vel.lengthSqr() > 1.0e-8 && losLen > 1.0e-6) {
                double dot = Math.max(-1.0, Math.min(1.0, vel.normalize().dot(los.normalize())));
                losRad = Math.acos(dot);
            }
            double gateG = MissileDynamics.availableG(missile, profile, vel.length(), terminalPhase,
                    com.yourname.radaraddon.guidance.SeekerGLimit.isAi(missile));
            if (!com.yourname.radaraddon.guidance.AamRecover.allow(losRad,
                    com.yourname.radaraddon.guidance.SeekerGLimit.overshootRad(
                            com.yourname.radaraddon.guidance.SeekerGLimit.isAi(missile)),
                    vel.length(), gateG, losLen)) {
                com.yourname.radaraddon.guidance.aam.RadarFlightDiagnostics.controlExit(
                        missile, "recover_rejected", passId, pos, vel, impactAim, targetVelMps,
                        losRad, com.yourname.radaraddon.guidance.SeekerGLimit.overshootRad(
                                com.yourname.radaraddon.guidance.SeekerGLimit.isAi(missile)), gateG);
                com.yourname.radaraddon.guidance.SeekerGLimit.markOvershoot(missile);
                com.yourname.radaraddon.flight.FlightPublisher.hold(missile);
                return null;
            }
        }

        if (com.yourname.radaraddon.fleet.FleetRound.of(missile) != null) {
            // ONX-1: a floor / non-finite aim is no target; keep the last fresh command (or hold) instead of turning to it.
            if (!com.yourname.radaraddon.fleet.FleetAimPoint.plausible(impactAim.x, impactAim.y, impactAim.z,
                    missile.level().getMinBuildHeight())) {
                com.yourname.radaraddon.fleet.FleetRadarGuidance.continueCommand(missile);
                return null;
            }
            com.yourname.radaraddon.fleet.FleetRadarGuidance.steer(missile, impactAim, targetVelMps);
            return null;
        }

        double horizToCenter = horiz;
        double relAlt = pos.y - centerPos.y;

        if (profile.topAttack()) {
            final double cruiseAlt = 45.0;
            final double diveHoriz = 90.0;
            if (horizToCenter > diveHoriz && relAlt < cruiseAlt - 5.0) {
                Vec3 h = new Vec3(centerPos.x - pos.x, 0, centerPos.z - pos.z);
                Vec3 climbDir = h.lengthSqr() > 0.001
                        ? h.normalize().add(0, 0.55, 0).normalize()
                        : new Vec3(0, 1, 0);
                applyAngularSteer(missile, vel, speed, climbDir, profile, horizToCenter);
                return null;
            }
            if (horizToCenter > diveHoriz) {
                Vec3 h = new Vec3(centerPos.x - pos.x, 0, centerPos.z - pos.z);
                Vec3 cruiseDir = h.lengthSqr() > 0.001 ? h.normalize() : vel.normalize();
                double yErr = (centerPos.y + cruiseAlt) - pos.y;
                cruiseDir = new Vec3(cruiseDir.x, Math.max(-0.15, Math.min(0.25, yErr * 0.02)), cruiseDir.z).normalize();
                applyAngularSteer(missile, vel, speed, cruiseDir, profile, horizToCenter);
                return null;
            }
            Vec3 diveDir = impactAim.subtract(pos);
            if (diveDir.lengthSqr() < 1.0e-6) return null;
            applyAngularSteer(missile, vel, speed, diveDir.normalize(), profile, distAim);
            return null;
        }

        if (agm1) {
            boolean cruiseNow = AgmSeaSkim.cruise(missile, horizToCenter);
            double gNow = MissileDynamics.availableG(missile, profile, speed, !cruiseNow,
                    com.yourname.radaraddon.guidance.SeekerGLimit.isAi(missile));
        }
        if (AgmSeaSkim.cruise(missile, horizToCenter) && missile.level() instanceof ServerLevel skimLevel) {
            Vec3 cruiseAim = AgmSeaSkim.cruiseAim(skimLevel, missile, pos, centerPos);
            Vec3 cruiseDir = AgmSeaSkim.cruiseDir(pos, vel, cruiseAim);
            if (cruiseDir.lengthSqr() < 1.0e-8) return null;
            applyAngularSteer(missile, vel, speed, cruiseDir, profile, horizToCenter);
            return null;
        }

        // 纯追踪 / 末段：朝当前落点。空空只在 6 格内切追踪，避免 14 格就开始拧头过靶。
        double pursuitR = AamKind.fromEntity(missile).isAam() ? 6.0 : TERMINAL_PURSUIT_RANGE;
        if (mode == GuidanceMode.PURSUIT || distAim < pursuitR) {
            Vec3 toAim = impactAim.subtract(pos);
            if (toAim.lengthSqr() < 0.0001) return null;
            applyAngularSteer(missile, vel, speed, toAim.normalize(), profile, distAim);
            PREV_TARGET_VEL_MPS.put(missile.getUUID(), targetVelMps);
            return null;
        }

        // PN / APN：视线角速度制导 + 中段碰撞三角混合（提前量更明显）
        if (mode.usesProNav()) {
            double speedMps = Math.max(speed * 20.0, 15.0);
            Vec3 intercept = computeInterceptPoint(pos, speedMps, impactAim, targetVelMps);
            Vec3 prevVt = PREV_TARGET_VEL_MPS.get(missile.getUUID());
            ProportionalNavCmd cmd = ProportionalNav.compute(
                    pos, vel, impactAim, targetVelMps, prevVt,
                    mode == GuidanceMode.APN, intercept);
            if (com.yourname.radaraddon.guidance.SeekerBrain.enabled()) {
                AamKind gk = AamKind.fromEntity(missile);
                boolean termG = distAim <= MissileSeekerRuntime.TERMINAL_RANGE;
                double gMax = MissileDynamics.availableG(
                        missile, profile, speed, termG,
                        com.yourname.radaraddon.guidance.SeekerGLimit.isAi(missile));
                boolean sat = com.yourname.radaraddon.guidance.SeekerGLimit.saturated(cmd, gMax);
                cmd = com.yourname.radaraddon.guidance.SeekerGLimit.clamp(cmd, speed, gMax);
                com.yourname.radaraddon.guidance.SeekerBrain.markG(missile, sat);
            }
            PREV_TARGET_VEL_MPS.put(missile.getUUID(), targetVelMps);

            if (fadongji % 20 == 0) {
                RadarAddonMod.LOGGER.info(
                        "[ProNav] {} mode={} dist={} closing={} omega={} leadAhead={} a=({},{},{})",
                        missile.getType().toShortString(), mode.shortLabel(),
                        fmt(distAim), fmt(cmd.closingMps()), fmt(cmd.omegaRadPerSec()), fmt(cmd.leadAhead()),
                        fmt(cmd.accelMps2().x), fmt(cmd.accelMps2().y), fmt(cmd.accelMps2().z));
            }
            applyAngularSteer(missile, vel, speed, cmd.desiredDir(), profile, distAim);
            return null;
        }

        // 兜底：旧碰撞三角
        double speedMps = Math.max(speed * 20.0, 15.0);
        Vec3 aimPos = computeInterceptPoint(pos, speedMps, impactAim, targetVelMps);
        Vec3 toAim = aimPos.subtract(pos);
        if (toAim.lengthSqr() < 1.0 || (vel.dot(toAim) < 0 && distAim < 80)) {
            aimPos = impactAim;
            toAim = aimPos.subtract(pos);
        }
        if (toAim.lengthSqr() < 0.0001) return null;
        applyAngularSteer(missile, vel, speed, toAim.normalize(), profile, distAim);
        return null;
    }

    private static boolean isInvalidVec(Vec3 v) {
        return v == null || Double.isNaN(v.x) || Double.isNaN(v.y) || Double.isNaN(v.z)
                || Double.isInfinite(v.x) || Double.isInfinite(v.y) || Double.isInfinite(v.z);
    }

    /**
     * 统一舵权：MGS 与生物目标 trail 都进入同一个角速度/能量执行器。
     */
    private static void applyAngularSteer(Entity missile, Vec3 vel, double speed,
                                          Vec3 desiredDir, MissileFlightProfile profile, double distAim) {
        if (missile != null && missile.getClass().getSimpleName().toLowerCase().contains("cruise")) {
            com.yourname.radaraddon.client.AgentDebugLog.emit("D", "MissileGuidanceSystem.applyAngularSteer", "steerCruise",
                    "{\"deg\":" + String.format(java.util.Locale.ROOT, "%.2f", profile.maxTurnDegPerTick())
                            + ",\"mul\":" + String.format(java.util.Locale.ROOT, "%.2f",
                            com.yourname.radaraddon.munition.MissileBurnout.turnScale(missile)) + "}", false);
        }
        boolean terminal = AamKind.fromEntity(missile).isAam()
                && MissileSeekerRuntime.get(missile.getUUID()).phase == SeekerPhase.TERMINAL;
        com.yourname.radaraddon.flight.FlightPublisher.steer(missile, desiredDir, profile, terminal, distAim);
    }

    /**
     * 常速导弹二次拦截点。{@code missileSpeed} 与 {@code targetVel} 须同单位（通常块/秒），
     * 时间上限 {@link #LEAD_MAX_SECONDS} 秒。
     */
    public static Vec3 computeInterceptPoint(Vec3 missilePos, double missileSpeed, Vec3 targetPos, Vec3 targetVel) {
        Vec3 r = targetPos.subtract(missilePos);
        double dist = r.length();
        if (dist < 0.001) return targetPos;

        double a = targetVel.dot(targetVel) - missileSpeed * missileSpeed;
        double b = 2.0 * targetVel.dot(r);
        double c = r.dot(r);

        double t = -1.0;
        if (Math.abs(a) < 1.0e-6) {
            if (Math.abs(b) > 1.0e-6) t = -c / b;
        } else {
            double disc = b * b - 4.0 * a * c;
            if (disc >= 0.0) {
                double sqrt = Math.sqrt(disc);
                double t1 = (-b - sqrt) / (2.0 * a);
                double t2 = (-b + sqrt) / (2.0 * a);
                if (t1 > 0.05 && t2 > 0.05) t = Math.min(t1, t2);
                else if (t1 > 0.05) t = t1;
                else if (t2 > 0.05) t = t2;
            }
        }

        if (t < 0.0) {
            // 无实根：闭合速度近似
            Vec3 losDir = r.scale(1.0 / dist);
            double closing = missileSpeed - targetVel.dot(losDir);
            if (closing < 0.75) closing = 0.75;
            t = dist / closing;
        }

        t = Math.min(Math.max(t, 0.0), LEAD_MAX_SECONDS);
        return targetPos.add(targetVel.scale(t));
    }

    private static boolean isBreadModMissile(Entity e) {
        if (e == null || !BreadMissileVsSafety.isRadaraddonEntity(e)) return false;
        if (BreadMissileVsSafety.isFlameProjectile(e) || BreadMissileVsSafety.isDecoyProjectile(e)) return false;
        if (e instanceof com.yourname.radaraddon.ordnance.OrdinanceMissileEntity) return false;
        String n = e.getClass().getName().toLowerCase();
        return n.contains("missile") || n.contains("rocket") || n.contains("tanshe")
                || n.contains("agm") || n.contains("cruise") || n.contains("jdam")
                || n.contains("bomb") || n.contains("torpedo");
    }

    private static Player findNearestLockingPlayer(ServerLevel level, Entity missile, double range) {
        Player nearest = null;
        double nearestDist = range * range;
        Vec3 pos = missile.position();
        for (Player p : level.players()) {
            if (!p.getPersistentData().contains("locked_ship")) continue;
            double d = p.distanceToSqr(pos);
            if (d < nearestDist) {
                nearestDist = d;
                nearest = p;
            }
        }
        return nearest;
    }

}
