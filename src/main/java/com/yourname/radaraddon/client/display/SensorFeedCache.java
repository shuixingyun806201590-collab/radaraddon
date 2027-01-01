package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.block.entity.AirborneMissileTrack;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarContact;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.network.FcrSaContact;
import com.yourname.radaraddon.client.DailyMissionProxy;
import com.yourname.radaraddon.network.FcrStrikeStatusPacket;
import com.yourname.radaraddon.network.AirborneRadarDataPacket;
import com.yourname.radaraddon.network.ScanDataPacket;
import com.yourname.radaraddon.network.SonarDataPacket;
import com.yourname.radaraddon.network.TrackingDataPacket;
import com.yourname.radaraddon.vs2.ShipScanResult;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import com.yourname.radaraddon.network.AirborneEsmPlotSnap;

/**
 * 客户端传感器画面统一缓存。所有传感器 S2C 包旁路写入；墙屏与后续共享 PPI 只读这里。
 */
public final class SensorFeedCache {

    public static final class SearchFeed {
        public final BlockPos pos;
        public List<ShipScanResult> results = new ArrayList<>();
        public int radius = 100;
        public Vec3 radarWorldPos = Vec3.ZERO;
        public boolean jammed;
        public boolean powered = true;
        public boolean warmingUp;
        public int warmUpTicks;
        public boolean coolingDown;
        public int coolDownTicks;
        public RadarBand band = RadarBand.L;
        public SearchRadarBlockEntity.RadarMode mode = SearchRadarBlockEntity.RadarMode.SCAN;
        public float scanAngle;
        public int ownIffCode;
        public String channelShortName = "";
        public boolean feedOk = true;
        public int aperture = 9;
        public float beamHalfDeg = 40f;
        public java.util.List<com.yourname.radaraddon.sensor.RadarSpan> spans = java.util.List.of();
        public java.util.List<com.yourname.radaraddon.sensor.ClutterSample> clutter = java.util.List.of();
        public boolean budgetExhausted;
        public boolean lookDown;
        public boolean raining;
        public boolean ducting;
        public boolean thunderNoise;
        public float freqGHz = 3.0f;
        public float feedHpbw = 90f;
        public int apW = 1;
        public int apH = 1;
        public long generation;
        public long updatedAtMs;

        public SearchFeed(BlockPos pos) {
            this.pos = pos.immutable();
        }
    }

    public static final class SonarFeed {
        public final BlockPos pos;
        public boolean powered;
        public SonarBlockEntity.Mode mode = SonarBlockEntity.Mode.PASSIVE;
        public float hydroYaw;
        public float range = 200;
        public int seaLevel = 63;
        public List<SonarContact> contacts = new ArrayList<>();
        public long lockedShipId;
        public long ownShipId;
        public double originX, originY, originZ;
        /** 相对原点的地形命中；0,0 = 无 */
        public float[] terrainDx = new float[SonarBlockEntity.TERRAIN_RAYS];
        public float[] terrainDz = new float[SonarBlockEntity.TERRAIN_RAYS];
        /** 服务端当前外扩脉冲半径 */
        public float terrainPingR = SonarBlockEntity.TERRAIN_PING_START;
        /** 地形切片世界 Y */
        public float terrainSliceY = Float.NaN;
        public long generation;
        public long updatedAtMs;

        public SonarFeed(BlockPos pos) {
            this.pos = pos.immutable();
        }

        public static boolean hasTerrainHit(float dx, float dz) {
            return Math.abs(dx) > 1.0e-4f || Math.abs(dz) > 1.0e-4f;
        }

        public float terrainDist(int i) {
            if (terrainDx == null || terrainDz == null || i < 0 || i >= terrainDx.length) return -1f;
            if (!hasTerrainHit(terrainDx[i], terrainDz[i])) return -1f;
            return (float) Math.sqrt(terrainDx[i] * terrainDx[i] + terrainDz[i] * terrainDz[i]);
        }
    }

