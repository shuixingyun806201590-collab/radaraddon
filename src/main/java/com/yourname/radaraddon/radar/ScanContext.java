package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.RadarSeaMask;
import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.sensor.RadarQuery;
import com.yourname.radaraddon.sensor.SensorMath;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.wingman.LoyalWingmanEntity;
import com.yourname.radaraddon.wingman.WingmanSensorTick;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 一次扫描的环境 + 天线几何。搜索/火控/机载各自的 RCS、锁定、干扰仍走原循环。
 */
public final class ScanContext {

    public final ServerLevel level;
    public final BlockPos radarBlock;
    public final Vec3 origin;
    public final long ownShipId;
    public final int seaLevel;
    public final RadarBand band;
    public final double headingDeg;
    public final double pitchDeg;
    public final double halfAngleDeg;
    public final double halfElDeg;
    public final double elBelowDeg;
    public final byte elPattern;
    public final double maxRange;
    public boolean closeAirborneHulls;
    public final Vec3 beamDir;
    public final boolean physicalAntenna;
    public final boolean dishBound;
    public final boolean rotatingBeam;
    @Nullable
    public final BlockPos antennaBlock;
    public final boolean feedOk;
    public final int aperture;
    /** 孔径算出的物理半角（PPI/波束线框）；RWS 探测半角是扫线 dwell。 */
    public final float physicalHalfDeg;
    /** 上一拍天线朝向；RWS 用扫过的弧补 dwell。 */
    public final float prevHeadingDeg;
    public float freqGhz = 0f;
    public float apertureEff = 9f;
    public float feedHpbw = RadarFeedOps.DEFAULT_HPBW;
    public int apW = 1;
    public int apH = 1;
    /** 机载相干积累增益，见 {@link RadarQuery#procGain}。 */
    public double procGain = 1.0;
    /** 机载 AESA 多重 PRF，见 {@link RadarQuery#multiPrf}。 */
    public boolean multiPrf;
    public double referenceRangeM;
    public double measurementPrecision = 1.0;
    public long measurementKey;
    public Vec3 observerVelocity = Vec3.ZERO;
    /**
     * ALT-1：机载观测者的 HUD 高度（米，{@link RadarAltitude#shipAltM}）。只有 {@link #forAirborne} 写；
     * 地面 / 舰载 / ECS / 僚机保持 NaN，内核对它们不加高度增益。
     */
    public double observerAltM = Double.NaN;

    /** CHL / WT 搜索灯半角（度）。孔径更大也不把 RWS 做成全向。 */
    public static final float SEARCH_DWELL_HALF = 8.0f;
    /** Ship STT pencil (matches dish FOV, not a 180° flood). */
    public static final float STT_HALF = 8.0f;
    /** After dropping a lock, stare around the last heading instead of flooding. */
    public static final float STT_REACQ_HALF = 22.0f;
    /** 2D air-search csc² fan: up from boresight. */
    public static final float SEARCH_FAN_UP = 42.0f;
    /** Slightly below boresight so a level dish still grazes the sea. */
    public static final float SEARCH_FAN_DOWN = 5.0f;
    /** Airborne TWS/RWS: poor look-down unless the airframe pitches. */
    public static final float AIR_TWS_EL_UP = 12.0f;
    public static final float AIR_TWS_EL_DOWN = 6.0f;
    public static final float AIR_SCR_EL_UP = 14.0f;
    public static final float AIR_SCR_EL_DOWN = 8.0f;
    public static final float AIR_STT_EL = 8.0f;
    /** AESA 电扫俯仰行：比机械天线的 TWS 俯仰覆盖宽。 */
    public static final float AESA_TWS_EL_UP = 20.0f;
    public static final float AESA_TWS_EL_DOWN = 15.0f;

    private ScanContext(ServerLevel level, BlockPos radarBlock, Vec3 origin, long ownShipId, int seaLevel,
                        RadarBand band, double headingDeg, double halfAngleDeg, double maxRange,
                        Vec3 beamDir, boolean physicalAntenna, boolean dishBound, boolean rotatingBeam,
                        @Nullable BlockPos antennaBlock, boolean feedOk, int aperture, float physicalHalfDeg) {
        this(level, radarBlock, origin, ownShipId, seaLevel, band, headingDeg, halfAngleDeg, maxRange,
                beamDir, physicalAntenna, dishBound, rotatingBeam, antennaBlock, feedOk, aperture,
                physicalHalfDeg, Float.NaN, SEARCH_FAN_UP, SEARCH_FAN_DOWN, RadarQuery.EL_FAN);
    }

