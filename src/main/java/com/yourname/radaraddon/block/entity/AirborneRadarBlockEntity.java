package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.DataLinkRegistry;
import com.yourname.radaraddon.ew.EwRwrOut;
import com.yourname.radaraddon.ew.EwRwrSampler;
import com.yourname.radaraddon.ScanExposureRegistry;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.IncomingMunitionFilter;
import com.yourname.radaraddon.combat.RwrScan;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.airborne.AirborneCrewBus;
import com.yourname.radaraddon.VirtualTargetRegistry;
import com.yourname.radaraddon.menu.AirborneRadarMenu;
import com.yourname.radaraddon.network.AirborneRadarDataPacket;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.radar.AirborneScanCue;
import com.yourname.radaraddon.radar.AirborneScanRaster;
import com.yourname.radaraddon.radar.AirborneTrackFile;
import com.yourname.radaraddon.radar.AirborneTrackSlot;
import com.yourname.radaraddon.radar.AirborneTrackQuality;
import com.yourname.radaraddon.radar.RadarObservation;
import com.yourname.radaraddon.radar.AirborneCaptureState;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
import com.yourname.radaraddon.radar.AirborneScanSchedule;
import com.yourname.radaraddon.radar.AirborneRadarDiagnostics;
import com.yourname.radaraddon.radar.EoHeadAimRules;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.radar.SensorHalt;
import com.yourname.radaraddon.radar.SensorIdlePower;
import com.yourname.radaraddon.radar.SensorTickGate;
import com.yourname.radaraddon.guidance.aam.DecoyBreakLock;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.network.GuidanceModeSyncPacket;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class AirborneRadarBlockEntity extends BlockEntity implements MenuProvider {
    static {
        // List<AirborneRadarTarget> 泛型擦除：首次 tick 的 lambda 才加载，创造栏并发读 jar 后会 CNF。
        Class<?> pin = AirborneRadarTarget.class;
        pin = AirborneMissileTrack.class;
        pin = AirborneCrewBus.class;
        pin = AirborneTrackSlot.class;
        pin = AirborneTrackFile.class;
        if (pin.getName().isEmpty()) {
            throw new ExceptionInInitializerError("airborne radar types missing");
        }
    }

    private boolean powered = true;
    /** 玩家在面板上关掉的电源；墙屏/座舱渲染不得再 wake 开。 */
    private boolean userPowerOff = false;
    private boolean idleHalted;
    private int tickCounter = 0;
    private int iffCode = 0;

    public enum AirborneMode {
        TWS, SCR, STT, HMS;

        public static AirborneMode parse(String raw) {
            if (raw == null) return TWS;
            if ("SCR".equalsIgnoreCase(raw)) return SCR;
            if ("STT".equalsIgnoreCase(raw)) return STT;
            if ("HMS".equalsIgnoreCase(raw)) return HMS;
            return TWS;
        }

        public AirborneMode next() {
            return switch (this) {
                case TWS -> SCR;
                case SCR -> STT;
                case STT -> HMS;
                case HMS -> TWS;
            };
        }
    }
    private AirborneMode mode = AirborneMode.TWS;
    /** AIR-GND-1：驾驶员 HUD 选中挂架类别（AirTargetRule.WEAPON_*），只在内存里，客户端定时重发。 */
    private transient int selectedWeapon = com.yourname.radaraddon.radar.AirTargetRule.WEAPON_NONE;

    public int getSelectedWeapon() { return selectedWeapon; }

    /** 选中空空弹时座舱雷达只认空中目标（画面、锁定、跟踪）；其他武器 / 未选 = 改前行为。 */
    public boolean airGate() { return com.yourname.radaraddon.radar.AirTargetRule.airGate(selectedWeapon); }

    /** AIR-GND-1：AirTargetRule.radarAccepts 接世界（只在选中空空弹时才去读目标是否在空中）。 */
    private boolean radarAccepts(ServerLevel sl, long shipId) {
        if (!airGate()) return true;
        return com.yourname.radaraddon.radar.AirTargetRule.radarAccepts(selectedWeapon,
                radarSourceEmitters.containsKey(shipId), com.yourname.radaraddon.radar.AirTargetCheck.isAir(sl, shipId));
    }

    /** HUD 换挂架（SetAirborneMode "WPN"）。切到空空弹时下一 tick 的 updateTracking 放掉地面/水面锁。 */
    public void setSelectedWeapon(int weaponClass) {
        selectedWeapon = com.yourname.radaraddon.radar.AirTargetRule.clampWeapon(weaponClass);
    }

    /** Cooperative IFF remains independent of the fitted radar's RF search range. */
    private static final int IFF_SEARCH_RANGE = 8000;
    /** Legacy dish STT remains 1 s; integrated nose radars use their own profile dwell. */
    private static final int MECH_SCAN_INTERVAL = 20;
    private final List<AirborneRadarTarget> searchResults = new ArrayList<>();
    /** AR-1：玩家设的扫描空域（相对扫描中心的方位半宽 / 俯仰半高，度）。 */
    private float scanAzHalf = AirborneScanRaster.DEFAULT_AZ_HALF;
    private float scanElHalf = AirborneScanRaster.DEFAULT_EL_HALF;
    private boolean scanVolumeConfigured;
    /** AR-1：只有波束照到才刷新的航迹档；两次照射之间外推、老化。 */
    private final transient AirborneTrackFile trackFile = new AirborneTrackFile();
    private final transient AirborneScanCue scanCue = new AirborneScanCue();
    /** 上次驻留后锁定目标被照到（tickLockFollow 消费）。 */
    private transient boolean lockPainted;
    private transient boolean trackDwell;
    /** A successful decoy break prevents the next scan from instantly restoring the same true position. */
    private final transient Map<Long, Long> decoyHoldUntil = new HashMap<>();
    /** 有非友方目标被照到就加一，画面指纹跟着变，HUD 在下一个同步点刷新。 */
    private transient int paintSerial;
    /** 本次驻留的有效空域（世界方位 / 水平俯仰）。HUD 按同一张光栅表自己画波束。 */
    private transient float volAzWorld = Float.NaN;
    /** 玩家空域中心（世界方位），没动过扫描中心时 = 机头/阵面方位。 */
    private transient float userAzWorld = Float.NaN;
    private transient float userElWorld;
    private transient float volElWorld;
    private transient float volAzHalfEff = AirborneScanRaster.DEFAULT_AZ_HALF;
    private transient float volElHalfEff = AirborneScanRaster.DEFAULT_EL_HALF;
    /** AR-1 光电头瞄（替代旧 500 格强制点亮）。开关存档；锁不存档（读档不恢复有效锁）。 */
    private boolean eoAim;
    private transient long eoLockId;
    private transient int eoLosMiss;
    @Nullable
    private transient UUID eoLockPlayer;

    // ???????????????????????????
    private final List<Long> candidateShipIds = new ArrayList<>();

    // ??????
    private final List<Long> lockedShipIds = new ArrayList<>();
    private final Map<Long, Integer> missCounts = new HashMap<>();
    private final transient Map<Long, Boolean> burnByTarget = new HashMap<>();
    private transient com.yourname.radaraddon.sensor.RadarJamVerdict lastJam =
            com.yourname.radaraddon.sensor.RadarJamVerdict.NONE;
    private double antennaAngle = 0;
    public static final double HMS_RANGE = 500.0;
    private static final double HMS_LOCK_COS = 0.9781; // ~12°
    /** Compatibility constants for old callers; no airborne acquisition or hold gate uses them. */
    @Deprecated public static final double AESA_LOCK_RANGE = 4500.0;
    @Deprecated public static final double MECH_LOCK_RANGE = 2700.0;

    /** 玩家设的扫描中心方位（世界方位）。锁定跟踪不改它，脱锁后扫描回到这里。 */
    private float scrScanAngle = 0.0f;
    /** 扫描中心俯仰（度，相对天线法向/机头）。鼠标上下拖动、PgUp/PgDn。 */
    private float scrScanEl = 0.0f;
    /**
     * 锁定即跟踪（AR-1 起默认开）：有锁就把扫描中心跟向目标，长时间脱锁回玩家空域。
     * 存档键 scan_auto 仍写同一语义；读档看新键 scan_follow，旧档没有这个键按开处理。
     */
    private boolean scanAuto = true;
    /** 玩家动过扫描中心；没动过时方位跟机头/阵面。 */
    private boolean manualCueHeld = false;
    /** 绑普通雷达天线块时，机载控制台给天线下的 SCR 扇扫半宽（AR-1 前原值，天线指令不变）。 */
    private static final double SCR_HALF_ANGLE = 20.0;

    private int threatDirection = -1;
    private boolean isLocked = false;
    private int missileThreatDir = -1;
    private boolean missileThreatActive = false;
    private BlockPos threatRadarPos = null;
    private long threatRadarShipId = 0L;
    private final Map<Long, BlockPos> radarSourceEmitters = new ConcurrentHashMap<>();

    private static final int MISSILE_SCAN_RANGE = 3000;
    private final List<AirborneMissileTrack> missileTracks = new ArrayList<>();

    private String dataLinkChannel = "";
    private boolean autoLink = true;
    private String manualShortName = "";
    private String callsign = "";
    private final com.yourname.radaraddon.sensor.SensorDisplayField sensorField =
            new com.yourname.radaraddon.sensor.SensorDisplayField();
    private com.yourname.radaraddon.sensor.RadarFrame lastSensorFrame;
    private float lastScanHeading = Float.NaN;

    // === ???? ===
    private boolean headTrackEnabled = false;
    public static final Map<UUID, BlockPos> HEADTRACK_PLAYERS = new ConcurrentHashMap<>();
    /** 打开过这块雷达的人。人还在这艘船上就直接送画面，不看船坞维度里有没有玩家。 */
    public static final Map<UUID, BlockPos> PICTURE_VIEWERS = new ConcurrentHashMap<>();
    /** 客户端面板正在查找的坐标。专服上它经常是世界坐标，和船坞方块不是同一个。 */
    public static final Map<UUID, BlockPos> PICTURE_KEYS = new ConcurrentHashMap<>();
    /** 正在看画面的人对应的雷达方块。坐标查找失败时锁定包直接用它。 */
    public static final Map<UUID, AirborneRadarBlockEntity> PICTURE_HELD = new ConcurrentHashMap<>();
    private static String lastViewerMiss;
    /** ?????????????? TRACKING_CHUNK ?? */
    private int lastSyncFingerprint = Integer.MIN_VALUE;

    /** ??????????????*/
    @Nullable
    private BlockPos linkedLaserPod = null;
    private static String lastPictureFail;

    @Nullable
    private BlockPos boundAnt;
    private boolean antennaExclusive;
    private boolean chunkUnloading;
    /** 本 tick 的射频块是 AESA 阵面（tick 里随 rfBlockOf 刷新）。 */
    private boolean aesaBound;
    private transient boolean rfReady;
    private transient boolean externalReceiver;
    private transient long externalReceiverTick = Long.MIN_VALUE, externalOwnShipId;
    private transient int externalRevisitTicks = 20;
    private transient Vec3 externalRadarOrigin;
    private transient boolean profileKnown;
    private transient AirborneRadarProfile radarProfile = AirborneRadarProfile.MECHANICAL_PD;
    /** Transient instance identity prevents a replacement/unloaded receiver inheriting in-flight datalinks. */
    private final transient long radarReceiverKey = java.util.concurrent.ThreadLocalRandom.current().nextLong(1L, Long.MAX_VALUE);

    public AirborneRadarBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.AIRBORNE_RADAR_ENTITY.get(), pos, state);
    }

    public AirborneMode getMode() { return mode; }

    public AirborneRadarProfile getRadarProfile() { return radarProfile; }

    public boolean isRfReady() {
        if (!externalReceiver) return powered && rfReady;
        if (!rfReady || level == null || externalReceiverTick == Long.MIN_VALUE) return false;
        long age = level.getGameTime() - externalReceiverTick;
        return age >= 0L && age <= Math.min(60, externalRevisitTicks + 10);
    }

    public long getRadarReceiverKey() { return radarReceiverKey; }

    /** Only the observation file may steer a lost RF track. External wingman pictures remain supported. */
    @Nullable
    public Vec3 getObservedTargetPosition(long id) {
        if (id == 0L) return null;
        long now = level != null ? level.getGameTime() : 0L;
        double[] estimated = trackFile.extrapolate(id, now);
        if (estimated != null && trackFile.age(id, now) < AirborneTrackFile.MEMORY_TICKS) {
            return new Vec3(estimated[0], estimated[1], estimated[2]);
        }
        for (AirborneRadarTarget t : searchResults) {
            if (t != null && t.shipId() == id && t.memoryAge() < AirborneTrackFile.MEMORY_TICKS) return t.pos();
        }
        return null;
    }

    /** The sole RF state returned to HUD, AI and weapon guidance. Receiver loss preserves only memory. */
    @Nullable
    public RadarObservation getRadarObservation(long id) {
        long now = level != null ? level.getGameTime() : 0L;
        RadarObservation observation = trackFile.observation(id, now);
        if (observation == null) return null;
        return isRfReady() && mode != AirborneMode.HMS ? observation : observation.memoryAt(now);
    }

    @Nullable
    public RadarObservation getPrimaryRadarObservation() { return getRadarObservation(getPrimaryRadarLockId()); }

    public boolean isPrimaryLockStable() {
        RadarObservation observation = getPrimaryRadarObservation();
        return observation != null && observation.stable();
    }

    private void applyRadarProfile(AirborneRadarProfile fit) {
        if (fit == null) fit = AirborneRadarProfile.MECHANICAL_PD;
        float az = !scanVolumeConfigured ? fit.defaultAzHalf : Math.min(scanAzHalf, fit.maxAzHalf);
        float el = !scanVolumeConfigured ? fit.defaultElHalf : Math.min(scanElHalf, fit.maxElHalf);
        boolean changed = radarProfile != fit || az != scanAzHalf || el != scanElHalf;
        if (radarProfile != fit) trackFile.loseObservations();
        radarProfile = fit;
        trackFile.setCapturePolicy(fit.captureSamples, fit.captureMinTicks);
        profileKnown = true;
        scanAzHalf = az;
        scanElHalf = el;
        while (candidateShipIds.size() > getMaxCandidates()) candidateShipIds.remove(candidateShipIds.size() - 1);
        if (changed) setChanged();
    }

    private boolean interleavedSearch() {
        return mode == AirborneMode.TWS && radarProfile.interleavedTws
                && scanAuto && scanCue.following() && !lockedShipIds.isEmpty();
    }

    public com.yourname.radaraddon.sensor.SensorDisplayField sensorField() { return sensorField; }

    public void setLastSensorFrame(com.yourname.radaraddon.sensor.RadarFrame frame) {
        this.lastSensorFrame = frame;
    }

    public com.yourname.radaraddon.sensor.RadarFrame lastSensorFrame() {
        return lastSensorFrame;
    }

    public float peekLastScanHeading() {
        return lastScanHeading;
    }
    /** 玩家扫描中心（世界方位）。没动过时是机头/阵面方位（光栅每次驻留刷新）。 */
    public float getScrScanAngle() { return manualCueHeld || Float.isNaN(userAzWorld) ? scrScanAngle : userAzWorld; }
    public float getScrScanEl() { return scrScanEl; }

    public String effectiveCallsign() {
        if (callsign != null && !callsign.isEmpty()) return callsign;
        return DataLinkRegistry.defaultCallsign(DataLinkRegistry.Kind.AIRBORNE, worldPosition);
    }

    public void setCallsign(String raw) {
        this.callsign = DataLinkRegistry.sanitizeCallsign(raw);
        setChanged();
        if (level instanceof ServerLevel sl && powered) publishLink(sl);
    }

    @Nullable
    public BlockPos getBoundAntennaPos() {
        return boundAnt;
    }

    public boolean isAntennaExclusive() {
        return antennaExclusive;
    }

    public void setAntennaBind(@Nullable BlockPos dish, boolean exclusive) {
        if (!java.util.Objects.equals(this.boundAnt, dish)) {
            trackFile.clear();
            searchResults.clear();
            burnByTarget.clear();
            rfReady = false;
            if (level instanceof ServerLevel sl) unlockAll(sl);
        }
        this.boundAnt = dish == null ? null : dish.immutable();
        this.antennaExclusive = dish != null && exclusive;
        setChanged();
    }

    private void publishLink(ServerLevel sl) {
        if (!powered || AntennaIndex.rfBlockOf(sl, worldPosition) == null) {
            DataLinkRegistry.unregister(sl, worldPosition);
            return;
        }
        long sid = ScanContext.ownShipId(sl, worldPosition);
        DataLinkRegistry.register(sl, worldPosition, stableRadarLocks(), java.util.Set.of(),
                DataLinkRegistry.Kind.AIRBORNE, sid, effectiveCallsign(),
                com.yourname.radaraddon.IffRegistry.get(sl, sid));
    }

    public void driveAntenna(Level sl) {
        if (sl == null || !powered) return;
        if (TrackingRadarBlockEntity.hasActiveLockOnShip(sl, ScanContext.ownShipId(sl, worldPosition), worldPosition)) {
            return;
        }
        AesaArrayBlockEntity aesa = AntennaIndex.findAesaForConsole(sl, worldPosition);
        if (aesa != null) {
            driveAesa(sl, aesa);
            return;
        }
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(sl, worldPosition);
        if (ant == null) return;
        if (mode == AirborneMode.HMS) {
            return;
        }
        if (mode == AirborneMode.STT) {
            float hdg = scrScanAngle;
            if (!lockedShipIds.isEmpty() && sl instanceof ServerLevel srv) {
                Vec3 tp = getObservedTargetPosition(lockedShipIds.get(0));
                if (tp != null) hdg = ant.headingToward(tp);
            }
            ant.commandStare(RadarAntennaBlockEntity.PRI_AIRBORNE_STT, hdg, worldPosition);
            return;
        }
        // AR-1b: commands to the bound antenna block are exactly the pre-AR-1 ones (the antenna is a shared block;
        // AR-1 must not change it). The raster beam is simulated in rasterContext only.
        if (mode == AirborneMode.SCR) {
            ant.commandSector(RadarAntennaBlockEntity.PRI_AIRBORNE_SCR, scrScanAngle, (float) SCR_HALF_ANGLE, worldPosition);
        } else {
            ant.commandSpin(RadarAntennaBlockEntity.PRI_AIRBORNE_TWS, worldPosition);
        }
    }

    private void driveAesa(Level sl, AesaArrayBlockEntity aesa) {
        if (mode == AirborneMode.HMS) {
            aesa.commandElectronic(0, 0, false);
            return;
        }
        if (mode == AirborneMode.STT) {
            float yaw = 0f;
            float pitch = 0f;
            if (!lockedShipIds.isEmpty() && sl instanceof ServerLevel srv) {
                Vec3 tp = getObservedTargetPosition(lockedShipIds.get(0));
                if (tp != null) {
                    Vec3 to = tp.subtract(aesa.worldCenter());
                    Vec3 bore = aesa.boresightWorld();
                    double tgtH = Math.toDegrees(Math.atan2(to.z, to.x));
                    yaw = (float) ScanContext.normalizeAngle(tgtH - aesa.headingDeg());
                    double tgtEl = Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z)));
                    double boreEl = Math.toDegrees(Math.atan2(bore.y, Math.hypot(bore.x, bore.z)));
                    pitch = (float) (tgtEl - boreEl);
                }
            }
            aesa.commandElectronic(yaw, pitch, false);
            return;
        }
        // AR-1: face the centre of the (tracking or player) scan volume; the wiggle animates the raster.
        float yaw = Float.isNaN(volAzWorld) ? 0f : (float) ScanContext.normalizeAngle(volAzWorld - aesa.headingDeg());
        Vec3 bore = aesa.boresightWorld();
        float pitch = Float.isNaN(volAzWorld) ? scrScanEl : (float) (volElWorld - ScanContext.pitchOf(bore));
        aesa.commandElectronic(yaw, net.minecraft.util.Mth.clamp(pitch,
                -AesaArrayBlockEntity.GIMBAL_MAX, AesaArrayBlockEntity.GIMBAL_MAX), true);
    }
    /** 火控/导弹取目标用：雷达锁优先，没有雷达锁时是光电头瞄锁（EO 锁不进 RWR / 数据链 / 雷达登记）。 */
    public List<Long> getLockedShipIds() {
        return EoHeadAimRules.fireControl(lockedShipIds, eoLockId);
    }
    public long getPrimaryLockedShipId() { return lockedShipIds.isEmpty() ? eoLockId : lockedShipIds.get(0); }
    public long getLockedShipId() { return getPrimaryLockedShipId(); }
    /** 只有雷达锁（会照射目标）。STT 波束、内核聚焦用这个。 */
    public List<Long> getRadarLockedShipIds() { return EoHeadAimRules.radiated(lockedShipIds, eoLockId); }
    /** Confirmed RF lock only, after its acquisition interval. EO and candidates are separate. */
    public boolean hasSettledRadarLock(long shipId) {
        RadarObservation observation = getRadarObservation(shipId);
        return lockedShipIds.contains(shipId) && observation != null && observation.stable();
    }
    public long getPrimaryRadarLockId() { return lockedShipIds.isEmpty() ? 0L : lockedShipIds.get(0); }
    public boolean isEoAim() { return eoAim; }
    public long getEoLockId() { return eoLockId; }
    public float getScanAzHalf() { return scanAzHalf; }
    public float getScanElHalf() { return scanElHalf; }
    public List<Long> getCandidates() { return new ArrayList<>(candidateShipIds); }

    public boolean isHeadTrackEnabled() { return headTrackEnabled; }

    @Nullable
    public BlockPos getLinkedLaserPod() { return linkedLaserPod; }

    public void setHeadTrackEnabled(boolean v, java.util.UUID playerUUID) {
        if (this.headTrackEnabled == v) return;
        this.headTrackEnabled = v;
        if (v) {
            HEADTRACK_PLAYERS.entrySet().removeIf(e -> e.getValue().equals(this.worldPosition));
            HEADTRACK_PLAYERS.put(playerUUID, this.worldPosition);
            PICTURE_HELD.put(playerUUID, this);
            AirborneFcrBlockEntity.clearGpsOperator(playerUUID);
        } else {
            HEADTRACK_PLAYERS.remove(playerUUID);
            if (!this.worldPosition.equals(PICTURE_VIEWERS.get(playerUUID))) {
                PICTURE_HELD.remove(playerUUID, this);
            }
        }
        setChanged();
        if (this.level instanceof ServerLevel sl) syncToClients(sl);
    }

    public boolean isBurnThroughActive() {
        long id = getPrimaryRadarLockId();
        return id != 0L && hasSettledRadarLock(id) && burnByTarget.getOrDefault(id, false);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, AirborneRadarBlockEntity e) {
        if (level.isClientSide) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        if (level instanceof ServerLevel slPic && (slPic.getGameTime() % 20L) == 0L) {
            e.pushRemembered(slPic);
        }
        if (!e.powered) {
            e.haltIfNeeded(level, pos);
            if (level instanceof ServerLevel sl && (SensorIdlePower.isGuiOrWatch(sl, pos) || e.hasRemoteViewer())) {
                if (!e.isUserPowerOff()) SensorIdlePower.wake(sl, pos);
                if ((sl.getGameTime() % 20L) == 0L) e.syncRemoteViewers(sl);
            }
            return;
        }
        e.idleHalted = false;
        if (level instanceof ServerLevel slIdle
                && SensorIdlePower.tickIdle(slIdle, pos, e, SensorIdlePower.airborneHudOrUse(slIdle, pos))) {
            return;
        }
        if (level instanceof ServerLevel slTouch) {
            long sid = ScanContext.ownShipId(slTouch, pos);
            if (sid != 0L) AirborneCrewBus.touchRadar(slTouch, sid, pos);
        }
        if (!SensorTickGate.shouldRun(level, pos)) {
            e.driveAntenna(level);
            return;
        }
        e.tickCounter++;
        ServerLevel sl = (ServerLevel) level;
        if (e.tickCounter % 80 == 0) e.rebindIffRegistry();
        BlockPos rf = AntennaIndex.rfBlockOf(sl, pos);
        if (rf == null) {
            e.aesaBound = false;
            if (e.rfReady) e.trackFile.loseObservations();
            e.rfReady = false;
            e.volAzWorld = Float.NaN;
            e.trackDwell = false;
            com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(sl, pos);
            DataLinkRegistry.unregister(sl, pos);
            if (e.mode != AirborneMode.HMS && !e.lockedShipIds.isEmpty()) e.unlockAll(sl);
            e.driveAntenna(sl);
            e.advanceTrackPicture(sl);
            if (e.tickCounter % 20 == 0) {
                e.refreshIffFriends(sl, ScanContext.forAirborne(e, sl, pos));
                e.performESM(sl, pos);
                e.scanMissiles(sl, pos);
                e.updateDataLink(sl);
            }
            if (e.tickCounter % 40 == 0) e.refreshLinkedLaserPod(sl);
            e.scanCue.reset();
            if (e.mode == AirborneMode.HMS && !e.lockedShipIds.isEmpty() && e.tickCounter % 5 == 0) e.updateTracking(sl, pos);
            if (e.tickCounter % 5 == 0) e.tickEoLock(sl);
            if (e.tickCounter % 20 == 0) e.maybeSyncToClients(sl, e.tickCounter % 40 == 0);
            if (e.tickCounter % 20 == 0) e.cleanupHeadTrack(sl);
            return;
        }
        AesaArrayBlockEntity fixedRf = AntennaIndex.getAesaIfPresent(sl, rf);
        e.aesaBound = fixedRf != null;
        e.applyRadarProfile(fixedRf != null ? fixedRf.radarProfile() : AirborneRadarProfile.MECHANICAL_PD);
        long sid = ScanContext.ownShipId(sl, pos);
        e.refreshJam(sl, pos);
        if (com.yourname.radaraddon.sensor.RadarJamRules.suppressed(e.getLastJam())) {
            e.degradeTracks(sl.getGameTime());
        }
        if (com.yourname.radaraddon.sensor.RadarJamRules.lockState(e.getLastJam())
                == com.yourname.radaraddon.sensor.JamLockState.BLIND && e.mode != AirborneMode.HMS && !e.lockedShipIds.isEmpty()) {
            e.unlockAll(sl);
        }
        if (e.rfReady) {
            com.yourname.radaraddon.guidance.RadiatingEmitterIndex.upsert(sl, pos, sid,
                    com.yourname.radaraddon.guidance.RadiatingEmitterKind.AIRBORNE, true, rf);
        } else {
            if (e.mode != AirborneMode.HMS && !e.lockedShipIds.isEmpty()) e.unlockAll(sl);
            e.scanCue.reset();
            e.volAzWorld = Float.NaN;
            e.trackDwell = false;
            com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(sl, pos);
            DataLinkRegistry.unregister(sl, pos);
        }
        e.driveAntenna(sl);

        // 按方块坐标错峰：同时加载的多架飞机不挤在同一 tick 扫描（也少触发同 tick 重复 ingest）
        boolean scanned;
        if (e.mode == AirborneMode.STT) {
            int scanEvery = e.radarProfile == AirborneRadarProfile.MECHANICAL_PD
                    ? MECH_SCAN_INTERVAL : e.radarProfile.dwellTicks;
            int phase = Math.floorMod(pos.hashCode(), scanEvery);
            scanned = (e.tickCounter + phase) % scanEvery == 0;
        } else {
            // AR-1: TWS / SCR raster, one dwell (one kernel query of the beam's cell) every DWELL_TICKS.
            scanned = e.mode != AirborneMode.HMS
                    && AirborneScanRaster.dwellStart(sl.getGameTime() + e.rasterStagger(), e.radarProfile.dwellTicks);
        }
        scanned = scanned && e.rfReady;
        if (scanned) e.performScan(sl, pos);
        else if (e.tickCounter % 20 == 0) {
            e.refreshIffFriends(sl, ScanContext.forAirborne(e, sl, pos));
        }
        if (e.tickCounter % 20 == 0) e.performESM(sl, pos);
        if (e.tickCounter % 20 == 0) e.scanMissiles(sl, pos);
        if (!e.lockedShipIds.isEmpty() && e.tickCounter % 5 == 0) e.updateTracking(sl, pos);
        e.advanceTrackPicture(sl);
        if (!e.lockedShipIds.isEmpty() && e.tickCounter % 100 == 0) e.applyRWR(sl);
        if (e.tickCounter % 20 == 0) e.updateDataLink(sl);
        if (e.tickCounter % 40 == 0) e.refreshLinkedLaserPod(sl);
        e.tickLockFollow(sl);
        if (e.tickCounter % 5 == 0) e.tickEoLock(sl);
        // Fast phased-array pictures keep the existing AESA 10-tick budget, including the 8-tick N036 scanner.
        int syncEvery = e.lockedShipIds.isEmpty() && !e.radarProfile.interleavedTws ? 20 : 10;
        if (e.tickCounter % syncEvery == 0) e.maybeSyncToClients(sl, e.tickCounter % 40 == 0);
        if (e.tickCounter % 20 == 0) e.cleanupHeadTrack(sl);
    }

    // === ??????????????????/???? ??????===
    private void cleanupHeadTrack(ServerLevel sl) {
        if (!headTrackEnabled) return;
        HEADTRACK_PLAYERS.entrySet().removeIf(entry -> {
            if (!entry.getValue().equals(this.worldPosition)) return false;
            var player = sl.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player == null) return true;
            Object ship = VS2ReflectionHelper.getShipManagingPos(sl, this.worldPosition);
            if (ship != null && player.level() != null) {
                Object at = VS2ReflectionHelper.getShipManagingPos(player.level(), player.blockPosition());
                if (at != null && VS2ReflectionHelper.getShipId(at) == VS2ReflectionHelper.getShipId(ship)) {
                    return false;
                }
            }
            return !ShipBlockAccess.isPlayerNear(player, sl, this.worldPosition, NetworkGuards.SENSOR_WATCH_RANGE);
        });
        // ?????????????????????
        boolean stillBound = HEADTRACK_PLAYERS.values().stream().anyMatch(p -> p.equals(this.worldPosition));
        if (!stillBound && headTrackEnabled) {
            headTrackEnabled = false;
            setChanged();
            syncToClients(sl);
        }
    }

    private void performScan(ServerLevel level, BlockPos pos) {
        if (!powered) return;
        externalReceiver = false;
        ScanContext base = ScanContext.forAirborne(this, level, pos);
        trackFile.setSourceKey(base.measurementKey);
        trackFile.setCapturePolicy(radarProfile.captureSamples, radarProfile.captureMinTicks);
        lastScanHeading = (float) base.headingDeg;
        Vec3 radarPos = base.origin;
        if (!base.dishBound || !base.feedOk) {
            if (rfReady) trackFile.loseObservations();
            rfReady = false;
            volAzWorld = Float.NaN;
            advanceTrackPicture(level);
            DataLinkRegistry.unregister(level, worldPosition);
            refreshIffFriends(level, base);
            setChanged();
            return;
        }
        long now = level.getGameTime();
        rfReady = true;
        int frameTicks = AirborneScanRaster.frameTicks(scanAzHalf, scanElHalf, radarProfile.dwellTicks);
        trackFile.setRevisitTicks(interleavedSearch()
                ? AirborneScanSchedule.mixedFrameTicks(frameTicks, radarProfile.dwellTicks) : frameTicks);
        ScanContext ctx = mode == AirborneMode.STT ? base : rasterContext(level, base, now);
        com.yourname.radaraddon.sensor.RadarFrame raw = null;
        if (com.yourname.radaraddon.sensor.SensorCore.enabled()) {
            try {
                var frames = com.yourname.radaraddon.radar.SensorScanOps.fillAirborneDwell(this, level, ctx);
                if (frames != null) raw = frames[0];
            } catch (Throwable t) {
                RadarAddonMod.LOGGER.warn("[sensor] airborne measurement failed; retaining observation memory", t);
            }
        }
        if (raw == null) {
            lastSensorFrame = null;
            trackFile.loseObservations();
        } else {
            acceptMeasuredFrame(raw, radarPos, now);
        }
        trackFile.prune(now);
        rebuildSearchResults(radarPos, now);
        refreshIffFriends(level, base);
        publishLocks(level);
        AirborneRadarDiagnostics.afterScan(this, level);
        setChanged();
    }

    private void acceptMeasuredFrame(com.yourname.radaraddon.sensor.RadarFrame raw, Vec3 radarPos, long now) {
            lastJam = raw.jam != null ? raw.jam : com.yourname.radaraddon.sensor.RadarJamVerdict.NONE;
            long primary = getPrimaryRadarLockId();
            for (AirborneRadarTarget t : com.yourname.radaraddon.radar.SensorScanOps.toAirborne(raw, radarPos, lastJam)) {
                if (t == null || t.shipId() == 0L || t.pos() == null || t.measurementTick == Long.MIN_VALUE
                        || t.measurementTick > now || now - t.measurementTick > 5L) continue;
                Vec3 v = t.vel() != null ? t.vel() : Vec3.ZERO;
                boolean suppressed = t.jammed() || decoyHoldUntil.getOrDefault(t.shipId(), 0L) > now;
                boolean reliable = trackFile.observe(t.shipId(), t.pos().x, t.pos().y, t.pos().z, v.x, v.y, v.z,
                        t.measurementTick, suppressed, t.iffFriend(), t.quality(), t.echoMargin,
                        t.positionErrorMeters(), t.velocityErrorMps(), t.targetDomain, t.sizeClass);
                RadarObservation observation = trackFile.observation(t.shipId(), now);
                var span = raw.spanOf(t.shipId());
                burnByTarget.put(t.shipId(), observation != null && observation.stable()
                        && span != null && span.jamNoise > 0.0 && span.burnRecovered);
                if (t.shipId() == primary && reliable) lockPainted = true;
                if (!t.iffFriend() && !suppressed) paintSerial++;
            }
    }

    /** Assembly receivers publish raw measurements, never a supplied true-position contact list. */
    public void ingestExternalRadarFrame(com.yourname.radaraddon.sensor.RadarFrame raw, ScanContext ctx,
                                          AirborneRadarProfile fit, long requestedId, int revisitTicks,
                                          boolean operational) {
        if (!(level instanceof ServerLevel sl)) return;
        long now = sl.getGameTime();
        externalReceiver = true;
        externalReceiverTick = now;
        externalRevisitTicks = Math.max(1, Math.min(120, revisitTicks));
        if (ctx != null) {
            externalOwnShipId = ctx.ownShipId;
            externalRadarOrigin = ctx.origin;
            trackFile.setSourceKey(ctx.measurementKey);
        }
        if (fit != null) applyRadarProfile(fit);
        trackFile.setRevisitTicks(externalRevisitTicks);
        trackFile.setCapturePolicy(radarProfile.captureSamples, radarProfile.captureMinTicks);
        rfReady = operational && ctx != null && ctx.dishBound && ctx.feedOk && raw != null;
        lastSensorFrame = rfReady ? raw : null;
        if (rfReady) acceptMeasuredFrame(raw, ctx.origin, now);
        else trackFile.loseObservations();
        trackFile.prune(now);
        forceLockId(requestedId);
        if (externalRadarOrigin != null) rebuildSearchResults(externalRadarOrigin, now);
        candidateShipIds.clear();
        for (AirborneRadarTarget target : searchResults) {
            if (target.shipId() != 0L && !target.iffFriend()
                    && !isIffFriend(sl, externalOwnShipId, target.shipId())) candidateShipIds.add(target.shipId());
            if (candidateShipIds.size() >= getMaxCandidates()) break;
        }
        // No Registry/DataLink entry at a contraption-local BlockPos. Actual query pulses carry illumination.
        setChanged();
    }

    /** 雷达画面 = 航迹档：刚照到的是实点，没再照到的按速度外推并带记忆龄（HUD 渐隐）。 */
    private void rebuildSearchResults(Vec3 radarPos, long now) {
        searchResults.clear();
        for (AirborneTrackSlot slot : trackFile.slots()) {
            RadarObservation observation = trackFile.observation(slot.id, now);
            if (observation != null && (!isRfReady() || mode == AirborneMode.HMS)) observation = observation.memoryAt(now);
            if (observation == null || !observation.usable()) continue;
            Vec3 at = new Vec3(observation.x, observation.y, observation.z);
            Vec3 velocity = new Vec3(observation.vx, observation.vy, observation.vz);
            searchResults.add(new AirborneRadarTarget(slot.id, at, velocity, at.distanceTo(radarPos),
                    observation.jammed, observation.friend, observation.ageTicks, observation.quality,
                    AirborneTrackQuality.state(slot, now), observation.captureState, observation.captureProgress,
                    observation.positionErrorMeters, observation.velocityErrorMps, observation.echoMargin,
                    observation.measurementTick, slot.targetDomain, slot.sizeClass));
        }
    }

    /** Age estimates even while no new dwell is available; IFF remains a separate live input. */
    private void advanceTrackPicture(ServerLevel sl) {
        long now = sl.getGameTime();
        decoyHoldUntil.entrySet().removeIf(e -> e.getValue() <= now);
        Vec3 origin = airborneOrigin(sl);
        List<AirborneRadarTarget> friends = new ArrayList<>();
        for (AirborneRadarTarget t : searchResults) {
            if (t != null && t.iffFriend() && t.pos() != null
                    && t.pos().distanceToSqr(origin) <= (double) IFF_SEARCH_RANGE * IFF_SEARCH_RANGE) friends.add(t);
        }
        trackFile.prune(now);
        rebuildSearchResults(origin, now);
        for (AirborneRadarTarget t : friends) replaceContact(t);
        com.yourname.radaraddon.radar.SensorScanOps.ensureSuppressedContact(searchResults, origin, getLastJam());
        AirborneRadarDiagnostics.afterScan(this, sl);
    }

    private void degradeTracks(long now) {
        for (AirborneTrackSlot s : trackFile.slots()) {
            if (!s.friend && !s.jammed) {
                trackFile.observe(s.id, s.x, s.y, s.z, s.vx, s.vy, s.vz, now, true, false, s.quality);
            }
        }
    }

    private void decoyBreak(long id, long now) {
        decoyHoldUntil.put(id, now + 40L);
        AirborneTrackSlot s = trackFile.get(id);
        if (s != null) trackFile.observe(id, s.x, s.y, s.z, s.vx, s.vy, s.vz, now, true, s.friend, s.quality);
        if (!lockedShipIds.isEmpty() && lockedShipIds.get(0) == id) lockPainted = false;
    }

    private int rasterStagger() {
        return Math.floorMod(worldPosition.hashCode(), radarProfile.dwellTicks);
    }

    /**
     * AR-1 光栅驻留：扫描空域（玩家设的，或锁定后钉在目标上的小空域）里这一 tick 的波束格。
     * AESA 相对阵面电扫；绑普通雷达天线块（非 AESA）时相对机头在逻辑层模拟，天线块本身的指令不变。
     */
    private ScanContext rasterContext(ServerLevel level, ScanContext base, long now) {
        AesaArrayBlockEntity aesa = AntennaIndex.findAesaForConsole(level, worldPosition);
        Vec3 ref = aesa != null ? aesa.boresightWorld() : noseDir(level);
        if (ref == null || ref.lengthSqr() < 1e-8) ref = ScanContext.headingToDir(base.headingDeg);
        ref = ref.normalize();
        double refAz = aesa != null ? aesa.headingDeg() : ScanContext.headingOf(ref);
        double refEl = ScanContext.pitchOf(ref);
        boolean scr = mode == AirborneMode.SCR;
        float azHalf = scr ? Math.min(scanAzHalf, AirborneScanRaster.SCR_AZ_HALF) : scanAzHalf;
        float elHalf = scr ? Math.min(scanElHalf, AirborneScanRaster.SCR_EL_HALF) : scanElHalf;
        long scanTick = now + rasterStagger();
        boolean mixed = interleavedSearch();
        // A brief capture can postpone a search bar until a later sweep; query cadence stays unchanged.
        boolean acquiring = mixed && trackFile.prioritizeCapture(getPrimaryRadarLockId(), now, radarProfile.dwellTicks);
        trackDwell = scanCue.following() && (!mixed || acquiring
                || AirborneScanSchedule.trackDwell(scanTick, radarProfile.dwellTicks));
        double yawC;
        double pitchC;
        if (trackDwell) {
            // This slot follows an observed/extrapolated track, not another mini search raster.
            // Keep query cadence unchanged and illuminate its known direction every tracking slot.
            azHalf = Math.min(azHalf, AirborneScanRaster.BEAM_AZ_HALF);
            elHalf = Math.min(elHalf, AirborneScanRaster.BAR_EL_HALF + AirborneScanRaster.BEAM_EL_PAD);
            yawC = ScanContext.normalizeAngle(scanCue.az() - refAz);
            pitchC = net.minecraft.util.Mth.clamp(scanCue.el() - refEl,
                    -radarProfile.maxElHalf, radarProfile.maxElHalf);
        } else {
            yawC = manualCueHeld ? ScanContext.normalizeAngle(scrScanAngle - refAz) : 0.0;
            pitchC = AirborneScanRaster.clampCenterEl(scrScanEl);
        }
        double yawLimit = Math.max(0.0, radarProfile.maxAzHalf - azHalf);
        double pitchLimit = Math.max(0.0, radarProfile.maxElHalf - elHalf);
        yawC = net.minecraft.util.Mth.clamp(yawC, -yawLimit, yawLimit);
        pitchC = net.minecraft.util.Mth.clamp(pitchC, -pitchLimit, pitchLimit);
        double yawUser = manualCueHeld ? ScanContext.normalizeAngle(scrScanAngle - refAz) : 0.0;
        double userYawLimit = Math.max(0.0, radarProfile.maxAzHalf - scanAzHalf);
        double userPitchLimit = Math.max(0.0, radarProfile.maxElHalf - scanElHalf);
        yawUser = net.minecraft.util.Mth.clamp(yawUser, -userYawLimit, userYawLimit);
        double pitchUser = net.minecraft.util.Mth.clamp(scrScanEl, -userPitchLimit, userPitchLimit);
        Vec3 userAxis = aesa != null ? ScanContext.steer(ref, yawUser, pitchUser)
                : ScanContext.dirFromHeadingPitch(refAz + yawUser, refEl + pitchUser);
        userAzWorld = (float) ScanContext.headingOf(userAxis);
        userElWorld = (float) ScanContext.pitchOf(userAxis);
        long dwellTick = mixed && !trackDwell
                ? (long) Math.floor(AirborneScanSchedule.searchTick(scanTick, radarProfile.dwellTicks)) : scanTick;
        float[] d = AirborneScanRaster.dwell(dwellTick, azHalf, elHalf, radarProfile.dwellTicks);
        if(trackDwell){d[0]=0;d[1]=azHalf;d[2]=0;d[3]=elHalf;}
        double yaw = net.minecraft.util.Mth.clamp(yawC + d[0], -radarProfile.maxAzHalf, radarProfile.maxAzHalf);
        double pitch = net.minecraft.util.Mth.clamp(pitchC + d[2], -radarProfile.maxElHalf, radarProfile.maxElHalf);
        Vec3 beam = aesa != null ? ScanContext.steer(ref, yaw, pitch)
                : ScanContext.dirFromHeadingPitch(refAz + yaw, refEl + pitch);
        Vec3 volumeAxis = aesa != null ? ScanContext.steer(ref, yawC, pitchC)
                : ScanContext.dirFromHeadingPitch(refAz + yawC, refEl + pitchC);
        volAzWorld = (float) ScanContext.headingOf(volumeAxis);
        volElWorld = (float) ScanContext.pitchOf(volumeAxis);
        volAzHalfEff = azHalf;
        volElHalfEff = elHalf;
        return base.withBeam(beam, d[1], d[3]);
    }

    /** 机头方向（世界）。绑普通雷达天线块（非 AESA）时扫描空域相对它；不在船上时用玩家设的方位。 */
    private Vec3 noseDir(ServerLevel level) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, worldPosition);
        Vec3 fwd = ship != null ? VS2ReflectionHelper.getShipNose(ship) : null;
        if (fwd != null && fwd.lengthSqr() > 1e-8) return fwd;
        return ScanContext.headingToDir(scrScanAngle);
    }

    /**
     * AR-1 锁定即跟踪：雷达锁的扫描中心跟目标（照不到时按航迹档外推）；
     * 连续 {@link AirborneScanCue#LOST_LOCK_TICKS} 没照到就拆锁，扫描回到玩家空域。
     */
    private void tickLockFollow(ServerLevel sl) {
        long id = lockedShipIds.isEmpty() ? 0L : lockedShipIds.get(0);
        if (!powered || mode == AirborneMode.HMS || id == 0L) {
            scanCue.reset();
            lockPainted = false;
            return;
        }
        long now = sl.getGameTime();
        boolean painted = lockPainted;
        lockPainted = false;
        Vec3 tp = null;
        double[] ex = trackFile.extrapolate(id, now);
        if (ex != null) tp = new Vec3(ex[0], ex[1], ex[2]);
        Vec3 origin = airborneOrigin(sl);
        float az = Float.NaN;
        float el = Float.NaN;
        if (tp != null && origin != null && scanAuto) {
            Vec3 to = tp.subtract(origin);
            az = (float) Math.toDegrees(Math.atan2(to.z, to.x));
            el = (float) ScanContext.pitchOf(to);
        }
        if (scanCue.tick(now, id, painted, !Float.isNaN(az), az, el)) {
            unlock(id, sl);
        }
        if (!scanAuto) scanCue.hold();
    }

    // === AR-1 光电头瞄 ===

    public void setEoAim(boolean on, ServerLevel sl, @Nullable ServerPlayer player) {
        if (on) {
            refreshLinkedLaserPod(sl);
            if (linkedLaserPod == null) {
                if (player != null) {
                    player.displayClientMessage(Component.literal(EoHeadAimRules.message(EoHeadAimRules.NO_POD)), true);
                }
                on = false;
            }
        }
        if (eoAim != on) {
            eoAim = on;
            if (!on) clearEoLock(sl, null);
            setChanged();
            if (player != null) {
                player.displayClientMessage(Component.literal(on ? "§a光电头瞄 开（准星对准 400 格内目标按 F 锁定）"
                        : "§7光电头瞄 关"), true);
            }
        }
        syncToClients(sl);
    }

    /** 光电锁定请求。返回 {@link EoHeadAimRules} 结果码；对已锁的同一目标再按 = 解锁，返回 -1。 */
    public int lockEo(long shipId, ServerLevel level, ServerPlayer player) {
        ServerLevel home = this.level instanceof ServerLevel sl ? sl : level;
        if (player == null || home == null) return EoHeadAimRules.NO_TARGET;
        if (shipId != 0L && shipId == eoLockId) {
            clearEoLock(home, null);
            return -1;
        }
        if (linkedLaserPod == null) refreshLinkedLaserPod(home);
        Vec3 tp = shipId == 0L ? null : getTargetWorldPos(home, shipId);
        Vec3 eye = player.getEyePosition(1.0f);
        Vec3 look = player.getLookAngle();
        long own = ScanContext.ownShipId(home, worldPosition);
        boolean isOwn = shipId != 0L && com.yourname.radaraddon.radar.OwnAirframe.isOwn(home, own, shipId);
        boolean friend = shipId != 0L && isIffFriend(home, own, shipId);
        double dist = tp == null ? 0.0 : tp.distanceTo(eye);
        double cone = tp == null ? 180.0
                : EoHeadAimRules.coneDeg(eye.x, eye.y, eye.z, look.x, look.y, look.z, tp.x, tp.y, tp.z);
        boolean los = tp != null && eoLos(home, eye, tp, own, shipId);
        int code = EoHeadAimRules.acquire(eoAim, linkedLaserPod != null, tp != null, isOwn, friend, dist, cone, los);
        if (code != EoHeadAimRules.OK) return code;
        // One primary target: the EO lock replaces radar locks, which stop illuminating.
        if (!lockedShipIds.isEmpty()) unlockAll(home);
        eoLockId = shipId;
        eoLosMiss = 0;
        eoLockPlayer = player.getUUID();
        publishEoSupport(home, own);
        setChanged();
        syncToClients(home);
        return EoHeadAimRules.OK;
    }

    public void clearEoLock(ServerLevel sl, @Nullable String why) {
        if (eoLockId == 0L) return;
        withdrawEoSupport(sl);
        eoLockId = 0L;
        eoLosMiss = 0;
        if (why != null && eoLockPlayer != null && sl.getServer() != null) {
            ServerPlayer p = sl.getServer().getPlayerList().getPlayer(eoLockPlayer);
            if (p != null) p.displayClientMessage(Component.literal(why), true);
        }
        eoLockPlayer = null;
        setChanged();
        syncToClients(sl);
    }

    private void withdrawEoSupport(ServerLevel sl) {
        if (eoLockId == 0L || sl == null) return;
        String dim = sl.dimension().location().toString();
        long own = ScanContext.ownShipId(sl, worldPosition);
        long[] airframe = own != 0L ? com.yourname.radaraddon.radar.OwnAirframe.members(sl, own) : new long[]{0L};
        if (airframe == null || airframe.length == 0) airframe = new long[]{own};
        for (long ship : airframe) com.yourname.radaraddon.guidance.EoGuidanceSupport.withdraw(dim, eoLockId, ship);
    }

    /** 已上的光电锁：吊舱看得见就保持（不看准星锥），超距/遮挡太久/吊舱没了/变友方就拆。 */
    private void tickEoLock(ServerLevel sl) {
        if (eoLockId == 0L) return;
        Vec3 tp = getTargetWorldPos(sl, eoLockId);
        Vec3 from = linkedLaserPod != null ? VsShipCache.getBlockWorldPos(sl, linkedLaserPod) : airborneOrigin(sl);
        long own = ScanContext.ownShipId(sl, worldPosition);
        boolean los = tp != null && from != null && eoLos(sl, from, tp, own, eoLockId);
        eoLosMiss = los ? 0 : eoLosMiss + 5;
        double dist = tp == null || from == null ? Double.MAX_VALUE : tp.distanceTo(from);
        int code = EoHeadAimRules.hold(eoAim && powered, linkedLaserPod != null, tp != null,
                isIffFriend(sl, own, eoLockId), dist, eoLosMiss);
        if (code != EoHeadAimRules.OK) {
            clearEoLock(sl, "§e光电锁定丢失" + (code == EoHeadAimRules.OUT_OF_RANGE ? "：超出 440 格"
                    : code == EoHeadAimRules.NO_LOS ? "：视线被遮挡" : ""));
            return;
        }
        publishEoSupport(sl, own);
    }

    /**
     * AR-1b：光电锁支援本机发射的半主动雷达弹（吊舱跟踪 + 数据链代替照射）。整架飞机（含附属船上的挂架）都登记；
     * 不进雷达登记 / 照射索引，被锁目标 RWR 不报。
     */
    private void publishEoSupport(ServerLevel sl, long own) {
        String dim = sl.dimension().location().toString();
        long now = sl.getGameTime();
        long[] airframe = own != 0L ? com.yourname.radaraddon.radar.OwnAirframe.members(sl, own) : new long[]{0L};
        if (airframe == null || airframe.length == 0) airframe = new long[]{own};
        for (long ship : airframe) {
            com.yourname.radaraddon.guidance.EoGuidanceSupport.publish(dim, eoLockId, ship, now);
        }
    }

    /** 视线：只打已加载区块（未加载当空气），跳过本机；打到目标船本身或贴着目标算看得见。 */
    private static boolean eoLos(ServerLevel sl, Vec3 from, Vec3 to, long own, long target) {
        var hit = com.yourname.radaraddon.vs2.WorldShipRayClip.clip(sl, from, to, own);
        if (hit == null || hit.miss()) return true;
        if (hit.shipId() != 0L && (hit.shipId() == target
                || com.yourname.radaraddon.radar.OwnAirframe.isOwn(sl, own, hit.shipId()))) {
            return true;
        }
        return hit.location().distanceTo(from) + 12.0 >= from.distanceTo(to);
    }

    public int getIffCode() {
        return iffCode;
    }

    public void setIffCode(int code, long shipId) {
        setIffCode(code, shipId, null);
    }

    public void setIffCode(int code, long shipId, @Nullable ServerPlayer player) {
        this.iffCode = IffRegistry.clamp(code);
        setChanged();
        if (!(level instanceof ServerLevel sl)) return;
        long sid = shipId;
        if (sid == 0L && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
            if (ship != null) sid = VS2ReflectionHelper.getShipId(ship);
        }
        if (sid != 0L) IffRegistry.setByPlayer(sl, sid, this.iffCode, "airborneradar@ship=" + sid, player);
        refreshIffFriends(sl, ScanContext.forAirborne(this, sl, worldPosition));
        maybeSyncToClients(sl, true);
        broadcastBlock(sl);
    }

    /**
     * 本机 IFF 码。AR-2：在船上时一律以船码为准（N0「一船一码」，雷达/近防/电台任一处改的都是它）；
     * 以前方块缓存码优先，别的设备改了船码后这里最多 80 tick 还按旧码认敌我，内核快照却已按新船码。
     */
    private int ownIff(ServerLevel sl, long myShipId) {
        if (myShipId != 0L) return IffRegistry.get(sl, myShipId);
        return iffCode;
    }

    private boolean isIffFriend(ServerLevel sl, long myShipId, long otherId) {
        if (otherId == 0L || otherId == myShipId) return false;
        int mine = ownIff(sl, myShipId);
        if (mine != 0) {
            int other = IffRegistry.get(sl, otherId);
            if (other != 0 && other == mine) return true;
        }
        return IffRegistry.isFriend(sl, myShipId, otherId);
    }

    /** Direct IFF/EO/HMS observations already have permission to use this cached body. No world query. */
    private static AirborneRadarTarget classifyDirect(ServerLevel sl, AirborneRadarTarget target, VsShipCache.CachedShip ship) {
        if (ship == null || sl.getGameTime() < ship.updateTick() || sl.getGameTime() - ship.updateTick() > 5) return target;
        var snapshot = com.yourname.radaraddon.sensor.SensorCore.snapshot(com.yourname.radaraddon.radar.SensorPlatform.dimKey(sl));
        int ground = snapshot != null && sl.getGameTime() >= snapshot.gameTime && sl.getGameTime() - snapshot.gameTime <= 5
                ? snapshot.heightAt(target.pos().x, target.pos().z) : Integer.MIN_VALUE;
        return target.withClassification(com.yourname.radaraddon.sensor.RadarTargetClass.domain(
                target.pos().y, ship.dy(), ground, sl.getSeaLevel(), false),
                com.yourname.radaraddon.sensor.RadarTargetClass.size(ship.dx(), ship.dy(), ship.dz()));
    }

    /** 协同 IFF：不依赖碟/馈源。同码或 TAOV 友军全向上图。 */
    private void refreshIffFriends(ServerLevel sl, ScanContext ctx) {
        if (!powered) {
            searchResults.removeIf(AirborneRadarTarget::iffFriend);
            return;
        }
        Set<Long> live = new HashSet<>();
        Vec3 origin = ctx.origin;
        long myId = ctx.ownShipId;
        for (VsShipCache.CachedShip ship : VsShipCache.queryAround(sl, origin, IFF_SEARCH_RANGE, Double.NEGATIVE_INFINITY)) {
            long id = ship.id();
            if (id <= 0 || ctx.isOwn(id)) continue;
            if (!isIffFriend(sl, myId, id)) continue;
            if (!ctx.targetVisible(ship.pos())) continue;
            if (!radarAccepts(sl, id)) continue; // AIR-GND-1: AAM picture
            live.add(id);
            replaceContact(classifyDirect(sl, new AirborneRadarTarget(id, ship.pos(), ship.vel() != null ? ship.vel() : Vec3.ZERO,
                    ship.pos().distanceTo(origin), false, true), ship));
        }
        for (var g : com.yourname.radaraddon.carrier.GhostAircraftRegistry.inRange(sl, origin, IFF_SEARCH_RANGE)) {
            if (ctx.isOwn(g.hostShipId())) continue;
            if (!isIffFriend(sl, myId, g.hostShipId())) continue;
            if (!ctx.targetVisible(g.pos())) continue;
            live.add(g.id());
            replaceContact(new AirborneRadarTarget(g.id(), g.pos(), g.vel(), g.pos().distanceTo(origin), false, true).withClassification(2, 1));
        }
        // A cooperative 8 km refresh must not erase an actually observed RF friend at 12/16 km.
        // A raw IFF contact has no RF slot, so it still disappears when it leaves cooperative range.
        long now = sl.getGameTime();
        searchResults.removeIf(t -> {
            if (!t.iffFriend() || live.contains(t.shipId())) return false;
            AirborneTrackSlot slot = trackFile.get(t.shipId());
            return t.pos().distanceToSqr(origin) <= (double) IFF_SEARCH_RANGE * IFF_SEARCH_RANGE
                    || slot == null || !slot.friend || trackFile.age(t.shipId(), now) >= AirborneTrackFile.MEMORY_TICKS;
        });
    }

    private void replaceContact(AirborneRadarTarget t) {
        searchResults.removeIf(x -> x.shipId() == t.shipId());
        searchResults.add(t);
    }

    private GuidanceMode guidanceMode = GuidanceMode.PROPORTIONAL;

    public GuidanceMode getGuidanceMode() { return guidanceMode; }
    public void setGuidanceMode(GuidanceMode mode) {
        if (this.guidanceMode == mode) return;
        this.guidanceMode = mode;
        setChanged();
        if (this.level != null && !this.level.isClientSide) {
            syncToClients((ServerLevel) this.level);
            RadarAddonNetwork.sendToNearbyPlayers((ServerLevel) this.level, worldPosition,
                    new com.yourname.radaraddon.network.GuidanceModeSyncPacket(worldPosition, mode.name(), false));
        }
    }

    private void performESM(ServerLevel level, BlockPos pos) {
        long myShipId = getMyShipId(level, pos);
        if (myShipId == 0) return;
        Vec3 myPos = VsShipCache.getBlockWorldPos(level, pos);
        EwRwrOut out = new EwRwrOut();
        EwRwrSampler.sample(level, myShipId, myPos, out);
        isLocked = out.locked;
        threatDirection = out.threatDir;
        threatRadarPos = out.radarPos;
        threatRadarShipId = out.radarShipId;
        missileThreatActive = false;
        missileThreatDir = -1;
        var inbound = RwrScan.nearestInbound(level, myShipId, myPos, CombatRangeConfig.ESM_MISSILE);
        if (inbound != null) {
            missileThreatDir = inbound.sector8();
            missileThreatActive = true;
        }
    }

    private void scanMissiles(ServerLevel level, BlockPos pos) {
        Vec3 radarPos = VsShipCache.getRadarWorldPos(level, pos);
        long myShipId = getMyShipId(level, pos);
        missileTracks.clear();
        for (var entry : com.yourname.radaraddon.ActiveMissileIndex.query(level, radarPos, MISSILE_SCAN_RANGE)) {
            Entity ent = com.yourname.radaraddon.ActiveMissileIndex.resolve(level, entry.id());
            if (ent == null || !ent.isAlive()) continue;
            if (com.yourname.radaraddon.BreadMissileVsSafety.isFlameProjectile(ent)
                    || com.yourname.radaraddon.BreadMissileVsSafety.isDecoyProjectile(ent)) continue;
            if (RwrScan.isClutter(ent) || IncomingMunitionFilter.isInterceptor(ent)) continue;
            if (!RwrScan.isMunition(ent)) continue;
            double dist = ent.position().distanceTo(radarPos);
            if (dist > MISSILE_SCAN_RANGE) continue;
            boolean friendly = IncomingMunitionFilter.ignoreForWarnAndAps(level, myShipId, radarPos, ent);
            long aim = ent.getPersistentData().getLong("target_ship");
            if (aim == 0L) aim = ent.getPersistentData().getLong("ai_target_ship");
            boolean active = seekerActive(level, ent, aim);
            Vec3 aimPos = resolveAim(level, ent, aim);
            missileTracks.add(new AirborneMissileTrack(
                    ent.getUUID(), ent.position(), ent.getDeltaMovement(), dist, friendly, aim, active, aimPos));
        }
    }

    /** 还有目标船或坐标锁才算在指引。脱锁清掉 target_ship 之后返回 null。 */
    private static Vec3 resolveAim(ServerLevel level, Entity ent, long aim) {
        if (com.yourname.radaraddon.guidance.RadarGuidanceLink.managed(ent)) {
            return com.yourname.radaraddon.guidance.RadarGuidanceLink.position(
                    com.yourname.radaraddon.guidance.RadarGuidanceLink.effective(level, ent, aim));
        }
        if (aim != 0L && level != null) {
            var ship = VsShipCache.get(level, aim);
            if (ship.isPresent() && ship.get().pos() != null) {
                return ship.get().predictedPos(level.getGameTime());
            }
            var vir = VirtualTargetRegistry.get(level, aim);
            if (vir.isPresent()) return vir.get().worldPos();
            var ghost = com.yourname.radaraddon.carrier.GhostAircraftRegistry.get(level, aim);
            if (ghost.isPresent()) return ghost.get().pos();
        }
        CompoundTag tag = ent.getPersistentData();
        if (aim == 0L && tag.contains("target_x")) {
            return new Vec3(tag.getDouble("target_x"), tag.getDouble("target_y"), tag.getDouble("target_z"));
        }
        return null;
    }

    private static boolean seekerActive(ServerLevel level, Entity ent, long aim) {
        if (com.yourname.radaraddon.guidance.RadarGuidanceLink.managed(ent)) {
            if (level == null) return false;
            var runtime = com.yourname.radaraddon.guidance.MissileSeekerRuntime.get(ent.getUUID());
            var observed = runtime.seekerTracks.observation(aim, level.getGameTime());
            return runtime.seekerActive && observed != null && observed.stable();
        }
        if (aim == 0L || level == null) return false;
        var ship = VsShipCache.get(level, aim);
        if (ship.isEmpty() || ship.get().pos() == null) return false;
        double d = ent.position().distanceTo(ship.get().predictedPos(level.getGameTime()));
        double gate = com.yourname.radaraddon.guidance.MissileSeekerRuntime.TERMINAL_RANGE;
        var kind = com.yourname.radaraddon.guidance.aam.AamKind.fromEntity(ent);
        if (kind.isAam()) {
            double pitbull = com.yourname.radaraddon.guidance.aam.AamProfile.of(kind).pitbullRange();
            if (pitbull > 1.0) gate = pitbull;
        }
        return d <= gate;
    }

    private void updateTracking(ServerLevel level, BlockPos pos) {
        ScanContext ctx = ScanContext.forAirborne(this, level, pos);
        Vec3 radarPos = ctx.origin;
        boolean changed = false;
        Iterator<Long> it = lockedShipIds.iterator();
        while (it.hasNext()) {
            long shipId = it.next();
            boolean remove = !radarAccepts(level, shipId) || ctx.isOwn(shipId)
                    || isIffFriend(level, ctx.ownShipId, shipId);
            if (mode == AirborneMode.HMS) {
                Vec3 target = getTargetWorldPos(level, shipId);
                remove |= target == null || target.distanceTo(hmsOrigin(level, radarPos)) > HMS_RANGE;
            } else {
                RadarObservation observation = getRadarObservation(shipId);
                remove |= observation == null || !observation.usable();
                if (!remove && observation != null) {
                    Vec3 estimated = new Vec3(observation.x, observation.y, observation.z);
                    if (DecoyBreakLock.tryBreakRadar(level, estimated, 5)) {
                        decoyBreak(shipId, level.getGameTime());
                    }
                    // Losing quality withdraws illumination/launch authority immediately; bounded memory may reacquire.
                    if (!observation.stable()) burnByTarget.put(shipId, false);
                }
            }
            if (remove) {
                removeLockInternal(shipId);
                it.remove();
                changed = true;
            }
        }
        if (!lockedShipIds.isEmpty()) {
            Vec3 observed = getObservedTargetPosition(lockedShipIds.get(0));
            if (observed != null) {
                Vec3 to = observed.subtract(radarPos);
                double bearing = Math.toDegrees(Math.atan2(to.z, to.x));
                double diff = normalizeAngle(bearing - antennaAngle);
                antennaAngle += Math.signum(diff) * Math.min(Math.abs(diff), 5.0);
            }
        }
        publishLocks(level);
        if (changed) {
            setChanged();
            syncToClients(level);
        }
    }

    private void removeLockInternal(long shipId) {
        missCounts.remove(shipId);
        trackFile.releaseCapture(shipId);
        burnByTarget.remove(shipId);
    }

    public com.yourname.radaraddon.sensor.RadarJamVerdict getLastJam() {
        return lastJam != null ? lastJam : com.yourname.radaraddon.sensor.RadarJamVerdict.NONE;
    }

    private void refreshJam(ServerLevel level, BlockPos pos) {
        externalReceiver = false;
        ScanContext ctx = ScanContext.forAirborne(this, level, pos);
        trackFile.setSourceKey(ctx.measurementKey);
        boolean ready = ctx.dishBound && ctx.feedOk;
        if (rfReady && !ready) trackFile.loseObservations();
        rfReady = ready;
        com.yourname.radaraddon.sensor.RadarQuery q = com.yourname.radaraddon.radar.SensorScanOps.queryFrom(
                ctx, level, com.yourname.radaraddon.sensor.RadarQueryMode.RWS);
        com.yourname.radaraddon.radar.SensorScanOps.fillJamFields(q, level, ctx.ownShipId, ctx.origin, true, true);
        lastJam = com.yourname.radaraddon.radar.SensorScanOps.jamVerdict(level, q);
    }

    /** TWS yellow-cue capacity belongs to the fitted radar; other modes retain one cue. */
    public int getMaxCandidates() {
        if (mode != AirborneMode.TWS) return 1;
        return radarProfile.candidates;
    }

    public boolean isAesaBound() {
        return aesaBound;
    }

    /** Computational window for compatibility callers; never authorizes acquisition. */
    public double lockRange() {
        return level instanceof ServerLevel sl
                ? com.yourname.radaraddon.radar.RadarQueryWindow.forReceiver(sl, airborneOrigin(sl), 10_000.0)
                : 40_000.0;
    }

    // === TWS?????????????????===
    public boolean addCandidate(long shipId) {
        if (candidateShipIds.contains(shipId)) return false;
        if (isOwnAirframe(shipId)) return false;
        int max = getMaxCandidates();
        if (candidateShipIds.size() >= max) {
            if (this.level instanceof ServerLevel sl) {
                double newDist = getShipDistance(sl, shipId);
                if (newDist < 0) return false;
                long farthestId = -1;
                double farthestDist = -1;
                for (long cid : candidateShipIds) {
                    double d = getShipDistance(sl, cid);
                    if (d > farthestDist) {
                        farthestDist = d;
                        farthestId = cid;
                    }
                }
                if (farthestId != -1 && newDist < farthestDist) {
                    removeCandidate(farthestId, false);
                } else {
                    return false;
                }
            } else {
                return false;
            }
        }
        candidateShipIds.add(shipId);
        setChanged();
        if (this.level instanceof ServerLevel sl) syncToClients(sl);
        return true;
    }

    public void removeCandidate(long shipId) {
        removeCandidate(shipId, true);
    }

    public void removeCandidate(long shipId, boolean dropLock) {
        if (candidateShipIds.remove(shipId)) {
            if (dropLock && this.level instanceof ServerLevel sl && lockedShipIds.contains(shipId)) {
                unlock(shipId, sl);
            }
            setChanged();
            if (this.level instanceof ServerLevel sl) syncToClients(sl);
        }
    }

    private long lastWsoCueId;

    /** 武器官反喊：写入黄框候选，不改绿锁。 */
    public void offerWsoCue(long shipId) {
        if (shipId == 0L || isOwnAirframe(shipId)) return;
        // AIR-GND-1: a WSO ground / ship designation stays the WSO's (GPS / pod); it is not an air cue.
        if (level instanceof ServerLevel cueLevel && !radarAccepts(cueLevel, shipId)) return;
        boolean same = lastWsoCueId == shipId && candidateShipIds.contains(shipId);
        lastWsoCueId = shipId;
        if (lockedShipIds.contains(shipId)) return;
        if (!candidateShipIds.contains(shipId)) {
            candidateShipIds.add(0, shipId);
            while (candidateShipIds.size() > Math.max(1, getMaxCandidates())) {
                candidateShipIds.remove(candidateShipIds.size() - 1);
            }
            same = false;
        }
        if (same) return;
        setChanged();
        if (level instanceof ServerLevel sl) syncToClients(sl);
    }

    public long peekWsoCue() {
        return lastWsoCueId;
    }

    /** 驾驶员接手或武器官移交：写绿锁，不让武器官 BE 直接改 lockedShipIds。 */
    public boolean acceptWsoHandoff(long shipId, ServerLevel level) {
        long id = shipId != 0L ? shipId : lastWsoCueId;
        if (id == 0L) return false;
        // A handoff is taken once; a cue the pilot dropped must not come back on every press, nor from out of range.
        if (id == lastWsoCueId) lastWsoCueId = 0L;
        if (!inLockRange(level, id)) return false;
        applyLock(id, level);
        return lockedShipIds.contains(id);
    }

    /** A visible measured contact can be requested; only subsequent observations grant stable capture. */
    private boolean inLockRange(ServerLevel level, long shipId) {
        RadarObservation observation = getRadarObservation(shipId);
        return isRfReady() && observation != null && observation.usable() && !observation.friend;
    }

    /** HUD 黄框表：只换候选，已锁绿框不动。 */
    public void setCues(List<Long> ids, ServerLevel level) {
        int max = getMaxCandidates();
        List<Long> next = new ArrayList<>();
        if (ids != null) {
            for (long id : ids) {
                if (id == 0 || next.contains(id) || isOwnAirframe(id)) continue;
                next.add(id);
                if (next.size() >= max) break;
            }
        }
        if (next.equals(candidateShipIds)) return;
        candidateShipIds.clear();
        candidateShipIds.addAll(next);
        setChanged();
        syncToClients(level);
    }

    /** Request capture of a measured contact, including bounded memory used for reacquisition. */
    public void lock(long shipId, ServerLevel level) {
        lock(shipId, level, null);
    }

    public void lock(long shipId, ServerLevel level, Player actor) {
        if (shipId == 0L) return;
        ServerLevel home = this.level instanceof ServerLevel sl ? sl : level;
        if (home == null || !inLockRange(home, shipId)) return;
        applyLock(shipId, home, actor, true);
    }

    /** 头瞄 HMS：不走雷达探测/天线，500 格内准星锥即可锁。 */
    public void lockHms(long shipId, ServerLevel level, Player player) {
        if (player == null || shipId == 0) return;
        Vec3 pos = getTargetWorldPos(level, shipId);
        if (pos == null) return;
        Vec3 eye = player.getEyePosition(1.0f);
        Vec3 to = pos.subtract(eye);
        double len = to.length();
        if (!(len > 0.0) || len > HMS_RANGE) return;
        if (player.getLookAngle().dot(to.scale(1.0 / len)) < HMS_LOCK_COS) return;
        applyLock(shipId, this.level instanceof ServerLevel sl ? sl : level, player);
    }

    private void applyLock(long shipId, ServerLevel level) {
        applyLock(shipId, level, null, true);
    }

    private void applyLock(long shipId, ServerLevel level, Player actor) {
        applyLock(shipId, level, actor, false);
    }

    private void applyLock(long shipId, ServerLevel level, Player actor, boolean radarGate) {
        long own = ScanContext.ownShipId(level, worldPosition);
        if (com.yourname.radaraddon.radar.OwnAirframe.isOwn(level, own, shipId)) return;
        // AIR-GND-1: with an AAM selected, lock air targets only (HMS / TWS / STT / WSO handoff all land here). A bound ARM
        // emitter (markRadarSource / FCR ARM mark) is the one exception: anti-radiation rounds go for ground / ship radars.
        if (!radarAccepts(level, shipId)) {
            if (actor instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.literal("§e当前选中空空弹：地面/水面目标不锁定（换对地/对海武器或用吊舱）"), true);
            }
            return;
        }
        // AR-2: friends are never locked here (HUD filters them client-side only; WSO handoff, mark-source,
        // stale cues and AI paths reached this with a same-code ship and missiles then flew at a friend).
        if (isIffFriend(level, own, shipId)) {
            if (actor instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.literal("§e友军（IFF 同码），不锁定"), true);
            }
            return;
        }
        if (radarGate && (!inLockRange(level, shipId)
                || !trackFile.requestCapture(shipId, level.getGameTime()))) return;
        if (radarGate) com.yourname.radaraddon.ew.AiGroundEwIndex.activateNoiseForLock(level, own, shipId);
        for (long id : new ArrayList<>(lockedShipIds)) {
            if (id != shipId) unlock(id, level);
        }
        if (!lockedShipIds.contains(shipId)) {
            lockedShipIds.add(shipId);
            missCounts.put(shipId, 0);
            burnByTarget.put(shipId, false);
            // One primary target: a radar lock replaces the EO head-aim lock.
            if (eoLockId != 0L) withdrawEoSupport(level);
            eoLockId = 0L;
            eoLosMiss = 0;
            eoLockPlayer = null;
            publishLocks(level);
            setChanged();
            syncToClients(level);
        }
    }

    private Vec3 hmsOrigin(ServerLevel level, Vec3 radarPos) {
        for (var e : HEADTRACK_PLAYERS.entrySet()) {
            if (!e.getValue().equals(this.worldPosition)) continue;
            var p = level.getServer().getPlayerList().getPlayer(e.getKey());
            if (p != null) return p.getEyePosition(1.0f);
        }
        return radarPos;
    }

    public void unlock(long shipId, ServerLevel level) {
        if (lockedShipIds.remove(shipId)) {
            removeLockInternal(shipId);
            publishLocks(level);
            setChanged();
            syncToClients(level);
        }
    }

    public void unlockAll(ServerLevel level) {
        for (long id : new ArrayList<>(lockedShipIds)) {
            removeLockInternal(id);
        }
        lockedShipIds.clear();
        publishLocks(level);
        setChanged();
        syncToClients(level);
    }

    // === ??????????????===
    private double getShipDistance(ServerLevel level, long shipId) {
        Vec3 observed = getObservedTargetPosition(shipId);
        return observed != null ? observed.distanceTo(airborneOrigin(level)) : -1.0;
    }

    private Vec3 getTargetWorldPos(ServerLevel level, long shipId) {
        var opt = VsShipCache.get(level, shipId);
        if (opt.isPresent()) return opt.get().pos();
        var virOpt = VirtualTargetRegistry.get(level, shipId);
        if (virOpt.isPresent()) return virOpt.get().worldPos();
        var ghostOpt = com.yourname.radaraddon.carrier.GhostAircraftRegistry.get(level, shipId);
        if (ghostOpt.isPresent()) return ghostOpt.get().pos();
        return com.yourname.radaraddon.radar.RadarContactResolve.pos(level, shipId);
    }

    // === ?????????????????index0=????????????==
    private void sortLockedByDistance(ServerLevel level) {
        Vec3 radarPos = VsShipCache.getRadarWorldPos(level, this.worldPosition);
        lockedShipIds.sort((a, b) -> {
            double da = getShipDistance(level, a);
            double db = getShipDistance(level, b);
            if (da < 0 && db < 0) return 0;
            if (da < 0) return 1;
            if (db < 0) return -1;
            return Double.compare(da, db);
        });
    }

    public void markRadarSource(ServerLevel level) {
        if (!isLocked || threatRadarPos == null) return;

        long targetId;
        if (threatRadarShipId != 0) {
            targetId = threatRadarShipId;
        } else {
            Vec3 worldPos = VsShipCache.getRadarWorldPos(level, threatRadarPos);
            targetId = VirtualTargetRegistry.createVirtualTarget(level, threatRadarPos, worldPos);
        }

        addCandidate(targetId);
        // AIR-GND-1: bind first, so the emitter is an ARM source (lock gate / tracking keep it).
        bindRadarSourceEmitter(targetId, threatRadarPos);
        if (!airGate() || com.yourname.radaraddon.radar.AirTargetCheck.isAir(level, targetId)) {
            lock(targetId, level); // pre-AIR-GND-1 path
        } else {
            // An ESM bearing alone is not a measured RF track. A known active echo may request capture.
            if (inLockRange(level, targetId)) applyLock(targetId, level, null, true);
        }

        publishLink(level);
    }

    public void bindRadarSourceEmitter(long targetId, BlockPos emitterPos) {
        if (targetId == 0 || emitterPos == null) return;
        radarSourceEmitters.put(targetId, emitterPos.immutable());
        setChanged();
    }

    public BlockPos getRadarSourceEmitter(long targetId) {
        return radarSourceEmitters.get(targetId);
    }

    public void setMode(AirborneMode mode, ServerLevel level) {
        if (this.mode == mode) return;
        AirborneMode oldMode = this.mode;
        this.mode = mode;
        int maxSize = 1;

        // A mode switch is not a head-aim observation, nor an RF reacquisition.
        if (oldMode == AirborneMode.HMS || mode == AirborneMode.HMS) {
            for (long id : lockedShipIds) removeLockInternal(id);
            lockedShipIds.clear();
            scanCue.reset();
        }

        if (mode == AirborneMode.HMS) {
            searchResults.clear();
            candidateShipIds.clear();
            trackFile.clear();
        }

        if (mode != AirborneMode.TWS) {
            List<Long> toRemove = new ArrayList<>();
            for (long cid : candidateShipIds) {
                if (!lockedShipIds.contains(cid)) toRemove.add(cid);
            }
            for (long cid : toRemove) removeCandidate(cid);
        }

        while (lockedShipIds.size() > maxSize) {
            long old = lockedShipIds.remove(lockedShipIds.size() - 1); // ???????????
            removeLockInternal(old);
        }

        if (!lockedShipIds.isEmpty()) {
            publishLocks(level);
        } else {
            RadarRegistry.unregisterTracking(level, worldPosition);
        }
        setChanged();
        syncToClients(level);
        broadcastBlock(level);
    }
    /** 雷达登记只放会照射目标的雷达锁；光电头瞄锁不进（不触发对方 RWR）。 */
    private List<Long> stableRadarLocks() {
        List<Long> stable = new ArrayList<>();
        if (mode != AirborneMode.HMS) {
            for (long id : EoHeadAimRules.radiated(lockedShipIds, eoLockId)) {
                if (hasSettledRadarLock(id)) stable.add(id);
            }
        }
        return stable;
    }

    private void publishLocks(ServerLevel level) {
        if (externalReceiver) return;
        List<Long> radiated = stableRadarLocks();
        if (radiated.isEmpty()) RadarRegistry.unregisterTracking(level, worldPosition);
        else RadarRegistry.syncLocks(level, worldPosition, radiated, radiated.get(0));
    }

    public void setScrScanAngle(float angle, ServerLevel level) {
        setScrScan(angle, this.scrScanEl, level);
    }

    public void setScrScan(float angle, float el, ServerLevel level) {
        // AR-1: always the player's scan centre. Lock-follow steers its own centre and never overwrites this,
        // so the raster comes back here once the lock is gone.
        this.scrScanAngle = clampAesaAz(level, angle);
        this.scrScanEl = AirborneScanRaster.clampCenterEl(el);
        manualCueHeld = true;
        setChanged();
    }

    /** AR-1 扫描空域大小（方位半宽、俯仰半高）。 */
    public void setScanVolume(float azHalf, float elHalf, ServerLevel level) {
        float az = Math.min(radarProfile.maxAzHalf, AirborneScanRaster.clampAzHalf(azHalf));
        float el = Math.min(radarProfile.maxElHalf, AirborneScanRaster.clampElHalf(elHalf));
        scanVolumeConfigured = true;
        if (az == scanAzHalf && el == scanElHalf) return;
        scanAzHalf = az;
        scanElHalf = el;
        setChanged();
        syncToClients(level);
    }

    public boolean isScanAuto() { return scanAuto; }

    /** Restore a usable search picture from any saved narrow/manual/STT state. */
    public void resetSearch(ServerLevel level) {
        for (long id : lockedShipIds) removeLockInternal(id);
        lockedShipIds.clear();
        candidateShipIds.clear();
        mode = AirborneMode.TWS;
        scanAuto = true;
        scanCue.reset();
        lockPainted = false;
        trackDwell = false;
        manualCueHeld = false;
        scrScanEl = 0f;
        userAzWorld = Float.NaN;
        volAzWorld = Float.NaN;
        scanVolumeConfigured = false;
        scanAzHalf = radarProfile.defaultAzHalf;
        scanElHalf = radarProfile.defaultElHalf;
        publishLocks(level);
        setChanged();
        syncToClients(level);
    }

    /** 锁定即跟踪开关（AUTO/MAN）。关掉时锁仍在，扫描回到玩家空域。 */
    public void setScanAuto(boolean on, ServerLevel level) {
        if (this.scanAuto == on) return;
        this.scanAuto = on;
        if (!on) scanCue.hold();
        setChanged();
        syncToClients(level);
    }

    /** 船坞大坐标的方块更新会走坏的原版包，拖雷达图时把人踢下线。画面走 syncToClients。 */
    private void broadcastBlock(ServerLevel level) {
        if (level == null || worldPosition == null) return;
        if (Math.abs(worldPosition.getX()) > 100_000 || Math.abs(worldPosition.getZ()) > 100_000) return;
        if (!level.getChunkSource().hasChunk(worldPosition.getX() >> 4, worldPosition.getZ() >> 4)) return;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    private float clampAesaAz(ServerLevel sl, float angle) {
        AesaArrayBlockEntity aesa = AntennaIndex.findAesaForConsole(sl, worldPosition);
        if (aesa == null) return angle;
        return aesa.clampToFov(angle);
    }

    public void setManualChannel(String shortName, ServerLevel level) {
        if ("__AUTO__".equals(shortName)) {
            this.manualShortName = "";
            this.autoLink = true;
            refreshDataLink(level);
        } else if ("__CANCEL__".equals(shortName)) {
            this.manualShortName = "";
            this.dataLinkChannel = "";
            this.autoLink = false;
            DataLinkRegistry.unregister(level, worldPosition);
        } else {
            this.manualShortName = shortName != null ? shortName : "";
            this.autoLink = false;
            refreshDataLink(level);
        }
        setChanged();
        syncToClients(level);
    }

    private void refreshDataLink(ServerLevel level) {
        if (!manualShortName.isEmpty()) {
            String full = DataLinkRegistry.findFullChannelByShortName(level, manualShortName);
            if (full != null) {
                var entry = DataLinkRegistry.getEntry(level, full);
                if (entry != null && level.getGameTime() - entry.updateTick() <= 120) {
                    this.dataLinkChannel = full;
                    return;
                }
            }
        }
        if (autoLink) {
            String nearest = DataLinkRegistry.findNearestChannel(level, worldPosition, -1);
            this.dataLinkChannel = nearest != null ? nearest : "";
        }
    }

    private void updateDataLink(ServerLevel level) {
        publishLink(level);
    }

    private void applyRWR(ServerLevel level) {
        var effect = ForgeRegistries.MOB_EFFECTS.getValue(
                new ResourceLocation("radaraddon", "lockon_2")
        );
        if (effect == null) return;

        for (long shipId : stableRadarLocks()) {
            long myId = getMyShipId(level, worldPosition);
            if (myId != 0L && IffRegistry.isFriend(level, myId, shipId)) continue;
            VsShipCache.get(level, shipId).ifPresent(ship -> {
                VS2ReflectionHelper.forPlayersNearShip(level, ship.pos(), ship.dx(), ship.dy(), ship.dz(), sp ->
                        sp.addEffect(new MobEffectInstance(effect, 100, 1, false, false, false)));
            });
        }
    }

    private void maybeSyncToClients(ServerLevel level, boolean forceHeartbeat) {
        try {
            int fp = computeSyncFingerprint(level);
            if (!forceHeartbeat && fp == lastSyncFingerprint) return;
            lastSyncFingerprint = fp;
            syncToClients(level);
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[AirborneRadar] sync skipped: {}", t.toString());
        }
    }

    private int computeSyncFingerprint(ServerLevel level) {
        int h = powered ? 1 : 0;
        h = 31 * h + mode.ordinal();
        h = 31 * h + lockedShipIds.hashCode();
        h = 31 * h + candidateShipIds.hashCode();
        h = 31 * h + searchResults.size();
        h = 31 * h + missileTracks.size();
        h = 31 * h + (isLocked ? 1 : 0);
        h = 31 * h + threatDirection;
        h = 31 * h + missileThreatDir;
        h = 31 * h + (missileThreatActive ? 1 : 0);
        h = 31 * h + (headTrackEnabled ? 1 : 0);
        h = 31 * h + (linkedLaserPod == null ? 0 : linkedLaserPod.hashCode());
        h = 31 * h + Math.round(getScrScanAngle() / 4f);
        h = 31 * h + Math.round(scrScanEl / 2f);
        h = 31 * h + (scanAuto ? 1 : 0);
        h = 31 * h + (int) (antennaAngle * 10);
        h = 31 * h + Long.hashCode(eoLockId);
        h = 31 * h + (eoAim ? 1 : 0);
        h = 31 * h + Math.round(scanAzHalf) * 64 + Math.round(scanElHalf);
        h = 31 * h + (scanCue.following() ? 1 : 0);
        h = 31 * h + (Float.isNaN(volAzWorld) ? 0 : Math.round(volAzWorld / 4f) * 64 + Math.round(volElWorld / 2f));
        h = 31 * h + paintSerial;
        h = 31 * h + radarProfile.id;
        h = 31 * h + (isRfReady() ? 1 : 0);
        h = 31 * h + (trackDwell ? 1 : 0);
        for (AirborneRadarTarget t : searchResults) {
            if (t != null && !t.iffFriend()) {
                h = 31 * h + t.memoryAge() / 5;
                h = 31 * h + t.trackState();
                h = 31 * h + t.captureState();
                h = 31 * h + Math.round(t.captureProgress() * 20f);
                h = 31 * h + Math.round(t.quality() * 20f);
            }
        }
        long primary = lockedShipIds.isEmpty() ? 0 : lockedShipIds.get(0);
        if (primary != 0) {
            Vec3 p = getObservedTargetPosition(primary);
            if (p != null) {
                h = 31 * h + (int) Math.floor(p.x * 2);
                h = 31 * h + (int) Math.floor(p.y * 2);
                h = 31 * h + (int) Math.floor(p.z * 2);
            } else {
                h = 31 * h + Long.hashCode(primary);
            }
        }
        return h;
    }

    /** 人在主世界、方块在船坞时，同维度的区块广播到不了打开面板的人。 */
    private void pushToViewers(ServerLevel level, AirborneRadarDataPacket pkt) {
        if (level.getServer() == null || pkt == null) return;
        for (net.minecraft.server.level.ServerPlayer p : level.getServer().getPlayerList().getPlayers()) {
            if (!isViewer(p)) continue;
            BlockPos mp = p.containerMenu instanceof AirborneRadarMenu menu ? menu.getBlockPos() : null;
            if (mp != null && !mp.equals(pkt.pos) && menuIsThis(level, mp)) {
                handPicture(p, pkt.keyed(mp), true);
            } else {
                handPicture(p, pkt, panelRadar(p, level));
            }
        }
    }

    /**
     * Whether this radar is the one the player's panel shows: the open radar menu's radar, else the radar last opened
     * (PICTURE_VIEWERS). User 11-06 (log: the open menu's picture slot took three radars' pictures in turn - the menu's, the HMD
     * head-track radar of another aircraft and an older one - each re-keyed to the panel, the antenna id and mode flicked A33B/A967):
     * only this radar may fill the menu slot or be re-keyed to the panel's key; any other radar's picture goes under its own pos.
     */
    private boolean panelRadar(net.minecraft.server.level.ServerPlayer p, @Nullable ServerLevel sl) {
        BlockPos watched = PICTURE_VIEWERS.get(p.getUUID());
        // the open menu re-notes its own radar every 10 ticks (AirborneRadarMenu.pushPicture via ExistingBlockEntities.sensorFor),
        // so PICTURE_VIEWERS also names the panel's radar when the shipyard / world match in menuIsThis fails on a dedicated server
        if (p.containerMenu instanceof AirborneRadarMenu menu)
            return menuIsThis(sl != null ? sl : p.serverLevel(), menu.getBlockPos()) || worldPosition.equals(watched);
        return watched == null || worldPosition.equals(watched);
    }

    /** 和 1.5.0 一样交完整画面。只有写不进去或超过槽位上限才改精简包。forPanel=false：别的雷达的画面，不进面板槽、不改面板坐标。 */
    private void handPicture(net.minecraft.server.level.ServerPlayer player, AirborneRadarDataPacket pkt, boolean forPanel) {
        if (player == null || pkt == null) return;
        AirborneRadarDataPacket local = pkt;
        int bytes = AirborneRadarDataPacket.measure(pkt);
        if (bytes < 0 || bytes > 30_000) local = pkt.slim();
        com.yourname.radaraddon.network.SafeClientDispatch.run(
                "airborneRadarData", AirborneRadarDataPacket.class, local);
        BlockPos clientKey = PICTURE_KEYS.get(player.getUUID());
        AirborneRadarDataPacket wire = local;
        if (forPanel && clientKey != null && pkt.pos != null && !clientKey.equals(pkt.pos)) {
            wire = local.keyed(clientKey);
        }
        int wireBytes = AirborneRadarDataPacket.measure(wire);
        String side = net.minecraftforge.fml.loading.FMLEnvironment.dist
                == net.minecraftforge.api.distmarker.Dist.CLIENT ? "integrated" : "dedicated";
        if (forPanel && player.containerMenu instanceof com.yourname.radaraddon.menu.AirborneRadarMenu menu) {
            try {
                menu.offerPicture(wire);
            } catch (Throwable t) {
                notePictureFail("slot", t);
            }
        }
        try {
            RadarAddonNetwork.sendToClient(player, wire);
            if (level instanceof ServerLevel server)
                com.yourname.radaraddon.cannon.CannonRadarNetwork.send(player, server, worldPosition, wire.pos);
            if (level instanceof ServerLevel sl) AirborneRadarDiagnostics.afterPacket(this, sl, wire);
            com.yourname.radaraddon.AirborneRadarTrace.line("send:" + player.getUUID(),
                    "send " + side
                            + " pos=" + (wire.pos == null ? "-" : wire.pos.toShortString())
                            + " bytes=" + wireBytes
                            + " powered=" + wire.powered
                            + " targets=" + (wire.targets == null ? 0 : wire.targets.size()));
        } catch (Throwable t) {
            notePictureFail("send", t);
            com.yourname.radaraddon.AirborneRadarTrace.line("sendfail:" + player.getUUID(),
                    "send fail " + side + " " + t.getClass().getSimpleName());
        }
    }

    private boolean hasRemoteViewer() {
        if (!(this.level instanceof ServerLevel sl) || sl.getServer() == null) return false;
        for (net.minecraft.server.level.ServerPlayer p : sl.getServer().getPlayerList().getPlayers()) {
            if (isViewer(p)) return true;
        }
        return false;
    }

    private void syncRemoteViewers(ServerLevel sl) {
        if (sl.getServer() == null) return;
        for (net.minecraft.server.level.ServerPlayer p : sl.getServer().getPlayerList().getPlayers()) {
            if (!isViewer(p)) continue;
            BlockPos mp = p.containerMenu instanceof AirborneRadarMenu menu ? menu.getBlockPos() : null;
            syncToPlayer(p, mp != null && menuIsThis(sl, mp) ? mp : worldPosition);
        }
    }

    private boolean isViewer(net.minecraft.server.level.ServerPlayer p) {
        if (p == null) return false;
        if (p.containerMenu instanceof AirborneRadarMenu menu) {
            BlockPos mp = menu.getBlockPos();
            if (mp != null && menuIsThis(this.level instanceof ServerLevel sl ? sl : p.serverLevel(), mp)) return true;
        }
        return worldPosition.equals(HEADTRACK_PLAYERS.get(p.getUUID()))
                || worldPosition.equals(PICTURE_VIEWERS.get(p.getUUID()));
    }

    public void notePictureViewer(net.minecraft.server.level.ServerPlayer player) {
        notePictureViewer(player, null);
    }

    /** clientKey 是客户端面板上的坐标。后面的刷新都按这个坐标送，面板才找得到。 */
    public void notePictureViewer(net.minecraft.server.level.ServerPlayer player, @Nullable BlockPos clientKey) {
        if (player == null) return;
        PICTURE_VIEWERS.put(player.getUUID(), worldPosition.immutable());
        PICTURE_HELD.put(player.getUUID(), this);
        if (clientKey != null) PICTURE_KEYS.put(player.getUUID(), clientKey.immutable());
    }

    /** 记下的人还在这艘船的世界盒里，就直接把画面交给他。 */
    private void pushRemembered(ServerLevel sl) {
        if (sl.getServer() == null) return;
        var it = PICTURE_VIEWERS.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (!worldPosition.equals(e.getValue())) continue;
            net.minecraft.server.level.ServerPlayer p = sl.getServer().getPlayerList().getPlayer(e.getKey());
            if (p == null) {
                PICTURE_KEYS.remove(e.getKey());
                PICTURE_HELD.remove(e.getKey(), this);
                it.remove();
                continue;
            }
            boolean menuOpen = p.containerMenu instanceof AirborneRadarMenu;
            if (!menuOpen && !wantsPicture(p) && !stillAboard(p, sl)) {
                PICTURE_KEYS.remove(e.getKey());
                PICTURE_HELD.remove(e.getKey(), this);
                it.remove();
                noteViewerMiss("left " + worldPosition.toShortString());
                continue;
            }
            BlockPos asked = PICTURE_KEYS.get(p.getUUID());
            BlockPos mp = p.containerMenu instanceof AirborneRadarMenu menu ? menu.getBlockPos() : null;
            BlockPos key = asked != null ? asked : (mp != null ? mp : worldPosition);
            try {
                syncToPlayer(p, key);
            } catch (Throwable t) {
                noteViewerMiss("push " + t);
            }
        }
    }

    private boolean wantsPicture(net.minecraft.server.level.ServerPlayer p) {
        if (p.containerMenu instanceof AirborneRadarMenu menu) {
            BlockPos mp = menu.getBlockPos();
            if (mp != null && menuIsThis(this.level instanceof ServerLevel sl ? sl : p.serverLevel(), mp)) return true;
        }
        return worldPosition.equals(HEADTRACK_PLAYERS.get(p.getUUID()));
    }

    @Nullable
    public static AirborneRadarBlockEntity heldFor(UUID id) {
        if (id == null) return null;
        AirborneRadarBlockEntity held = PICTURE_HELD.get(id);
        if (held == null) return null;
        if (held.isRemoved() || held.getLevel() == null) {
            PICTURE_HELD.remove(id, held);
            return null;
        }
        return held;
    }

    public static boolean watching(BlockPos pos) {
        if (pos == null) return false;
        for (BlockPos p : PICTURE_VIEWERS.values()) if (pos.equals(p)) return true;
        for (BlockPos p : HEADTRACK_PLAYERS.values()) if (pos.equals(p)) return true;
        return false;
    }

    private boolean stillAboard(net.minecraft.server.level.ServerPlayer p, ServerLevel sl) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
        if (ship != null) {
            if (ShipBlockAccess.isPlayerNearKnownShip(p, sl, worldPosition, 256, ship)) return true;
            net.minecraft.world.phys.AABB box = VS2ReflectionHelper.getShipAABB(ship);
            if (box != null && box.inflate(24.0).contains(p.position())) return true;
            if (p.level() != null) {
                Object at = VS2ReflectionHelper.getShipManagingPos(p.level(), p.blockPosition());
                if (at != null && VS2ReflectionHelper.getShipId(at) == VS2ReflectionHelper.getShipId(ship)) return true;
            }
        }
        if (ShipBlockAccess.isPlayerNear(p, sl, worldPosition, NetworkGuards.SENSOR_WATCH_RANGE)) return true;
        return p.level() != null && ShipBlockAccess.isPlayerNear(p, p.level(), worldPosition, NetworkGuards.SENSOR_WATCH_RANGE);
    }

    private static void noteViewerMiss(String msg) {
        if (msg == null || msg.equals(lastViewerMiss)) return;
        lastViewerMiss = msg;
        com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[AirborneRadar] picture viewer {}", msg);
    }

    private boolean menuIsThis(@Nullable ServerLevel level, BlockPos mp) {
        if (mp == null) return false;
        if (mp.equals(worldPosition)) return true;
        if (level == null) return false;
        BlockEntity at = com.yourname.radaraddon.world.ExistingBlockEntities.sensorAt(level, mp);
        if (at == this) return true;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, worldPosition);
        if (ship == null) return false;
        BlockPos yard = VS2ReflectionHelper.worldToShipyard(ship, mp);
        return worldPosition.equals(yard);
    }

    private void syncToClients(ServerLevel level) {
        if (!lockedShipIds.isEmpty()) sortLockedByDistance(level);

        Vec3 radarPos = airborneOrigin(level);
        List<AirborneRadarTarget> targets = new ArrayList<>(searchResults);
        List<AirborneMissileTrack> missiles = new ArrayList<>(missileTracks);

        Vec3 tPos = Vec3.ZERO, tVel = Vec3.ZERO;
        double dist = 0;
        boolean burnThrough = false;
        long primaryLocked = getPrimaryLockedShipId();
        if (primaryLocked != 0 && primaryLocked != eoLockId && mode != AirborneMode.HMS) {
            RadarObservation observation = getRadarObservation(primaryLocked);
            if (observation != null && observation.usable()) {
                tPos = new Vec3(observation.x, observation.y, observation.z);
                tVel = new Vec3(observation.vx, observation.vy, observation.vz);
                dist = tPos.distanceTo(radarPos);
                burnThrough = observation.stable() && burnByTarget.getOrDefault(primaryLocked, false);
            }
        } else if (primaryLocked != 0) {
            var opt = VsShipCache.get(level, primaryLocked);
            if (opt.isPresent()) {
                tPos = opt.get().pos();
                tVel = opt.get().vel();
                dist = tPos.distanceTo(radarPos);
                burnThrough = com.yourname.radaraddon.sensor.RadarJamRules.burnLamp(
                        getLastJam(), burnByTarget.getOrDefault(primaryLocked, false));
            } else {
                var virOpt = VirtualTargetRegistry.get(level, primaryLocked);
                if (virOpt.isPresent()) {
                    tPos = virOpt.get().worldPos();
                    dist = tPos.distanceTo(radarPos);
                } else {
                    var ghostOpt = com.yourname.radaraddon.carrier.GhostAircraftRegistry.get(level, primaryLocked);
                    if (ghostOpt.isPresent()) {
                        tPos = ghostOpt.get().pos();
                        tVel = ghostOpt.get().vel();
                        dist = tPos.distanceTo(radarPos);
                        burnThrough = com.yourname.radaraddon.sensor.RadarJamRules.burnLamp(
                        getLastJam(), burnByTarget.getOrDefault(primaryLocked, false));
                    }
                }
            }
        }

        String shortName = effectiveCallsign();

        boolean aesa = AntennaIndex.findAesaForConsole(level, worldPosition) != null;
        double heading = airbornePktHeading(level);
        AirborneRadarDataPacket pkt = buildPacket(radarPos, targets, missiles, tPos, tVel, dist, burnThrough, primaryLocked, shortName,
                aesa, heading, worldPosition, true);
        pushToViewers(level, pkt);
        com.yourname.radaraddon.radar.AntennaBindOps.syncDirectory(level, worldPosition,
                com.yourname.radaraddon.radar.AntennaBindOps.Kind.AIRBORNE);
        com.yourname.radaraddon.display.SensorFeedWatchRegistry.forEachWatcher(level, worldPosition, this::syncToPlayer);
    }

    private Vec3 airborneOrigin(ServerLevel level) {
        if (externalReceiver && externalRadarOrigin != null) return externalRadarOrigin;
        AesaArrayBlockEntity aesa = AntennaIndex.findAesaForConsole(level, worldPosition);
        return aesa != null ? aesa.worldCenter() : VsShipCache.getRadarWorldPos(level, worldPosition);
    }

    private double airbornePktHeading(ServerLevel level) {
        AesaArrayBlockEntity aesa = AntennaIndex.findAesaForConsole(level, worldPosition);
        return aesa != null ? aesa.headingDeg() : antennaAngle;
    }

    private AirborneRadarDataPacket buildPacket(Vec3 radarPos,
                                                List<AirborneRadarTarget> targets,
                                                List<AirborneMissileTrack> missiles,
                                                Vec3 tPos, Vec3 tVel, double dist, boolean burnThrough,
                                                long primaryLocked, String shortName,
                                                boolean aesa, double pktHeading, BlockPos packetPos,
                                                boolean includePylons) {
        com.yourname.radaraddon.sensor.SensorQuality q =
                lastSensorFrame != null ? lastSensorFrame.quality : null;
        // 炮塔坐标不能塞进光电吊舱字段。单个挂架写失败就跳过，不能再把整份清单留空。
        BlockPos linked = linkedLaserPod;
        if (eoLockId != 0L && this.level instanceof ServerLevel sl && targets.stream().noneMatch(t -> t.shipId() == eoLockId)) {
            // The EO head-aim lock is drawn on the HUD even when the radar has not painted it (no RF involved).
            Vec3 ep = getTargetWorldPos(sl, eoLockId);
            if (ep != null) {
                var opt = VsShipCache.get(sl, eoLockId);
                Vec3 ev = opt.isPresent() && opt.get().vel() != null ? opt.get().vel() : Vec3.ZERO;
                targets = new ArrayList<>(targets);
                targets.add(0, classifyDirect(sl, new AirborneRadarTarget(eoLockId, ep, ev, ep.distanceTo(radarPos), false, false), opt.orElse(null)));
            }
        }
        if (primaryLocked != 0L && mode == AirborneMode.HMS && this.level instanceof ServerLevel sl
                && tPos != null && dist > 0) {
            targets = new ArrayList<>(targets);
            targets.removeIf(t -> t.shipId() == primaryLocked);
            targets.add(0, classifyDirect(sl, new AirborneRadarTarget(primaryLocked, tPos,
                    tVel != null ? tVel : Vec3.ZERO, dist, false, false), VsShipCache.get(sl, primaryLocked).orElse(null)));
        }
        if (primaryLocked != 0L && primaryLocked != eoLockId && mode != AirborneMode.HMS) {
            // Callers historically supplied live ship positions. The RF wire must contain observation estimates only.
            tPos = Vec3.ZERO;
            tVel = Vec3.ZERO;
            dist = 0.0;
            for (AirborneRadarTarget t : targets) {
                if (t == null || t.shipId() != primaryLocked || t.pos() == null) continue;
                tPos = t.pos();
                tVel = t.vel() != null ? t.vel() : Vec3.ZERO;
                dist = tPos.distanceTo(radarPos);
                break;
            }
        }
        AirborneRadarDataPacket pkt = new AirborneRadarDataPacket(
                packetPos != null ? packetPos : worldPosition, radarPos, targets,
                getLockedShipIds(), primaryLocked, pktHeading,
                tPos, tVel, dist, burnThrough,
                threatDirection, isLocked, missileThreatDir, missileThreatActive,
                missiles, powered, mode, getScrScanAngle(), shortName,
                new ArrayList<>(candidateShipIds), guidanceMode.name(),
                                                headTrackEnabled, linked,
                includePylons ? pylonSnaps() : java.util.List.of(),
                aesa,
                packetSpans(),
                lastSensorFrame != null && lastSensorFrame.clutter != null
                        ? new ArrayList<>(lastSensorFrame.clutter) : java.util.List.of(),
                q != null && q.budgetExhausted,
                q != null && q.lookDown,
                q != null && q.raining,
                q != null && q.ducting,
                q != null && q.thunderNoise,
                ewSnap()
        );
        pkt.scrScanEl = scrScanEl;
        pkt.scanAuto = scanAuto;
        boolean raster = isRfReady() && mode != AirborneMode.STT && mode != AirborneMode.HMS;
        pkt.scan = new com.yourname.radaraddon.network.AirborneScanWire(
                raster ? volAzWorld : Float.NaN, volElWorld, volAzHalfEff, volElHalfEff,
                scanAzHalf, scanElHalf, rasterStagger(), raster && trackDwell, eoAim, eoLockId,
                this.level instanceof ServerLevel own ? ownIff(own, ScanContext.ownShipId(own, worldPosition)) : iffCode,
                profileKnown ? radarProfile.id : 0, isRfReady(), raster && interleavedSearch(), userAzWorld, userElWorld, 0f);
        return pkt;
    }

    /** Weak/suppressed contacts are drawn from the observation file, never from a fresh hidden raw centroid. */
    private List<com.yourname.radaraddon.sensor.RadarSpan> packetSpans() {
        if (!isRfReady() || lastSensorFrame == null || lastSensorFrame.spans == null) return java.util.List.of();
        boolean jammed = com.yourname.radaraddon.sensor.RadarJamRules.suppressed(getLastJam());
        long now = level != null ? level.getGameTime() : 0L;
        List<com.yourname.radaraddon.sensor.RadarSpan> spans = new ArrayList<>();
        for (var span : lastSensorFrame.spans) {
            if (span == null) continue;
            if (span.friend) {
                spans.add(span);
                continue;
            }
            AirborneTrackSlot slot = trackFile.get(span.shipId);
            if (jammed || slot == null || slot.jammed || decoyHoldUntil.getOrDefault(span.shipId, 0L) > now
                    || slot.quality < AirborneTrackQuality.RELIABLE_MIN
                    || AirborneTrackQuality.state(slot, now) != AirborneTrackQuality.LIVE) continue;
            spans.add(span);
        }
        return spans;
    }

    private java.util.List<com.yourname.radaraddon.network.AirbornePylonSnap> pylonSnaps() {
        if (!(this.level instanceof ServerLevel sl)) return java.util.List.of();
        try {
            return AirbornePylonSnap.fromScan(sl, LaserPodRackScan.scan(sl, worldPosition, AirbornePylonSnap.MAX));
        } catch (Throwable ignored) {
            return java.util.List.of();
        }
    }

    private com.yourname.radaraddon.ew.EwPodSnap ewSnap() {
        if (!(this.level instanceof ServerLevel sl)) return com.yourname.radaraddon.ew.EwPodSnap.EMPTY;
        try {
            return com.yourname.radaraddon.ew.EwPodIndex.snapAt(sl, worldPosition);
        } catch (Throwable ignored) {
            return com.yourname.radaraddon.ew.EwPodSnap.EMPTY;
        }
    }

    private void refreshLinkedLaserPod(ServerLevel sl) {
        var shipScan = com.yourname.radaraddon.display.ShipSensorScan.scan(sl, worldPosition);
        linkedLaserPod = shipScan.laserPod != null ? shipScan.laserPod.immutable() : null;
    }

    /** Laser pod EO shortcut from airborne radar GUI */
    public boolean tryEnterLaserPod(net.minecraft.server.level.ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return false;
        refreshLinkedLaserPod(sl);
        if (linkedLaserPod == null) {
            player.displayClientMessage(Component.literal("§e本机没有光电吊舱"), true);
            return false;
        }
        BlockEntity be = sl.getBlockEntity(linkedLaserPod);
        if (!(be instanceof LaserTargetingPodBlockEntity pod)) {
            linkedLaserPod = null;
            player.displayClientMessage(Component.literal("§eLaser pod invalid"), true);
            return false;
        }
        if (pod.getUser() != null && !pod.getUser().equals(player.getUUID())) {
            player.displayClientMessage(Component.literal("§cLaser pod in use"), true);
            return false;
        }
        if (!pod.setUser(player.getUUID())) return false;
        var state = sl.getBlockState(linkedLaserPod);
        var facing = state.getValue(com.yourname.radaraddon.block.LaserTargetingPodBlock.FACING);
        RadarAddonNetwork.sendToClient(player,
                new com.yourname.radaraddon.network.EnterLaserPodPacket(
                        linkedLaserPod, facing.getStepX(), facing.getStepZ(),
                        pod.getZoom(), pod.getYawOffset(), pod.getPitchOffset(),
                        pod.getLockedShipId(), pod.isLasing()));
        return true;
    }

    /** 打开着的面板坐标。VS 右键坐标和方块 worldPosition 不是同一把钥匙时，画面仍按面板坐标找。 */
    private BlockPos openMenuPos(net.minecraft.server.level.ServerPlayer player) {
        if (!(player.containerMenu instanceof AirborneRadarMenu menu)) return null;
        BlockPos mp = menu.getBlockPos();
        if (mp == null) return null;
        if (mp.equals(worldPosition)) return mp;
        BlockEntity at = com.yourname.radaraddon.world.ExistingBlockEntities.sensorAt(level, mp);
        if (at != this && level != null) {
            try {
                BlockEntity raw = level.getBlockEntity(mp);
                if (raw != null) at = raw;
            } catch (Throwable ignored) {
            }
        }
        return at == this ? mp : null;
    }

    private static void notePictureFail(String where, Throwable t) {
        if (t == null) return;
        String msg = where + " " + t;
        if (msg.equals(lastPictureFail)) return;
        lastPictureFail = msg;
        com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[AirborneRadar] {}", msg, t);
    }

    public void syncToPlayer(net.minecraft.server.level.ServerPlayer player) {
        syncToPlayer(player, null);
    }

    /** requested 是客户端面板正在找的坐标。对得上才画得出来。 */
    public void syncToPlayer(net.minecraft.server.level.ServerPlayer player, @Nullable BlockPos requested) {
        if (player == null) return;
        ServerLevel sl = level instanceof ServerLevel own ? own : player.serverLevel();
        if (sl == null) return;
        try {
            syncToPlayerInner(player, sl, requested);
        } catch (Throwable t) {
            com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[AirborneRadar] syncToPlayer failed: {}", t.toString());
            try {
                BlockPos key = requested != null && panelRadar(player, sl) ? requested : worldPosition;
                boolean aesa = false;
                Vec3 radar = Vec3.ZERO;
                try {
                    aesa = AntennaIndex.findAesaForConsole(sl, worldPosition) != null;
                    radar = airborneOrigin(sl);
                } catch (Throwable ignored) {}
                handPicture(player, AirborneRadarDataPacket.scopeFallback(key, true, aesa, radar), panelRadar(player, sl));
            } catch (Throwable ignored) {}
        }
    }

    private void syncToPlayerInner(net.minecraft.server.level.ServerPlayer player, ServerLevel sl, @Nullable BlockPos requested) {
        BlockPos view = openMenuPos(player);
        if (!powered && !userPowerOff && view != null) {
            SensorIdlePower.wake(sl, worldPosition);
        }
        if (!lockedShipIds.isEmpty()) sortLockedByDistance(sl);
        Vec3 radarPos = airborneOrigin(sl);
        List<AirborneRadarTarget> targets = new ArrayList<>(searchResults);
        List<AirborneMissileTrack> missiles = new ArrayList<>(missileTracks);
        Vec3 tPos = Vec3.ZERO, tVel = Vec3.ZERO;
        double dist = 0;
        boolean burnThrough = false;
        long primaryLocked = getPrimaryLockedShipId();
        if (primaryLocked != 0 && primaryLocked != eoLockId && mode != AirborneMode.HMS) {
            RadarObservation observation = getRadarObservation(primaryLocked);
            if (observation != null && observation.usable()) {
                tPos = new Vec3(observation.x, observation.y, observation.z);
                tVel = new Vec3(observation.vx, observation.vy, observation.vz);
                dist = tPos.distanceTo(radarPos);
                burnThrough = observation.stable() && burnByTarget.getOrDefault(primaryLocked, false);
            }
        } else if (primaryLocked != 0) {
            var opt = VsShipCache.get(sl, primaryLocked);
            if (opt.isPresent()) {
                tPos = opt.get().pos();
                tVel = opt.get().vel();
                dist = tPos.distanceTo(radarPos);
                burnThrough = com.yourname.radaraddon.sensor.RadarJamRules.burnLamp(
                        getLastJam(), burnByTarget.getOrDefault(primaryLocked, false));
            } else {
                var virOpt = VirtualTargetRegistry.get(sl, primaryLocked);
                if (virOpt.isPresent()) {
                    tPos = virOpt.get().worldPos();
                    dist = tPos.distanceTo(radarPos);
                } else {
                    var ghostOpt = com.yourname.radaraddon.carrier.GhostAircraftRegistry.get(sl, primaryLocked);
                    if (ghostOpt.isPresent()) {
                        tPos = ghostOpt.get().pos();
                        tVel = ghostOpt.get().vel();
                        dist = tPos.distanceTo(radarPos);
                        burnThrough = com.yourname.radaraddon.sensor.RadarJamRules.burnLamp(
                        getLastJam(), burnByTarget.getOrDefault(primaryLocked, false));
                    }
                }
            }
        }
        String shortName = effectiveCallsign();
        boolean panel = panelRadar(player, sl);
        // another radar (e.g. the HMD's on another hull) keeps its own pos: never the open panel's key (user 11-06 crosstalk)
        BlockPos key = !panel ? worldPosition : requested != null ? requested : (view != null ? view : worldPosition);
        boolean aesa = AntennaIndex.findAesaForConsole(sl, worldPosition) != null;
        double heading = airbornePktHeading(sl);
        handPicture(player, buildPacket(radarPos, targets, missiles, tPos, tVel, dist, burnThrough, primaryLocked, shortName,
                aesa, heading, key, true), panel);
        RadarAddonNetwork.sendToClient(player,
                com.yourname.radaraddon.radar.AntennaBindOps.buildDirectory(sl, worldPosition,
                        com.yourname.radaraddon.radar.AntennaBindOps.Kind.AIRBORNE, boundAnt, antennaExclusive));
    }

    private static long getMyShipId(Level level, BlockPos pos) {
        if (!VS2ReflectionHelper.isVS2Present()) return 0;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        return ship == null ? 0 : VS2ReflectionHelper.getShipId(ship);
    }

    private static int angleTo8Sector(double angle) {
        double a = (angle + 360.0) % 360.0;
        return (int) ((a + 22.5) / 45.0) % 8;
    }

    /** ?? ESM ???????????????????? */
    private static double fuzzBearing(double bearingDeg, double dist, long seedA, long seedB) {
        double maxFuzz = 6.0 + Math.min(28.0, dist / 80.0);
        long h = seedA * 1315423911L ^ (seedB / 40L) * 2654435761L;
        double u = ((h & 0xffff) / 65535.0) * 2.0 - 1.0;
        return bearingDeg + u * maxFuzz;
    }

    private static double normalizeAngle(double a) {
        while (a > 180) a -= 360;
        while (a < -180) a += 360;
        return a;
    }

    public void setPowered(boolean p) {
        setPowered(p, false);
    }

    public void setPowered(boolean p, boolean fromUser) {
        if (fromUser) this.userPowerOff = !p;
        this.powered = p;
        if (!p) {
            if (!lockedShipIds.isEmpty() && level instanceof ServerLevel sl) {
                unlockAll(sl);
            }
            if (eoLockId != 0L && level instanceof ServerLevel esl) withdrawEoSupport(esl);
            eoLockId = 0L;
            trackFile.clear();
            scanCue.reset();
            decoyHoldUntil.clear();
            rfReady = false;
            trackDwell = false;
            haltIfNeeded(level, worldPosition);
        } else {
            idleHalted = false;
        }
        syncPoweredState();
        setChanged();
    }

    public boolean isUserPowerOff() {
        return userPowerOff;
    }

    private void haltIfNeeded(Level level, BlockPos pos) {
        if (idleHalted) return;
        idleHalted = true;
        searchResults.clear();
        AirborneCrewBus.forgetRadar(pos);
        SensorHalt.haltRadar(level, pos);
    }

    private void syncPoweredState() {
        if (level == null) return;
        BlockState st = getBlockState();
        if (st.hasProperty(BlockStateProperties.POWERED)
                && st.getValue(BlockStateProperties.POWERED) != this.powered) {
            level.setBlock(worldPosition, st.setValue(BlockStateProperties.POWERED, this.powered), Block.UPDATE_ALL);
        }
    }

    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(1.25, 1.4, 1.25).expandTowards(0, 0.8, 0);
    }
    public boolean isPowered() { return powered; }
    public List<AirborneRadarTarget> getSearchResults() { return new ArrayList<>(searchResults); }

    /** Compatibility for old assembly adapters. Untimestamped position lists are not RF observations. */
    @Deprecated
    public void ingestExternalSearch(List<AirborneRadarTarget> hits) {
        trackFile.loseObservations();
        if (level instanceof ServerLevel sl && externalRadarOrigin != null) {
            rebuildSearchResults(externalRadarOrigin, sl.getGameTime());
        } else searchResults.clear();
        candidateShipIds.clear();
        setChanged();
    }

    /** 主船或其襟翼/伺服附属船，见 {@link com.yourname.radaraddon.radar.OwnAirframe}。 */
    private boolean isOwnAirframe(long shipId) {
        if (shipId == 0L || !(level instanceof ServerLevel sl)) return false;
        return com.yourname.radaraddon.radar.OwnAirframe.isOwn(sl, ScanContext.ownShipId(sl, worldPosition), shipId);
    }

    public void forceLockId(long shipId) {
        if (!(level instanceof ServerLevel sl)) return;
        if (!externalReceiver) {
            if (shipId == 0L) unlockAll(sl);
            else lock(shipId, sl);
            return;
        }
        if (shipId == 0L) {
            for (long old : lockedShipIds) removeLockInternal(old);
            lockedShipIds.clear();
            setChanged();
            return;
        }
        boolean newlyRequested = !lockedShipIds.contains(shipId);
        if (newlyRequested) {
            for (long old : lockedShipIds) removeLockInternal(old);
            lockedShipIds.clear();
        }
        RadarObservation observation = getRadarObservation(shipId);
        if (observation == null || !observation.usable()) {
            if (lockedShipIds.remove(shipId)) removeLockInternal(shipId);
            return;
        }
        if (!isRfReady() || observation.friend || isIffFriend(sl, externalOwnShipId, shipId)
                || com.yourname.radaraddon.radar.OwnAirframe.isOwn(sl, externalOwnShipId, shipId)) return;
        if (!trackFile.requestCapture(shipId, sl.getGameTime())) return;
        for (long old : lockedShipIds) if (old != shipId) removeLockInternal(old);
        lockedShipIds.clear();
        lockedShipIds.add(shipId);
        if (newlyRequested) com.yourname.radaraddon.ew.AiGroundEwIndex.activateNoiseForLock(sl, externalOwnShipId, shipId);
        setChanged();
    }
    public List<AirborneMissileTrack> getMissileTracks() { return new ArrayList<>(missileTracks); }

    @Override
    public void onChunkUnloaded() {
        this.chunkUnloading = true;
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        HEADTRACK_PLAYERS.entrySet().removeIf(e -> e.getValue().equals(this.worldPosition));
        PICTURE_VIEWERS.entrySet().removeIf(e -> {
            if (!e.getValue().equals(this.worldPosition)) return false;
            PICTURE_KEYS.remove(e.getKey());
            PICTURE_HELD.remove(e.getKey(), this);
            return true;
        });
        PICTURE_HELD.entrySet().removeIf(e -> e.getValue() == this);
        AirborneCrewBus.forgetRadar(this.worldPosition);
        if (this.level instanceof ServerLevel sl) {
            DataLinkRegistry.unregister(sl, worldPosition);
            if (!chunkUnloading) {
                if (!lockedShipIds.isEmpty()) unlockAll(sl);
                if (boundAnt != null) AntennaIndex.releaseConsole(sl, boundAnt, worldPosition);
            }
        }
        super.setRemoved();
    }

    @Override public Component getDisplayName() { return Component.literal("Airborne Radar"); }
    @Override public CompoundTag getUpdateTag() { return saveWithoutMetadata(); }
    @Override public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }
    @Override public AbstractContainerMenu createMenu(int id, Inventory inv, Player p) {
        return new AirborneRadarMenu(id, worldPosition);
    }
    @Override protected void saveAdditional(CompoundTag t) {
        super.saveAdditional(t);
        t.putBoolean("powered", powered);
        t.putBoolean("user_power_off", userPowerOff);
        t.putInt("mode", mode.ordinal());
        t.putLongArray("locked", lockedShipIds.stream().mapToLong(Long::longValue).toArray());
        t.putLongArray("candidates", candidateShipIds.stream().mapToLong(Long::longValue).toArray());
        t.putDouble("antenna", antennaAngle);
        t.putFloat("scr_angle", scrScanAngle);
        t.putFloat("scr_el", scrScanEl);
        t.putBoolean("scan_auto", scanAuto);
        t.putBoolean("scan_manual_held", manualCueHeld);
        // AR-1: the player's centre is scr_angle / scr_el now; the old manual copy is written for older jars.
        t.putFloat("scan_manual_az", scrScanAngle);
        t.putFloat("scan_manual_el", scrScanEl);
        // AR-1 optional keys (absent in older saves -> defaults below = full volume, follow on, head-aim off).
        t.putBoolean("scan_follow", scanAuto);
        t.putFloat("scan_az_half", scanAzHalf);
        t.putFloat("scan_el_half", scanElHalf);
        t.putBoolean("scan_volume_set", scanVolumeConfigured);
        t.putBoolean("eo_aim", eoAim);
        t.putString("manual_ch", manualShortName);
        t.putBoolean("auto_link", autoLink);
        t.putString("dl_callsign", callsign == null ? "" : callsign);
        t.putString("guidance_mode", guidanceMode.name());
        t.putBoolean("head_track", headTrackEnabled);
        t.putBoolean("ant_bound", boundAnt != null);
        if (boundAnt != null) {
            t.putInt("ant_x", boundAnt.getX());
            t.putInt("ant_y", boundAnt.getY());
            t.putInt("ant_z", boundAnt.getZ());
        }
        t.putBoolean("ant_excl", antennaExclusive);
        t.putInt("iff_code", iffCode);
    }
    @Override public void load(CompoundTag t) {
        super.load(t);
        powered = t.contains("powered") ? t.getBoolean("powered") : true;
        if (t.contains("user_power_off")) this.userPowerOff = t.getBoolean("user_power_off");
        int mi = t.getInt("mode");
        AirborneMode[] modes = AirborneMode.values();
        mode = (mi >= 0 && mi < modes.length) ? modes[mi] : AirborneMode.TWS;
        long[] arr = t.getLongArray("locked");
        lockedShipIds.clear();
        for (long v : arr) lockedShipIds.add(v);
        long[] carr = t.getLongArray("candidates");
        candidateShipIds.clear();
        for (long v : carr) candidateShipIds.add(v);
        antennaAngle = t.getDouble("antenna");
        scrScanAngle = t.getFloat("scr_angle");
        scrScanEl = t.getFloat("scr_el");
        manualCueHeld = t.getBoolean("scan_manual_held");
        // Older jars moved scr_angle while following a lock and kept the player's centre in scan_manual_*.
        if (manualCueHeld && t.contains("scan_manual_az") && !t.contains("scan_follow")) {
            scrScanAngle = t.getFloat("scan_manual_az");
            scrScanEl = t.getFloat("scan_manual_el");
        }
        scrScanEl = AirborneScanRaster.clampCenterEl(scrScanEl);
        // Lock-follow is on by default from AR-1; an old save's scan_auto=false was only the old default.
        scanAuto = AirborneScanRaster.loadFollow(t.contains("scan_follow"), t.getBoolean("scan_follow"));
        scanAzHalf = AirborneScanRaster.loadAzHalf(t.contains("scan_az_half"), t.getFloat("scan_az_half"));
        scanElHalf = AirborneScanRaster.loadElHalf(t.contains("scan_el_half"), t.getFloat("scan_el_half"));
        scanVolumeConfigured = t.contains("scan_volume_set") ? t.getBoolean("scan_volume_set") : t.contains("scan_az_half");
        eoAim = t.contains("eo_aim") && t.getBoolean("eo_aim");
        manualShortName = t.getString("manual_ch");
        autoLink = t.getBoolean("auto_link");
        if (t.contains("dl_callsign")) callsign = DataLinkRegistry.sanitizeCallsign(t.getString("dl_callsign"));
        if (t.contains("guidance_mode")) this.guidanceMode = GuidanceMode.fromString(t.getString("guidance_mode"));
        if (t.contains("head_track")) this.headTrackEnabled = t.getBoolean("head_track");
        if (t.getBoolean("ant_bound")) {
            this.boundAnt = new BlockPos(t.getInt("ant_x"), t.getInt("ant_y"), t.getInt("ant_z"));
        } else {
            this.boundAnt = null;
        }
        this.antennaExclusive = t.getBoolean("ant_excl");
        if (t.contains("iff_code")) this.iffCode = IffRegistry.clamp(t.getInt("iff_code"));
    }

    @Override
    public void onLoad() {
        super.onLoad();
        syncPoweredState();
        rebindIffRegistry();
    }

    private void rebindIffRegistry() {
        if (!(level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isVS2Present()) return;
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
        if (ship == null) return;
        long id = VS2ReflectionHelper.getShipId(ship);
        if (id == 0L) return;
        int adopted = IffRegistry.adopt(sl, id, iffCode, "airborneradar@ship=" + id);
        if (adopted != iffCode) {
            iffCode = adopted;
            setChanged();
        }
    }
    public void forceSync() { if (level instanceof ServerLevel sl) syncToClients(sl); }
}