    public static final class TrackingFeed {
        public final BlockPos pos;
        public long lockedShipId;
        public Vec3 targetPos = Vec3.ZERO;
        public Vec3 targetVel = Vec3.ZERO;
        public double distance;
        public double dx, dy, dz;
        public boolean powered;
        public boolean warmingUp;
        public int warmUpTicks;
        public boolean coolingDown;
        public int coolDownTicks;
        public boolean burnThrough;
        public byte[] echoSide = new byte[0];
        public byte[] echoTop = new byte[0];
        public boolean echoComplete;
        public float echoProgress;
        public String guidanceMode = "";
        public TrackingRadarBlockEntity.TrackMode trackMode = TrackingRadarBlockEntity.TrackMode.STT;
        public float inboundCpa = -1f;
        public float inboundCpaSec = -1f;
        public float trackQuality = 0f;
        public boolean jamHint = false;
        public int settleRemain = 0;
        public int missCount = 0;
        public int ownIffCode = 0;
        public boolean lockedIffFriend = false;
        public double antennaAngle = 0;
        public float ownHeadingDeg = 90f;
        public float lockRelX, lockRelY, lockRelZ;
        public List<FcrSaContact> queueContacts = new ArrayList<>();
        public List<FcrSaContact> inboundContacts = new ArrayList<>();
        public RadarBand band = RadarBand.X;
        public float freqGHz = 9.5f;
        public float feedHpbw = 90f;
        public int apW = 1;
        public int apH = 1;
        public long generation;
        public long updatedAtMs;

        public TrackingFeed(BlockPos pos) {
            this.pos = pos.immutable();
        }
    }

    public static final class AirborneFeed {
        public final BlockPos pos;
        public Vec3 radarPos = Vec3.ZERO;
        public List<AirborneRadarTarget> targets = new ArrayList<>();
        public List<Long> lockedShipIds = new ArrayList<>();
        public long primaryLockedId;
        /** Explicit non-RF head-track contact, populated only by an actual server HMS picture. */
        public long hmsLockId;
        public List<AirborneMissileTrack> missiles = new ArrayList<>();
        public boolean powered = true;
        public AirborneRadarBlockEntity.AirborneMode mode = AirborneRadarBlockEntity.AirborneMode.TWS;
        public float scrScanAngle;
        public float scrScanEl;
        public boolean scanAuto;
        /** AR-1 包尾：扫描空域 / 锁定跟踪 / 光电头瞄（不为 null）。 */
        public com.yourname.radaraddon.network.AirborneScanWire scan = com.yourname.radaraddon.network.AirborneScanWire.EMPTY;
        public double antennaAngle;
        public boolean burnThrough;
        public List<Long> candidates = new ArrayList<>();
        public int threatDirection = -1;
        public boolean illuminated;
        public int missileThreatDir = -1;
        public boolean missileThreatActive;
        public String guidanceMode = "";
        public boolean headTrackEnabled;
        public boolean hasLinkedLaserPod;
        public Vec3 targetPos = Vec3.ZERO;
        public Vec3 targetVel = Vec3.ZERO;
        public double targetDistance;
        public List<com.yourname.radaraddon.network.AirbornePylonSnap> pylons = new ArrayList<>();
        public boolean hasEsm;
        public List<AirborneEsmPlotSnap> esmPlots = new ArrayList<>();
        /** 客户端显示缩放（米），默认 8 km；不代表探测/锁定上限，也不请求加载世界。 */
        public double displayRange = AirbornePpiGeom.DEFAULT_RANGE;
        public String channelShortName = "";
        public boolean aesa;
        public java.util.List<com.yourname.radaraddon.sensor.RadarSpan> spans = java.util.List.of();
        public java.util.List<com.yourname.radaraddon.sensor.ClutterSample> clutter = java.util.List.of();
        public boolean budgetExhausted;
        public boolean lookDown;
        public boolean raining;
        public boolean ducting;
        public boolean thunderNoise;
        public com.yourname.radaraddon.ew.EwPodSnap ew = com.yourname.radaraddon.ew.EwPodSnap.EMPTY;
        public long generation;
        public long updatedAtMs;
        /** Only radar/FCR target-list packets renew observations; ESM/status updates do not. */
        public long observationUpdatedAtMs;
        /** 机载雷达数据包写入。火控包不算，避免雷达面板误绑到火控画面。 */
        public boolean fromRadar;

        public AirborneFeed(BlockPos pos) {
            this.pos = pos.immutable();
        }
    }

    private static final Map<BlockPos, SearchFeed> SEARCH = new ConcurrentHashMap<>();
    private static final Map<BlockPos, SonarFeed> SONAR = new ConcurrentHashMap<>();
    private static final Map<BlockPos, TrackingFeed> TRACKING = new ConcurrentHashMap<>();
    private static final Map<BlockPos, AirborneFeed> AIRBORNE = new ConcurrentHashMap<>();
    /** 面板上的坐标 → 包里的方块坐标。船上这两处经常不是同一个。 */
    private static final Map<BlockPos, BlockPos> AIRBORNE_ALIAS = new ConcurrentHashMap<>();
    private static final Map<BlockPos, Map<Integer, FcrStrikeTrack>> STRIKES = new ConcurrentHashMap<>();