    private ScanContext(ServerLevel level, BlockPos radarBlock, Vec3 origin, long ownShipId, int seaLevel,
                        RadarBand band, double headingDeg, double halfAngleDeg, double maxRange,
                        Vec3 beamDir, boolean physicalAntenna, boolean dishBound, boolean rotatingBeam,
                        @Nullable BlockPos antennaBlock, boolean feedOk, int aperture, float physicalHalfDeg,
                        float prevHeadingDeg) {
        this(level, radarBlock, origin, ownShipId, seaLevel, band, headingDeg, halfAngleDeg, maxRange,
                beamDir, physicalAntenna, dishBound, rotatingBeam, antennaBlock, feedOk, aperture,
                physicalHalfDeg, prevHeadingDeg, SEARCH_FAN_UP, SEARCH_FAN_DOWN, RadarQuery.EL_FAN);
    }

    private ScanContext(ServerLevel level, BlockPos radarBlock, Vec3 origin, long ownShipId, int seaLevel,
                        RadarBand band, double headingDeg, double halfAngleDeg, double maxRange,
                        Vec3 beamDir, boolean physicalAntenna, boolean dishBound, boolean rotatingBeam,
                        @Nullable BlockPos antennaBlock, boolean feedOk, int aperture, float physicalHalfDeg,
                        float prevHeadingDeg, double halfElDeg, double elBelowDeg, byte elPattern) {
        this.level = level;
        this.radarBlock = radarBlock;
        this.origin = origin;
        this.ownShipId = ownShipId;
        this.seaLevel = seaLevel;
        this.band = band;
        this.headingDeg = headingDeg;
        this.halfAngleDeg = halfAngleDeg;
        this.maxRange = maxRange;
        this.beamDir = beamDir;
        this.pitchDeg = pitchOf(beamDir);
        this.halfElDeg = halfElDeg;
        this.elBelowDeg = elBelowDeg;
        this.elPattern = elPattern;
        this.physicalAntenna = physicalAntenna;
        this.dishBound = dishBound;
        this.rotatingBeam = rotatingBeam;
        this.antennaBlock = antennaBlock;
        this.feedOk = feedOk;
        this.aperture = Math.max(1, aperture);
        this.physicalHalfDeg = physicalHalfDeg;
        this.prevHeadingDeg = prevHeadingDeg;
    }

    /** ECS uses the physical dish and feed. No virtual fallback beam or range. */
    public static ScanContext forEcs(ServerLevel level, BlockPos pos, RadarAntennaBlockEntity ant,
                                    int displayRange, float previousHeading) {
        Vec3 origin = ant.feedWorldPos();
        Vec3 beam = ant.viewVectorWorld();
        RadarBand band = RadarBand.fromGHz(ant.feedGhz());
        float physicalHalf = ant.searchHalfDeg(band);
        return stampRf(new ScanContext(level, pos, origin, ownShipId(level, pos),
                RadarSeaMask.seaLevel(level, origin), band, headingOf(beam),
                RadarWaveQuality.dwellHalf(physicalHalf), Math.min(displayRange, ant.detectRange()), beam,
                true, true, true, ant.getBlockPos(), true, ant.apertureBlocks(), physicalHalf,
                previousHeading, SEARCH_FAN_UP, SEARCH_FAN_DOWN, RadarQuery.EL_FAN),
                ant, ant.feedGhz(), (float) ant.effectiveArea());
    }

    public static ScanContext forSearch(RadarSetHost be, ServerLevel level, BlockPos pos) {
        long shipId = ownShipId(level, pos);
        Vec3 fallback = VsShipCache.getBlockWorldPos(level, pos);
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, pos);
        Vec3 origin = fallback;
        BlockPos antPos = null;
        boolean dish = false;
        boolean feedOk = false;
        int aperture = 1;
        float physHalf = 40f;
        RadarSetState set = be.radarSet();
        double range = set.searchRadius;
        float freqGhz = com.yourname.radaraddon.radar.RadarFeedOps.DEFAULT_GHZ;
        float aEff = 1f;
        if (ant != null) {
            antPos = ant.getBlockPos();
            dish = ant.crewOperational();
            feedOk = ant.hasFeed();
            aperture = ant.apertureBlocks();
            physHalf = ant.searchHalfDeg(be.getRadarBand());
            origin = feedOk ? ant.feedWorldPos() : VsShipCache.getBlockWorldPos(level, ant.getBlockPos());
            freqGhz = ant.feedGhz();
            aEff = (float) Math.max(1, ant.apertureBlocks());
            if (feedOk) {
                range = Math.min(range, ant.detectRange());
            } else {
                range = CombatRangeConfig.SEARCH_MIN_EFFECTIVE;
            }
        } else {
            range = CombatRangeConfig.SEARCH_MIN_EFFECTIVE;
        }
        origin = sanitizeOrigin(level, pos, origin);
        boolean dishBound = dish && feedOk;
        int sea = RadarSeaMask.seaLevel(level, origin);
        boolean tws = set.tws;
        if (tws) {
            double heading = set.sectorCtr;
            Vec3 face = ant != null ? ant.viewVectorWorld() : headingToDir(heading);
            Vec3 beam = dirFromHeadingPitch(heading, pitchOf(face));
            return stampRf(new ScanContext(level, pos, origin, shipId, sea, be.getRadarBand(), heading,
                    set.sectorHalf, range, beam,
                    false, dishBound, false, antPos, feedOk, aperture, physHalf,
                    be.peekLastScanHeading(), SEARCH_FAN_UP, SEARCH_FAN_DOWN, RadarQuery.EL_FAN),
                    ant, freqGhz, aEff);
        }
        if (dishBound) {
            Vec3 beam = ant.viewVectorWorld();
            double heading = headingOf(beam);
            double half = RadarWaveQuality.dwellHalf(physHalf);
            return stampRf(new ScanContext(level, pos, origin, shipId, sea, be.getRadarBand(), heading,
                    half, range, beam,
                    true, true, true, antPos, true, aperture, physHalf,
                    be.peekLastScanHeading(), SEARCH_FAN_UP, SEARCH_FAN_DOWN, RadarQuery.EL_FAN),
                    ant, freqGhz, aEff);
        }
        double heading = RadarAntennaMotion.spinHeading(level.getGameTime());
        return stampRf(new ScanContext(level, pos, origin, shipId, sea, be.getRadarBand(), heading,
                SEARCH_DWELL_HALF, range, headingToDir(heading),
                false, false, true, antPos, feedOk, aperture, physHalf,
                be.peekLastScanHeading(), SEARCH_FAN_UP, SEARCH_FAN_DOWN, RadarQuery.EL_FAN),
                ant, freqGhz, aEff);
    }

    public static ScanContext forTracking(TrackingRadarBlockEntity be, ServerLevel level, BlockPos pos) {
        long shipId = ownShipId(level, pos);
        Vec3 fallback = VsShipCache.getBlockWorldPos(level, pos);
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, pos);
        Vec3 origin = fallback;
        BlockPos antPos = null;
        boolean dish = false;
        boolean feedOk = false;
        int aperture = 1;
        float physHalf = 12f;
        if (ant != null) {
            origin = ant.hasFeed() ? ant.feedWorldPos() : VsShipCache.getBlockWorldPos(level, ant.getBlockPos());
            antPos = ant.getBlockPos();
            dish = ant.crewOperational();
            feedOk = ant.hasFeed();
            aperture = ant.apertureBlocks();
            physHalf = ant.searchHalfDeg(be.getRadarBand());
        }
        float freqGhz = ant != null ? ant.feedGhz() : com.yourname.radaraddon.radar.RadarFeedOps.DEFAULT_GHZ;
        float aEff = ant != null ? (float) Math.max(1, ant.apertureBlocks()) : 1f;
        origin = sanitizeOrigin(level, pos, origin);
        int sea = RadarSeaMask.seaLevel(level, origin);
        Vec3 beam = ant != null ? ant.viewVectorWorld() : headingToDir(ant != null ? ant.headingDegWorld() : be.getAntennaAngle());
        double heading = headingOf(beam);
        boolean locked = be.isLocked() && be.getLockedShipId() != 0L;
        if (locked) {
            var opt = VsShipCache.get(level, be.getLockedShipId());
            if (opt.isPresent() && opt.get().pos() != null) {
                Vec3 to = opt.get().pos().subtract(origin);
                if (to.lengthSqr() > 1e-8) {
                    beam = to.normalize();
                    heading = headingOf(beam);
                }
            }
        }
        double reacq = be.hasDegradedCue() ? 12.0 : STT_REACQ_HALF;
        double half = locked
                ? Math.max(5.0, Math.min(physHalf, STT_HALF))
                : reacq;
        double el = locked ? half : Math.max(half, 14.0);
        return stampRf(new ScanContext(level, pos, origin, shipId, sea, be.getRadarBand(), heading,
                half, be.getLockRange(), beam,
                false, dish, false, antPos, feedOk, aperture, physHalf,
                Float.NaN, el, el, RadarQuery.EL_PENCIL), ant, freqGhz, aEff);
    }

    public static ScanContext forAirborne(AirborneRadarBlockEntity be, ServerLevel level, BlockPos pos) {
        AesaArrayBlockEntity aesa = AntennaIndex.findAesaForConsole(level, pos);
        ScanContext ctx = aesa != null ? forAirborneAesa(be, level, pos, aesa) : forAirborneMechanical(be, level, pos);
        if (ctx != null) {
            ctx.observerAltM = RadarAltitude.shipAltM(level, pos, ctx.origin);
            ctx.referenceRangeM = 10_000.0;
            ctx.measurementKey = pos.asLong() ^ Long.rotateLeft(ctx.antennaBlock == null ? 0L : ctx.antennaBlock.asLong(), 23)
                    ^ SensorPlatform.dimKey(level) ^ be.getRadarReceiverKey() ^ 0x4152524144415233L
                    ^ Long.rotateLeft(aesa != null && aesa.radarProfile() != null ? aesa.radarProfile().id : 1, 41);
            ctx.observerVelocity = VsShipCache.get(level, ctx.ownShipId).map(s -> s.vel()).orElse(Vec3.ZERO);
        }
        return ctx;
    }

    /** Synthetic airborne query from a wingman nose — no world BE tick. */
    public static ScanContext forWingman(ServerLevel level, LoyalWingmanEntity wm, long ownShipId, Vec3 origin) {
        return forWingman(level, wm, ownShipId, origin, AirborneRadarProfile.AESA, null, 0L);
    }

    public static ScanContext forWingman(ServerLevel level, LoyalWingmanEntity wm, long ownShipId, Vec3 origin,
                                         AirborneRadarProfile fit, BlockPos antennaPos, long receiverKey) {
        AirborneRadarProfile profile = fit != null ? fit : AirborneRadarProfile.AESA;
        Vec3 o = origin != null ? origin : (wm != null ? wm.position() : Vec3.ZERO);
        int sea = RadarSeaMask.seaLevel(level, o);
        Vec3 beam = wm != null ? com.yourname.radaraddon.wingman.WingmanFlight.fromYawPitch(wm.yaw, wm.pitch)
                : headingToDir(0);
        BlockPos pos = wm != null ? wm.blockPosition() : BlockPos.ZERO;
        double range = RadarQueryWindow.forReceiver(level, o, WingmanSensorTick.RANGE);
        ScanContext ctx = profileRf(new ScanContext(level, pos, o, ownShipId, sea, RadarBand.X, headingOf(beam),
                Math.min(WingmanSensorTick.AZ_HALF, profile.maxAzHalf), range, beam,
                true, true, false, antennaPos, true, 9, WingmanSensorTick.AZ_HALF,
                Float.NaN, Math.min(WingmanSensorTick.EL_HALF, profile.maxElHalf),
                Math.min(WingmanSensorTick.EL_HALF, profile.maxElHalf), RadarQuery.EL_PENCIL), profile);
        ctx.referenceRangeM = WingmanSensorTick.RANGE;
        ctx.observerAltM = RadarAltitude.shipAltM(level, null, o);
        ctx.observerVelocity = wm != null ? wm.getDeltaMovement().scale(20.0) : Vec3.ZERO;
        long identity = wm == null ? ownShipId : wm.getUUID().getMostSignificantBits()
                ^ Long.rotateLeft(wm.getUUID().getLeastSignificantBits(), 23);
        ctx.measurementKey = identity ^ receiverKey ^ SensorPlatform.dimKey(level)
                ^ Long.rotateLeft(antennaPos == null ? 0L : antennaPos.asLong(), 17)
                ^ Long.rotateLeft(profile.id, 41) ^ 0x57494e474d414e33L;
        if (ctx.measurementKey == 0L) ctx.measurementKey = 1L;
        if (wm != null) {
            long[] host = ctx.ownIds();
            ctx.ownIds = java.util.Arrays.copyOf(host, host.length + 1);
            ctx.ownIds[host.length] = com.yourname.radaraddon.wingman.WingmanContactRegistry.idOf(wm.getUUID());
        }
        return ctx;
    }

    private static ScanContext forAirborneAesa(AirborneRadarBlockEntity be, ServerLevel level, BlockPos pos,
                                               AesaArrayBlockEntity aesa) {
        AirborneRadarProfile profile = aesa.radarProfile();
        if (profile == null) profile = AirborneRadarProfile.AESA;
        long shipId = ownShipId(level, pos);
        Vec3 origin = sanitizeOrigin(level, pos, aesa.worldCenter());
        // 搜索锥钉在阵面法向上。steered 已经含扫描偏角，再叠加一次会扫到阵面侧后方。
        Vec3 bore = aesa.boresightWorld();
        if (bore.lengthSqr() < 1e-8) bore = headingToDir(aesa.headingDeg());
        else bore = bore.normalize();
        double heading = aesa.headingDeg();
        BlockPos antPos = aesa.getBlockPos();
        int sea = RadarSeaMask.seaLevel(level, origin);
        double queryWindow = RadarQueryWindow.forReceiver(level, origin, 10_000.0);
        boolean scr = be.getMode() == AirborneRadarBlockEntity.AirborneMode.SCR;
        boolean stt = be.getMode() == AirborneRadarBlockEntity.AirborneMode.STT;
        if (stt) {
            Vec3 beam = bore;
            long lock = be.getPrimaryRadarLockId();
            if (lock != 0L) {
                Vec3 observed = be.getObservedTargetPosition(lock);
                if (observed != null) {
                    Vec3 to = observed.subtract(origin);
                    if (to.lengthSqr() > 1e-8) {
                        Vec3 n = to.normalize();
                        double azOff = Math.abs(normalizeAngle(headingOf(n) - headingOf(bore)));
                        double elOff = Math.abs(pitchOf(n) - pitchOf(bore));
                        if (azOff <= profile.maxAzHalf && elOff <= profile.maxElHalf) beam = n;
                    }
                }
            }
            heading = headingOf(beam);
            return profileRf(new ScanContext(level, pos, origin, shipId, sea, RadarBand.X, heading,
                    Math.min(AesaArrayBlockEntity.STT_HALF, profile.maxAzHalf), queryWindow, beam,
                    true, true, false, antPos, true, 9, AesaArrayBlockEntity.STT_HALF,
                    Float.NaN, Math.min(AIR_STT_EL, profile.maxElHalf), Math.min(AIR_STT_EL, profile.maxElHalf),
                    RadarQuery.EL_PENCIL), profile);
        }
        if (scr) {
            double yawOff = normalizeAngle(be.getScrScanAngle() - heading);
            yawOff = Mth.clamp(yawOff, -profile.maxAzHalf, profile.maxAzHalf);
            double pitchLimit = Math.min(AesaArrayBlockEntity.GIMBAL_MAX, profile.maxElHalf);
            double pitch = Mth.clamp(be.getScrScanEl(), -pitchLimit, pitchLimit);
            Vec3 beam = steer(bore, yawOff, pitch);
            return profileRf(new ScanContext(level, pos, origin, shipId, sea, RadarBand.X, headingOf(beam),
                    Math.min(AesaArrayBlockEntity.SCR_HALF, profile.maxAzHalf), queryWindow, beam,
                    true, true, false, antPos, true, 9, AesaArrayBlockEntity.SCR_HALF,
                    Float.NaN, Math.min(AIR_SCR_EL_UP, profile.maxElHalf), Math.min(AIR_SCR_EL_DOWN, profile.maxElHalf),
                    RadarQuery.EL_PENCIL), profile);
        }
        return profileRf(new ScanContext(level, pos, origin, shipId, sea, RadarBand.X, heading,
                profile.maxAzHalf, queryWindow, bore,
                false, true, false, antPos, true, 9, profile.maxAzHalf,
                Float.NaN, profile.maxElHalf, profile.maxElHalf, RadarQuery.EL_PENCIL), profile);
    }

    private static ScanContext profileRf(ScanContext ctx, AirborneRadarProfile profile) {
        ctx.closeAirborneHulls = true;
        ctx.procGain = profile.procGain;
        ctx.multiPrf = profile.multiPrf;
        ctx.measurementPrecision = profile.precision;
        return ctx;
    }

    /** 变换失败时 worldCenter 可能落在船坞 1e5+，搜索会把全世界判成超距。 */
    private static Vec3 sanitizeOrigin(ServerLevel level, BlockPos pos, Vec3 origin) {
        if (origin == null) return Vec3.atCenterOf(pos);
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (ship == null) return origin;
        Vec3 com = VS2ReflectionHelper.getShipPos(ship);
        if (com != null && origin.distanceToSqr(com) > 512.0 * 512.0) return com;
        return origin;
    }

    private static ScanContext forAirborneMechanical(AirborneRadarBlockEntity be, ServerLevel level, BlockPos pos) {
        long shipId = ownShipId(level, pos);
        Vec3 fallback = VsShipCache.getBlockWorldPos(level, pos);
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, pos);
        Vec3 origin = fallback;
        BlockPos antPos = null;
        boolean dish = false;
        boolean feedOk = false;
        int aperture = 1;
        float physHalf = 12f;
        RadarBand airBand = RadarBand.X;
        float freqGhz = RadarBand.bandCenterGhz(RadarBand.X);
        float aEff = 9f;
        double maxR;
        if (ant != null) {
            origin = ant.hasFeed() ? ant.feedWorldPos() : VsShipCache.getBlockWorldPos(level, ant.getBlockPos());
            antPos = ant.getBlockPos();
            dish = ant.crewOperational();
            feedOk = ant.hasFeed();
            aperture = ant.apertureBlocks();
            if (feedOk) {
                airBand = RadarBand.fromGHz(ant.feedGhz());
                freqGhz = ant.feedGhz();
                aEff = (float) Math.max(1, ant.apertureBlocks());
            }
            physHalf = ant.searchHalfDeg(airBand);
        }
        origin = sanitizeOrigin(level, pos, origin);
        maxR = RadarQueryWindow.forReceiver(level, origin, 10_000.0);
        int sea = RadarSeaMask.seaLevel(level, origin);
        boolean scr = be.getMode() == AirborneRadarBlockEntity.AirborneMode.SCR;
        boolean stt = be.getMode() == AirborneRadarBlockEntity.AirborneMode.STT;
        if (stt) {
            Vec3 beam = dish ? ant.viewVectorWorld() : headingToDir(be.getScrScanAngle());
            long lock = be.getPrimaryRadarLockId();
            if (lock != 0L) {
                Vec3 observed = be.getObservedTargetPosition(lock);
                if (observed != null) {
                    Vec3 to = observed.subtract(origin);
                    if (to.lengthSqr() > 1e-8) beam = to.normalize();
                }
            }
            double heading = headingOf(beam);
            return mechPd(stampRf(new ScanContext(level, pos, origin, shipId, sea, airBand, heading,
                    12.0, maxR, beam,
                    false, dish, false, antPos, feedOk, aperture, physHalf,
                    Float.NaN, AIR_STT_EL, AIR_STT_EL, RadarQuery.EL_PENCIL), ant, freqGhz, aEff));
        }
        if (scr) {
            double heading = be.getScrScanAngle();
            Vec3 face = ant != null ? ant.viewVectorWorld() : headingToDir(heading);
            Vec3 beam = dirFromHeadingPitch(heading, pitchOf(face));
            return mechPd(stampRf(new ScanContext(level, pos, origin, shipId, sea, airBand, heading,
                    20.0, maxR, beam,
                    false, dish, false, antPos, feedOk, aperture, physHalf,
                    Float.NaN, AIR_SCR_EL_UP, AIR_SCR_EL_DOWN, RadarQuery.EL_PENCIL), ant, freqGhz, aEff));
        }
        double heading = dish ? ant.headingDegWorld() : RadarAntennaMotion.spinHeading(level.getGameTime());
        Vec3 beam = dish ? ant.viewVectorWorld() : headingToDir(heading);
        double half = Math.max(5.0, Math.min(physHalf, SEARCH_DWELL_HALF));
        return mechPd(stampRf(new ScanContext(level, pos, origin, shipId, sea, airBand, heading,
                half, maxR, beam,
                dish, dish, true, antPos, feedOk, aperture, physHalf,
                be.peekLastScanHeading(), AIR_TWS_EL_UP, AIR_TWS_EL_DOWN, RadarQuery.EL_PENCIL), ant, freqGhz, aEff));
    }

    /**
     * AR-1 光栅驻留：同一部雷达（原点、射频、本机 id 不变），波束换成这一格的方向和半宽。
     * 扇格是瞬时一格，不是转盘扫过的弧。
     */
    public ScanContext withBeam(Vec3 beam, double halfAzDeg, double halfElDeg) {
        Vec3 b = beam == null || beam.lengthSqr() < 1e-12 ? beamDir : beam.normalize();
        ScanContext c = new ScanContext(level, radarBlock, origin, ownShipId, seaLevel, band, headingOf(b),
                halfAzDeg, maxRange, b, physicalAntenna, dishBound, false, antennaBlock, feedOk, aperture,
                physicalHalfDeg, Float.NaN, halfElDeg, halfElDeg, RadarQuery.EL_PENCIL);
        c.freqGhz = freqGhz;
        c.apertureEff = apertureEff;
        c.feedHpbw = feedHpbw;
        c.apW = apW;
        c.apH = apH;
        c.procGain = procGain;
        c.multiPrf = multiPrf;
        c.closeAirborneHulls = closeAirborneHulls;
        c.referenceRangeM = referenceRangeM;
        c.measurementPrecision = measurementPrecision;
        c.measurementKey = measurementKey;
        c.observerVelocity = observerVelocity;
        c.observerAltM = observerAltM;
        c.ownIds = ownIds;
        return c;
    }

    private static ScanContext mechPd(ScanContext ctx) {
        if (ctx != null) profileRf(ctx, AirborneRadarProfile.MECHANICAL_PD);
        return ctx;
    }

    private static ScanContext stampRf(ScanContext ctx, @Nullable RadarAntennaBlockEntity ant, float ghz, float aEff) {
        if (ctx == null) return null;
        ctx.freqGhz = ghz;
        ctx.apertureEff = Math.max(1f, aEff);
        if (ant != null) {
            ctx.feedHpbw = ant.feedHpbw();
            ctx.apW = ant.apertureW();
            ctx.apH = ant.apertureH();
        }
        return ctx;
    }

    public static Vec3 yawOffset(Vec3 dir, double yawDeg) {
        return steer(dir, yawDeg, 0);
    }

    /** Rotate a world boresight by electronic yaw/pitch in its own basis (follows VS roll). */
    public static Vec3 steer(Vec3 forward, double yawDeg, double pitchDeg) {
        if (forward == null || forward.lengthSqr() < 1e-12) return headingToDir(yawDeg);
        Vec3 f = forward.normalize();
        Vec3 refUp = new Vec3(0, 1, 0);
        Vec3 right = f.cross(refUp);
        if (right.lengthSqr() < 1e-8) {
            refUp = new Vec3(1, 0, 0);
            right = f.cross(refUp);
        }
        right = right.normalize();
        Vec3 up = right.cross(f).normalize();
        double yr = Math.toRadians(yawDeg);
        Vec3 f1 = f.scale(Math.cos(yr)).add(right.scale(Math.sin(yr)));
        if (f1.lengthSqr() < 1e-12) f1 = f;
        else f1 = f1.normalize();
        right = f1.cross(up);
        if (right.lengthSqr() < 1e-8) return f1;
        right = right.normalize();
        up = right.cross(f1).normalize();
        double pr = Math.toRadians(pitchDeg);
        Vec3 out = f1.scale(Math.cos(pr)).add(up.scale(Math.sin(pr)));
        return out.lengthSqr() < 1e-12 ? f1 : out.normalize();
    }

    public boolean searchFlooded() {
        return RadarSeaMask.isSearchRadarFlooded(level, origin);
    }

    public boolean targetVisible(Vec3 pos) {
        if (pos == null) return false;
        return pos.y >= seaLevel - RadarSeaMask.MAX_DEPTH_BELOW_SEA;
    }

    /** 搜索：山脊后仍可有弱回波；深阴影不算看见。 */
    public boolean rfDetect(Vec3 pos) {
        if (!targetVisible(pos)) return false;
        if (origin != null && (Math.abs(origin.x) > 1_000_000.0 || Math.abs(origin.z) > 1_000_000.0)) {
            return true;
        }
        return SensorRf.detect(level, origin, pos, SensorRf.lambdaOf(band));
    }

    /** 火控/机载锁定：需要更干净的视线。船坞坐标不要走世界 heightmap。 */
    public boolean rfLock(Vec3 pos) {
        if (!targetVisible(pos)) return false;
        if (origin != null && (Math.abs(origin.x) > 1_000_000.0 || Math.abs(origin.z) > 1_000_000.0)) {
            return true;
        }
        if (pos != null && (Math.abs(pos.x) > 1_000_000.0 || Math.abs(pos.z) > 1_000_000.0)) {
            return true;
        }
        return SensorRf.lock(level, origin, pos, SensorRf.lambdaOf(band));
    }

    /** 初次接手用搜索同款通视，避免 PPI 上有点却 rfLock 直接拒。 */
    public boolean rfAcquire(Vec3 pos) {
        return rfDetect(pos);
    }

    public boolean inRange(Vec3 pos) {
        if (pos == null) return false;
        return origin.distanceToSqr(pos) <= maxRange * maxRange;
    }

    public boolean inSector(Vec3 target) {
        if (target == null) return false;
        if (halfAngleDeg >= 179.0 && halfElDeg >= 80.0) return true;
        Vec3 to = target.subtract(origin);
        if (to.lengthSqr() < 1e-8) return true;
        double bearing = Math.toDegrees(Math.atan2(to.z, to.x));
        if (rotatingBeam && !Float.isNaN(prevHeadingDeg)) {
            if (!SensorMath.onSweptArc(bearing, prevHeadingDeg, headingDeg, halfAngleDeg)) return false;
        } else if (Math.abs(normalizeAngle(bearing - headingDeg)) > halfAngleDeg) {
            return false;
        }
        double el = SensorMath.elDeg(to.x, to.y, to.z);
        return SensorMath.inElevation(el, pitchDeg, halfElDeg, elBelowDeg);
    }

    public float headingForPacket() {
        return (float) headingDeg;
    }

    public static Vec3 headingToDir(double headingDeg) {
        return dirFromHeadingPitch(headingDeg, 0);
    }

    public static Vec3 dirFromHeadingPitch(double headingDeg, double pitchDeg) {
        double az = Math.toRadians(headingDeg);
        double el = Math.toRadians(pitchDeg);
        double ce = Math.cos(el);
        return new Vec3(Math.cos(az) * ce, Math.sin(el), Math.sin(az) * ce);
    }

    public static double headingOf(Vec3 v) {
        if (v == null) return 0;
        if (v.horizontalDistanceSqr() < 1e-12) return 0;
        return Math.toDegrees(Math.atan2(v.z, v.x));
    }

    public static double pitchOf(Vec3 v) {
        if (v == null || v.lengthSqr() < 1e-12) return 0;
        return Math.toDegrees(Math.atan2(v.y, v.horizontalDistance()));
    }

    public static double normalizeAngle(double angle) {
        while (angle > 180.0) angle -= 360.0;
        while (angle < -180.0) angle += 360.0;
        return angle;
    }

    private long[] ownIds;

    /** 本机机体全部 id（主船 + 襟翼/伺服附属船），首次用到时查 {@link OwnAirframe}。 */
    public long[] ownIds() {
        if (ownIds == null) ownIds = OwnAirframe.members(level, ownShipId);
        return ownIds;
    }

    public boolean isOwn(long id) {
        if (id == 0L || ownShipId == 0L) return false;
        return id == ownShipId || com.yourname.radaraddon.sensor.AirframeGraph.contains(ownIds(), id);
    }

    public static long ownShipId(Level level, BlockPos pos) {
        if (level == null || !VS2ReflectionHelper.isVS2Present()) return 0L;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        return ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
    }
}