    private SensorFeedCache() {}

    public static void clearAll() {
        SEARCH.clear();
        SONAR.clear();
        TRACKING.clear();
        AIRBORNE.clear();
        AIRBORNE_ALIAS.clear();
        STRIKES.clear();
    }

    public static void patchSearchIdent(BlockPos pos, int iffCode, String callsign) {
        if (pos == null) return;
        SearchFeed f = SEARCH.computeIfAbsent(pos.immutable(), SearchFeed::new);
        f.ownIffCode = iffCode;
        if (callsign != null) f.channelShortName = callsign;
        f.updatedAtMs = System.currentTimeMillis();
    }

    public static void patchTrackingIff(BlockPos pos, int iffCode) {
        if (pos == null) return;
        TrackingFeed f = TRACKING.get(pos.immutable());
        if (f != null) f.ownIffCode = iffCode;
    }

    public static void putSearch(ScanDataPacket pkt) {
        SearchFeed f = SEARCH.computeIfAbsent(pkt.pos.immutable(), SearchFeed::new);
        f.results = new ArrayList<>(pkt.results);
        f.radius = pkt.radius;
        f.radarWorldPos = pkt.radarWorldPos;
        f.jammed = pkt.jammed;
        f.powered = pkt.powered;
        f.warmingUp = pkt.warmingUp;
        f.warmUpTicks = pkt.warmUpTicks;
        f.coolingDown = pkt.coolingDown;
        f.coolDownTicks = pkt.coolDownTicks;
        f.band = pkt.radarBand;
        f.mode = pkt.radarMode;
        f.scanAngle = pkt.manualScanAngle;
        f.ownIffCode = pkt.ownIffCode;
        f.channelShortName = pkt.channelShortName != null ? pkt.channelShortName : "";
        f.feedOk = pkt.feedOk;
        f.aperture = pkt.aperture;
        f.beamHalfDeg = pkt.beamHalfDeg;
        f.spans = pkt.spans != null ? new ArrayList<>(pkt.spans) : java.util.List.of();
        f.clutter = pkt.clutter != null ? new ArrayList<>(pkt.clutter) : java.util.List.of();
        f.budgetExhausted = pkt.budgetExhausted;
        f.lookDown = pkt.lookDown;
        f.raining = pkt.raining;
        f.ducting = pkt.ducting;
        f.thunderNoise = pkt.thunderNoise;
        f.freqGHz = pkt.freqGHz;
        f.feedHpbw = pkt.feedHpbw;
        f.apW = Math.max(1, pkt.apW);
        f.apH = Math.max(1, pkt.apH);
        f.generation++;
        f.updatedAtMs = System.currentTimeMillis();
    }

    public static void putSonar(SonarDataPacket pkt) {
        SonarFeed f = SONAR.computeIfAbsent(pkt.pos.immutable(), SonarFeed::new);
        f.powered = pkt.powered;
        f.mode = pkt.mode;
        f.hydroYaw = pkt.hydroYaw;
        f.range = pkt.range;
        f.seaLevel = pkt.seaLevel;
        f.contacts = new ArrayList<>(pkt.contacts);
        f.lockedShipId = pkt.lockedShipId;
        f.ownShipId = pkt.ownShipId;
        f.originX = pkt.originX;
        f.originY = pkt.originY;
        f.originZ = pkt.originZ;
        f.terrainDx = pkt.terrainDx != null ? pkt.terrainDx.clone() : new float[SonarBlockEntity.TERRAIN_RAYS];
        f.terrainDz = pkt.terrainDz != null ? pkt.terrainDz.clone() : new float[SonarBlockEntity.TERRAIN_RAYS];
        f.terrainPingR = pkt.terrainPingR;
        f.terrainSliceY = pkt.terrainSliceY;
        f.generation++;
        f.updatedAtMs = System.currentTimeMillis();
    }

    public static void putTracking(TrackingDataPacket pkt) {
        TrackingFeed f = TRACKING.computeIfAbsent(pkt.pos.immutable(), TrackingFeed::new);
        f.lockedShipId = pkt.lockedShipId;
        f.targetPos = pkt.targetPos != null ? pkt.targetPos : Vec3.ZERO;
        f.targetVel = pkt.targetVel != null ? pkt.targetVel : Vec3.ZERO;
        f.distance = pkt.distance;
        f.dx = pkt.targetDx;
        f.dy = pkt.targetDy;
        f.dz = pkt.targetDz;
        f.powered = pkt.powered;
        f.warmingUp = pkt.warmingUp;
        f.warmUpTicks = pkt.warmUpTicks;
        f.coolingDown = pkt.coolingDown;
        f.coolDownTicks = pkt.coolDownTicks;
        f.burnThrough = pkt.burnThrough;
        f.echoSide = pkt.echoSide != null ? pkt.echoSide.clone() : new byte[0];
        f.echoTop = pkt.echoTop != null ? pkt.echoTop.clone() : new byte[0];
        f.echoComplete = pkt.echoComplete;
        f.echoProgress = pkt.echoProgress;
        f.guidanceMode = pkt.guidanceMode != null ? pkt.guidanceMode : "";
        f.trackMode = pkt.trackMode;
        f.inboundCpa = pkt.inboundCpa;
        f.inboundCpaSec = pkt.inboundCpaSec;
        f.trackQuality = pkt.trackQuality;
        f.jamHint = pkt.jamHint;
        f.settleRemain = pkt.settleRemain;
        f.missCount = pkt.missCount;
        f.ownIffCode = pkt.ownIffCode;
        f.lockedIffFriend = pkt.lockedIffFriend;
        f.antennaAngle = pkt.antennaAngle;
        f.ownHeadingDeg = pkt.ownHeadingDeg;
        f.lockRelX = pkt.lockRelX;
        f.lockRelY = pkt.lockRelY;
        f.lockRelZ = pkt.lockRelZ;
        f.queueContacts = pkt.queueContacts != null ? new ArrayList<>(pkt.queueContacts) : new ArrayList<>();
        if (pkt.powered && !pkt.warmingUp && !pkt.coolingDown) {
            var contacts=DailyMissionProxy.contacts();
            if (!contacts.isEmpty()) DailyMissionSensors.link(contacts,worldPosOf(pkt.pos),f.queueContacts);
        }
        f.inboundContacts = pkt.inboundContacts != null ? new ArrayList<>(pkt.inboundContacts) : new ArrayList<>();
        f.band = pkt.radarBand != null ? pkt.radarBand : RadarBand.X;
        f.freqGHz = pkt.freqGHz;
        f.feedHpbw = pkt.feedHpbw;
        f.apW = Math.max(1, pkt.apW);
        f.apH = Math.max(1, pkt.apH);
        f.generation++;
        f.updatedAtMs = System.currentTimeMillis();
    }

    public static void putStrike(FcrStrikeStatusPacket pkt) {
        if (pkt == null || pkt.fcrPos == null) return;
        pruneStrikes();
        BlockPos key = pkt.fcrPos.immutable();
        Map<Integer, FcrStrikeTrack> map = STRIKES.computeIfAbsent(key, k -> new ConcurrentHashMap<>());
        int id = pkt.munitionId > 0 ? pkt.munitionId : pendingKey(pkt.targetShipId, pkt.weaponLabel);
        if (pkt.munitionId > 0) {
            int pending = pendingKey(pkt.targetShipId, pkt.weaponLabel);
            FcrStrikeTrack old = map.remove(pending);
            if (old != null && !map.containsKey(id)) {
                old.munitionId = pkt.munitionId;
                map.put(id, old);
            }
        }
        FcrStrikeTrack t = map.computeIfAbsent(id, k -> new FcrStrikeTrack());
        t.munitionId = pkt.munitionId;
        t.targetId = pkt.targetShipId;
        t.label = pkt.weaponLabel != null ? pkt.weaponLabel : "";
        t.result = pkt.result;
        t.hasRel = pkt.hasRel();
        if (t.hasRel) {
            t.relX = pkt.relX;
            t.relY = pkt.relY;
            t.relZ = pkt.relZ;
            t.velX = pkt.velX;
            t.velZ = pkt.velZ;
            t.trail.addLast(new float[]{pkt.relX, pkt.relZ});
            while (t.trail.size() > 16) t.trail.removeFirst();
        }
        t.progress = pkt.progress01;
        t.remainSec = pkt.etaSec;
        t.updatedAtMs = System.currentTimeMillis();
        if (pkt.result >= 0) {
            t.settleUntilMs = t.updatedAtMs + 5000L;
            if (pkt.result == 1) t.progress = 1f;
        } else {
            t.settleUntilMs = 0L;
        }
    }

    private static int pendingKey(long targetId, String label) {
        int h = (label != null ? label.hashCode() : 0);
        return 0x40000000 | (((int) targetId) ^ h) & 0x3fffffff;
    }

    public static Collection<FcrStrikeTrack> strikes(BlockPos fcrPos) {
        pruneStrikes();
        if (fcrPos == null) return List.of();
        Map<Integer, FcrStrikeTrack> map = STRIKES.get(fcrPos);
        return map == null || map.isEmpty() ? List.of() : List.copyOf(map.values());
    }

    public static boolean anyStrikeActive(BlockPos fcrPos) {
        return !strikes(fcrPos).isEmpty();
    }

    private static void pruneStrikes() {
        long now = System.currentTimeMillis();
        for (Iterator<Map.Entry<BlockPos, Map<Integer, FcrStrikeTrack>>> it = STRIKES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<BlockPos, Map<Integer, FcrStrikeTrack>> e = it.next();
            e.getValue().entrySet().removeIf(t -> {
                FcrStrikeTrack s = t.getValue();
                if (s.result >= 0) return now > s.settleUntilMs;
                return now - s.updatedAtMs > 180000L;
            });
            if (e.getValue().isEmpty()) it.remove();
        }
    }

    public static void putAirborne(AirborneRadarDataPacket pkt) {
        AirborneFeed f = AIRBORNE.computeIfAbsent(pkt.pos.immutable(), AirborneFeed::new);
        f.radarPos = pkt.radarPos != null ? pkt.radarPos : Vec3.ZERO;
        f.targets = new ArrayList<>(pkt.targets);
        if (pkt.powered && pkt.radarPos!=null)
            DailyMissionSensors.radar(DailyMissionProxy.contacts(),f.radarPos,f.targets);
        f.lockedShipIds = new ArrayList<>(pkt.lockedShipIds);
        f.primaryLockedId = pkt.primaryLockedId;
        f.missiles = new ArrayList<>(pkt.missiles);
        f.powered = pkt.powered;
        f.mode = pkt.mode;
        f.scrScanAngle = pkt.scrScanAngle;
        f.scrScanEl = pkt.scrScanEl;
        f.scanAuto = pkt.scanAuto;
        f.scan = pkt.scan != null ? pkt.scan : com.yourname.radaraddon.network.AirborneScanWire.EMPTY;
        f.displayRange = AirborneDisplayRange.snap(f.displayRange, 0.0);
        f.antennaAngle = pkt.antennaAngle;
        f.burnThrough = pkt.burnThrough;
        f.candidates = new ArrayList<>(pkt.candidates != null ? pkt.candidates : List.of());
        f.threatDirection = pkt.threatDirection;
        f.illuminated = pkt.isLocked;
        f.missileThreatDir = pkt.missileThreatDir;
        f.missileThreatActive = pkt.missileThreatActive;
        f.guidanceMode = pkt.guidanceMode != null ? pkt.guidanceMode : "";
        f.headTrackEnabled = pkt.headTrackEnabled;
        f.hasLinkedLaserPod = pkt.linkedLaserPod != null;
        f.targetPos = pkt.targetPos != null ? pkt.targetPos : Vec3.ZERO;
        f.targetVel = pkt.targetVel != null ? pkt.targetVel : Vec3.ZERO;
        f.targetDistance = pkt.targetDistance;
        if (pkt.pylons != null && !pkt.pylons.isEmpty()) {
            f.pylons = new ArrayList<>(pkt.pylons);
        }
        f.channelShortName = pkt.channelShortName != null ? pkt.channelShortName : "";
        f.aesa = pkt.aesa;
        f.spans = pkt.spans != null ? new ArrayList<>(pkt.spans) : java.util.List.of();
        f.clutter = pkt.clutter != null ? new ArrayList<>(pkt.clutter) : java.util.List.of();
        f.budgetExhausted = pkt.budgetExhausted;
        f.lookDown = pkt.lookDown;
        f.raining = pkt.raining;
        f.ducting = pkt.ducting;
        f.thunderNoise = pkt.thunderNoise;
        f.ew = pkt.ew != null ? pkt.ew : com.yourname.radaraddon.ew.EwPodSnap.EMPTY;
        f.fromRadar = true;
        f.generation++;
        f.updatedAtMs = System.currentTimeMillis();
        f.observationUpdatedAtMs = f.updatedAtMs;
        AirborneContactView.applyHmsObservation(f);
    }

    /** 最近几秒内真正的机载雷达包。面板坐标和方块坐标不一致时，用它把画面接上。 */
    public static BlockPos newestRadarPos(long maxAgeMs) {
        return newestRadarPos(maxAgeMs, null);
    }

    /** 同上，但只接 view 所在这架飞机上的雷达；旁边飞机的画面不能接过来（串台）。 */
    public static BlockPos newestRadarPos(long maxAgeMs, @org.jetbrains.annotations.Nullable BlockPos view) {
        long now = System.currentTimeMillis();
        BlockPos best = null;
        long bestAt = Long.MIN_VALUE;
        for (AirborneFeed f : AIRBORNE.values()) {
            if (f == null || !f.fromRadar || f.pos == null) continue;
            if (now - f.updatedAtMs > maxAgeMs) continue;
            if (view != null && !isRadarBlockAlias(view, f.pos)) continue;
            if (f.updatedAtMs >= bestAt) {
                bestAt = f.updatedAtMs;
                best = f.pos;
            }
        }
        return best;
    }

    public static void putAirborneFromFcr(com.yourname.radaraddon.network.AirborneFcrDataPacket pkt) {
        if (pkt == null || pkt.pos == null) return;
        AirborneFeed f = AIRBORNE.compute(pkt.pos.immutable(), (pos, previous) -> {
            if (previous == null) return new AirborneFeed(pos);
            if (!previous.fromRadar && pos.equals(previous.pos)) return previous;
            // A temporary display alias must not let a WSO packet overwrite the source radar's feed.
            AirborneFeed own = new AirborneFeed(pos);
            own.displayRange = previous.displayRange;
            return own;
        });
        f.fromRadar = false;
        f.hmsLockId = 0L;
        f.aesa = false;
        f.scan = com.yourname.radaraddon.network.AirborneScanWire.EMPTY;
        f.scrScanAngle = 0f;
        f.scrScanEl = 0f;
        f.scanAuto = false;
        f.antennaAngle = 0.0;
        f.displayRange = AirborneDisplayRange.snap(f.displayRange, 0);
        f.radarPos = worldPosOf(pkt.pos);
        f.targets = new ArrayList<>(pkt.targets != null ? pkt.targets : List.of());
        if (pkt.powered && pkt.paired)
            DailyMissionSensors.radar(DailyMissionProxy.contacts(),f.radarPos,f.targets);
        f.lockedShipIds = pkt.slaveLock != 0L ? new ArrayList<>(List.of(pkt.slaveLock)) : new ArrayList<>();
        long lock = pkt.slaveLock != 0L ? pkt.slaveLock : pkt.gpsShipId;
        f.primaryLockedId = lock;
        if (lock != 0L && !f.lockedShipIds.contains(lock)) f.lockedShipIds.add(lock);
        f.powered = pkt.powered;
        f.mode = AirborneRadarBlockEntity.AirborneMode.TWS;
        f.candidates = new ArrayList<>(pkt.cues != null ? pkt.cues : List.of());
        if (pkt.wsoCue != 0L && !f.candidates.contains(pkt.wsoCue)) f.candidates.add(0, pkt.wsoCue);
        f.headTrackEnabled = pkt.headTrackEnabled;
        f.hasLinkedLaserPod = pkt.linkedEo;
        if (pkt.pylons != null && !pkt.pylons.isEmpty()) {
            f.pylons = new ArrayList<>(pkt.pylons);
        }
        f.ew = pkt.ew != null ? pkt.ew : com.yourname.radaraddon.ew.EwPodSnap.EMPTY;
        f.generation++;
        f.updatedAtMs = System.currentTimeMillis();
        f.observationUpdatedAtMs = f.updatedAtMs;
    }

    public static void putAirborneEsm(com.yourname.radaraddon.network.AirborneEsmPlotPacket pkt) {
        if (pkt == null || pkt.fcrPos == null) return;
        AirborneFeed f = AIRBORNE.computeIfAbsent(pkt.fcrPos.immutable(), AirborneFeed::new);
        f.hasEsm = pkt.hasEsm;
        f.esmPlots = new ArrayList<>(pkt.plots != null ? pkt.plots : List.of());
        f.updatedAtMs = System.currentTimeMillis();
    }

    public static SearchFeed getSearch(BlockPos pos) {
        return pos == null ? null : SEARCH.get(pos);
    }

    public static java.util.Collection<SearchFeed> searchFeeds() {
        return SEARCH.values();
    }

    public static java.util.Collection<AirborneFeed> airborneFeeds() {
        return AIRBORNE.values();
    }

    /** 全部机载馈源里的 IFF 友军，按 shipId 去重。 */
    public static void collectAirborneIffFriends(
            java.util.List<AirborneRadarTarget> out, java.util.Set<Long> seen) {
        if (out == null) return;
        if (seen == null) seen = new java.util.HashSet<>();
        for (AirborneFeed f : AIRBORNE.values()) {
            if (f == null || f.targets == null) continue;
            for (AirborneRadarTarget t : f.targets) {
                if (t == null || !t.iffFriend() || t.shipId() == 0L) continue;
                if (seen.add(t.shipId())) out.add(t);
            }
        }
    }

    /** 墙屏/GUI 乐观写入 TWS 扇区角，画面立刻转。 */
    public static void setSearchScanAngle(BlockPos pos, float angle) {
        if (pos == null) return;
        SearchFeed f = SEARCH.computeIfAbsent(pos.immutable(), SearchFeed::new);
        f.scanAngle = angle;
        f.updatedAtMs = System.currentTimeMillis();
    }

    public static SonarFeed getSonar(BlockPos pos) {
        return pos == null ? null : SONAR.get(pos);
    }

    /** GUI 乐观更新电源，避免等 S2C 前被旧缓存拉回 OFF。 */
    public static void setSonarPowered(BlockPos pos, boolean powered) {
        if (pos == null) return;
        SonarFeed f = SONAR.computeIfAbsent(pos.immutable(), SonarFeed::new);
        f.powered = powered;
        f.generation++;
        f.updatedAtMs = System.currentTimeMillis();
    }

    /** GUI 乐观更新模式。 */
    public static void setSonarMode(BlockPos pos, SonarBlockEntity.Mode mode) {
        if (pos == null || mode == null) return;
        SonarFeed f = SONAR.computeIfAbsent(pos.immutable(), SonarFeed::new);
        f.mode = mode;
        f.generation++;
        f.updatedAtMs = System.currentTimeMillis();
    }

    /** GUI 乐观更新水听器朝向。 */
    public static void setSonarHydroYaw(BlockPos pos, float yaw) {
        if (pos == null) return;
        SonarFeed f = SONAR.computeIfAbsent(pos.immutable(), SonarFeed::new);
        f.hydroYaw = yaw;
        f.updatedAtMs = System.currentTimeMillis();
    }

    /** GUI/墙屏乐观更新地形切片高度。 */
    public static void setSonarTerrainSliceY(BlockPos pos, float sliceY) {
        if (pos == null) return;
        SonarFeed f = SONAR.computeIfAbsent(pos.immutable(), SonarFeed::new);
        f.terrainSliceY = sliceY;
        f.generation++;
        f.updatedAtMs = System.currentTimeMillis();
    }

    public static TrackingFeed getTracking(BlockPos pos) {
        return pos == null ? null : TRACKING.get(pos);
    }

    /** 新面板可能在同一个世界方块上打开另一架飞机的雷达。 */
    public static void beginRadarView(BlockPos view) {
        if (view == null) return;
        BlockPos previous = AIRBORNE_ALIAS.get(view);
        if (previous != null && !isRadarBlockAlias(view, previous)) {
            AIRBORNE_ALIAS.remove(view, previous);
        }
    }

    /** 与服务端 menuIsThis 一致，世界坐标必须落在这块雷达上。另一副同机天线也有独立画面。 */
    private static boolean isRadarBlockAlias(BlockPos view, BlockPos source) {
        if (view.equals(source)) return true;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || !VS2ReflectionHelper.isVS2Present()) return false;
        if (VS2ReflectionHelper.getShipManagingPos(mc.level, view) != null) return false;
        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, source);
        return ship != null && source.equals(VS2ReflectionHelper.worldToShipyard(ship, view));
    }

    /** 一个视图只使用自己的数据包，已确认的坐标对应关系随飞行保持。 */
    public static boolean matchesRadarPicture(BlockPos view, BlockPos source) {
        if (view == null || source == null) return false;
        if (view.equals(source)) return true;
        AirborneFeed selected = getAirborne(view);
        if (selected != null && selected.fromRadar) return source.equals(selected.pos);
        return isRadarBlockAlias(view, source);
    }

    public static void aliasAirborne(BlockPos view, BlockPos real) {
        if (view == null || view.equals(real) || !matchesRadarPicture(view, real)) return;
        AIRBORNE_ALIAS.put(view.immutable(), real.immutable());
    }

    /** 面板坐标对不上时，只有一份近期雷达画面才接上，避免两架飞机串台。 */
    public static void bindSoleRecent(BlockPos view, long maxAgeMs) {
        if (view == null || getAirborne(view) != null) return;
        long now = System.currentTimeMillis();
        BlockPos only = null;
        int n = 0;
        for (AirborneFeed f : AIRBORNE.values()) {
            if (f == null || !f.fromRadar || f.pos == null) continue;
            if (now - f.updatedAtMs > maxAgeMs) continue;
            if (!isRadarBlockAlias(view, f.pos)) continue;
            n++;
            only = f.pos;
            if (n > 1) return;
        }
        if (only != null) aliasAirborne(view, only);
    }

    /**
     * 面板坐标 view 与雷达方块 real 是否同一架飞机。view 可能是船坞坐标，也可能是客户端算出的世界坐标；
     * 认不出时按不同处理，宁可等服务端补画面也不接别人的。
     */
    public static boolean sameAirframe(BlockPos view, BlockPos real) {
        if (view == null || real == null) return false;
        if (view.equals(real)) return true;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || !VS2ReflectionHelper.isVS2Present()) return false;
        Object realShip = VS2ReflectionHelper.getShipManagingPos(mc.level, real);
        if (realShip == null) return false;
        Object viewShip = VS2ReflectionHelper.getShipManagingPos(mc.level, view);
        if (viewShip != null) {
            return VS2ReflectionHelper.getShipId(viewShip) == VS2ReflectionHelper.getShipId(realShip);
        }
        // 世界坐标：换到雷达那条船的船坞里，落在同一块方块上才算
        BlockPos yard = VS2ReflectionHelper.worldToShipyard(realShip, view);
        return yard != null && yard.distManhattan(real) <= 1;
    }

    /** 最近三十秒里的机载画面坐标，给诊断日志用。 */
    public static String airborneBrief() {
        long now = System.currentTimeMillis();
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (AirborneFeed f : AIRBORNE.values()) {
            if (f == null || f.pos == null) continue;
            if (now - f.updatedAtMs > 30_000L) continue;
            if (n > 0) sb.append(';');
            sb.append(f.pos.toShortString());
            if (!f.fromRadar) sb.append("/fcr");
            n++;
            if (n >= 4) break;
        }
        return n + (n == 0 ? "" : ":" + sb);
    }

    public static AirborneFeed getAirborne(BlockPos pos) {
        if (pos == null) return null;
        BlockPos key = pos.immutable();
        AirborneFeed f = AIRBORNE.get(key);
        if (f != null) return f;
        BlockPos real = AIRBORNE_ALIAS.get(key);
        return real == null ? null : AIRBORNE.get(real);
    }

    /** 精简包丢掉挂架时，HUD 仍用最近一份有挂架的画面。 */
    public static AirborneFeed newestWithPylons() {
        long now = System.currentTimeMillis();
        AirborneFeed best = null;
        long bestAt = Long.MIN_VALUE;
        for (AirborneFeed f : AIRBORNE.values()) {
            if (f == null || f.pylons == null || f.pylons.isEmpty()) continue;
            if (now - f.updatedAtMs > 15000L) continue;
            if (f.updatedAtMs >= bestAt) {
                bestAt = f.updatedAtMs;
                best = f;
            }
        }
        return best;
    }

    /** Live sonar feeds for cross-display overlays (e.g. periscope OPT). */
    public static java.util.Set<java.util.Map.Entry<BlockPos, SonarFeed>> sonarEntries() {
        return SONAR.entrySet();
    }

    public static long ageMs(long updatedAtMs) {
        return System.currentTimeMillis() - updatedAtMs;
    }

    /** GPS 图 / 覆盖层：任一近期传感器画面把该舰标成 IFF 友军。 */
    public static boolean isIffFriend(long shipId) {
        if (shipId <= 0) return false;
        long now = System.currentTimeMillis();
        for (SearchFeed f : SEARCH.values()) {
            if (now - f.updatedAtMs > 4000 || f.results == null) continue;
            for (var s : f.results) {
                if (s != null && s.shipId == shipId && s.iffFriend) return true;
            }
        }
        for (TrackingFeed f : TRACKING.values()) {
            if (now - f.updatedAtMs > 4000) continue;
            if (f.lockedIffFriend && f.lockedShipId == shipId) return true;
            if (f.queueContacts != null) {
                for (var c : f.queueContacts) {
                    if (c != null && c.id == shipId && c.friend()) return true;
                }
            }
        }
        for (AirborneFeed f : AIRBORNE.values()) {
            if (now - f.updatedAtMs > 4000 || f.targets == null) continue;
            for (var t : f.targets) {
                if (t != null && t.shipId() == shipId && t.iffFriend()) return true;
            }
        }
        return false;
    }

    private static Vec3 worldPosOf(BlockPos pos) {
        Vec3 fallback = Vec3.atCenterOf(pos);
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || !VS2ReflectionHelper.isVS2Present()) return fallback;
        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, pos);
        if (ship == null) return fallback;
        Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(
                ship, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        return w != null ? w : fallback;
    }
}
