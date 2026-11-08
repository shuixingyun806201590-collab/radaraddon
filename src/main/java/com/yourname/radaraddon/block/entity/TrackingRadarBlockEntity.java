package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.DataLinkRegistry;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.VirtualTargetRegistry;
import com.yourname.radaraddon.network.DataLinkStatusPacket;
import com.yourname.radaraddon.network.TrackingDataPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.radar.SensorHalt;
import com.yourname.radaraddon.radar.SensorIdlePower;
import com.yourname.radaraddon.radar.SensorIlluminateIndex;
import com.yourname.radaraddon.radar.SensorScanOps;
import com.yourname.radaraddon.radar.SensorTickGate;
import com.yourname.radaraddon.guidance.aam.DecoyBreakLock;
import com.yourname.radaraddon.vs2.ShipEchoProjector;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import com.yourname.radaraddon.FcrSaSync;
import com.yourname.radaraddon.FcrStrikeTracker;
import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.network.GuidanceModeSyncPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import com.yourname.radaraddon.network.DataLinkStatusRow;

public class TrackingRadarBlockEntity extends BlockEntity implements MenuProvider {

    private boolean powered = true;
    private long lockedShipId = 0L;
    private double antennaAngle = 0.0;
    private double lockRange = 500.0;
    private static final double SCAN_RATE = 24.0;
    private static final double FOV_HALF = 15.0;
    private int tickCounter = 0;
    private int missCount = 0;
    /** 目标附近持续有诱饵的 tick，满则强制脱锁 */
    private int decoyBreakTicks = 0;
    private String linkedChannel = "";
    private boolean autoLink = true;
    private boolean dataLinkOp;

    private int lockSettleTicks = 0;
    private static final int SETTLE_DURATION = 100;

    private final List<Long> targetQueue = new ArrayList<>();
    private final Map<Long, Integer> targetTimeout = new HashMap<>();
    private static final int QUEUE_TIMEOUT = 1200;
    private final Set<Long> radarSourceIds = new HashSet<>();
    /** 雷达源目标 ID → 敌方火控/机载雷达方块坐标（反辐射失锁用） */
    private final Map<Long, BlockPos> radarSourceEmitters = new ConcurrentHashMap<>();

    private static final ConcurrentHashMap<ResourceKey<Level>, Set<TrackingRadarBlockEntity>> ACTIVE_TRACKING = new ConcurrentHashMap<>();

    private boolean warmingUp = false;
    private int warmUpTicks = 0;
    private boolean coolingDown = false;
    private int coolDownTicks = 0;
    private static final int WARM_UP_TOTAL = 60;
    private static final int COOL_DOWN_TOTAL = 100;
    private boolean idleHalted;
    private String manualShortName = "";

    // v3.5 舰载波段与模式
    private RadarBand radarBand = RadarBand.X;
    public enum TrackMode { STT, TWS }
    private TrackMode trackMode = TrackMode.STT;
    private int bandSwitchCooldown = 0;
    private static final int BAND_SWITCH_COOLDOWN = 60;
    private final Set<Long> degradedCueIds = new HashSet<>();
    private float feedGhz = com.yourname.radaraddon.radar.RadarFeedOps.DEFAULT_GHZ;
    private float feedHpbw = com.yourname.radaraddon.radar.RadarFeedOps.DEFAULT_HPBW;
    private int apW = 1;
    private int apH = 1;

    /** 锁稳度 0–1（结算/视场/干扰/距离） */
    private float trackQuality = 0f;
    private boolean jamHint = false;
    private transient com.yourname.radaraddon.sensor.RadarJamVerdict lastJam =
            com.yourname.radaraddon.sensor.RadarJamVerdict.NONE;
    private transient boolean lastTargetBurn;
    private float lastSyncedEchoProgress = -1f;

    private int iffCode = 0;
    @Nullable
    private BlockPos boundAnt;
    private boolean antennaExclusive;
    /** 客户端只在最近一拍画面包确认有锁时才盯视，避免船坞旧 NBT 把碟钉死。 */
    private long clientLockUntil = Long.MIN_VALUE;
    private boolean chunkUnloading;

    public TrackingRadarBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.TRACKING_RADAR_ENTITY.get(), pos, state);
    }

    /**
     * 按坐标取到的方块实体 → 跟踪雷达：本身是跟踪雷达方块，或操作台火控席核心自带的那台（PL-008 FC-5，坐标 = 核心）。
     * 按坐标找火控（制导、随动、交接、反辐射）都走这里，否则核心火控打出去的弹找不到照射源。
     * 返回类型故意是 {@link BlockEntity}：调用处写 {@code of(be) instanceof TrackingRadarBlockEntity t}（Java 17 不收无条件模式）。
     */
    @Nullable
    public static BlockEntity of(@Nullable BlockEntity be) {
        if (be instanceof TrackingRadarBlockEntity t) return t;
        if (be instanceof com.yourname.radaraddon.console.ConsoleCoreBlockEntity c) return c.fireControl().hosted();
        return null;
    }

    public static Set<TrackingRadarBlockEntity> getActiveRadars(ServerLevel level) {
        return ACTIVE_TRACKING.computeIfAbsent(level.dimension(), k -> ConcurrentHashMap.newKeySet());
    }

    public static boolean hasActiveLockOnShip(Level level, long shipId, BlockPos near) {
        if (level == null || near == null) return false;
        Set<TrackingRadarBlockEntity> set = ACTIVE_TRACKING.get(level.dimension());
        if (set != null && !set.isEmpty()) {
            double max = 48.0 * 48.0;
            for (TrackingRadarBlockEntity t : set) {
                if (t == null || t.isRemoved() || t.level != level) continue;
                if (!t.powered || t.lockedShipId == 0L) continue;
                long sid = ScanContext.ownShipId(level, t.worldPosition);
                if (shipId != 0L && sid != 0L) {
                    if (sid == shipId) return true;
                } else if (t.worldPosition.distSqr(near) <= max) {
                    return true;
                }
            }
        }
        return scanNearbyLockedTracking(level, shipId, near);
    }

    /** 已锁定的火控是否正在用这面碟（共享碟让路用）。 */
    public static boolean isLockedUsingDish(Level level, BlockPos dish) {
        if (level == null || dish == null) return false;
        // 客户端：操作台火控席自带的跟踪雷达只在服务端登记，客户端靠包 7 标志另记（否则同碟的搜索台在本地把盯视收回转圈，碟来回抽）
        if (level.isClientSide && com.yourname.radaraddon.console.ConsoleFcStare.holds(level, dish)) return true;
        Set<TrackingRadarBlockEntity> set = ACTIVE_TRACKING.get(level.dimension());
        if (set != null) {
            for (TrackingRadarBlockEntity t : set) {
                if (t == null || t.isRemoved() || t.level != level) continue;
                if (!t.powered || (t.lockedShipId == 0L && level.getGameTime() > t.manualUntil)) continue;
                if (!t.controlsDish()) continue; // 操作台火控席 ANT CTL 拨下：锁着也不占碟
                RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, t.worldPosition);
                if (ant != null && dish.equals(ant.getBlockPos())) return true;
            }
        }
        return false;
    }

    /** 客户端 ACTIVE 可能还没登记；按区块扫已锁定的火控，避免搜索抢天线。PERF-4：只扫已加载区块（getChunkNow）。 */
    private static boolean scanNearbyLockedTracking(Level level, long shipId, BlockPos near) {
        int cx = near.getX() >> 4;
        int cz = near.getZ() >> 4;
        double max = 48.0 * 48.0;
        for (int x = cx - 1; x <= cx + 1; x++) {
            for (int z = cz - 1; z <= cz + 1; z++) {
                net.minecraft.world.level.chunk.LevelChunk chunk = com.yourname.radaraddon.world.LoadedBlocks.chunk(level, x, z);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!(be instanceof TrackingRadarBlockEntity t) || t.isRemoved()) continue;
                    if (!t.powered || t.lockedShipId == 0L) continue;
                    long sid = ScanContext.ownShipId(level, t.getBlockPos());
                    if (shipId != 0L && sid != 0L) {
                        if (sid == shipId) return true;
                    } else if (t.getBlockPos().distSqr(near) <= max) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public int getIffCode() { return iffCode; }

    @Nullable
    public BlockPos getBoundAntennaPos() {
        return boundAnt;
    }

    public boolean isAntennaExclusive() {
        return antennaExclusive;
    }

    public void setAntennaBind(@Nullable BlockPos dish, boolean exclusive) {
        this.boundAnt = dish == null ? null : dish.immutable();
        this.antennaExclusive = dish != null && exclusive;
        setChanged();
    }

    public void setIffCode(int code, long shipId) {
        this.iffCode = IffRegistry.clamp(code);
        setChanged();
        if (!(level instanceof ServerLevel sl)) return;
        long sid = shipId;
        if (sid == 0L && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
            if (ship != null) sid = VS2ReflectionHelper.getShipId(ship);
        }
        if (sid != 0L) IffRegistry.setByPlayer(sl, sid, this.iffCode, "trackingradar@ship=" + sid, null);
        syncToClients(sl);
    }

    public RadarBand getRadarBand() { return radarBand; }
    public TrackMode getTrackMode() { return trackMode; }
    public int getBandSwitchCooldown() { return bandSwitchCooldown; }

    public void setRadarBand(RadarBand band) {
        // 波段由馈源频率覆盖，控制台按钮不再改。
    }

    public boolean hasDegradedCue() {
        if (lockedShipId != 0L) return degradedCueIds.contains(lockedShipId);
        if (!targetQueue.isEmpty()) return degradedCueIds.contains(targetQueue.get(0));
        return false;
    }

    private void pullFeedRf() {
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, worldPosition);
        RadarBand next = RadarBand.S;
        double dishR = com.yourname.radaraddon.combat.CombatRangeConfig.SEARCH_MIN_EFFECTIVE;
        if (ant != null) {
            feedGhz = ant.feedGhz();
            feedHpbw = ant.feedHpbw();
            apW = ant.apertureW();
            apH = ant.apertureH();
            next = RadarBand.fromGHz(feedGhz);
            if (ant.hasFeed()) dishR = ant.detectRange();
        } else {
            apW = 1;
            apH = 1;
        }
        if (this.radarBand != next) {
            this.radarBand = next;
            this.bandSwitchCooldown = com.yourname.radaraddon.radar.RadarFeedOps.TUNE_COOLDOWN;
            setChanged();
        }
        if (Math.abs(this.lockRange - dishR) > 0.5) {
            this.lockRange = dishR;
            setChanged();
        }
    }

    public void setTrackMode(TrackMode mode) {
        if (this.trackMode == mode) return;
        this.trackMode = mode;
        // 模式切换时，如果队列超出新模式容量，裁剪
        int maxSize = (mode == TrackMode.STT) ? 1 : 4;
        while (targetQueue.size() > maxSize) {
            long old = targetQueue.remove(0);
            targetTimeout.remove(old);
            radarSourceIds.remove(old);
            if (old == lockedShipId) unlock();
        }
        setChanged();
        if (level != null && !level.isClientSide) syncToClients((ServerLevel) level);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, TrackingRadarBlockEntity entity) {
        if (level.isClientSide) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        entity.pullFeedRf();
        if (level instanceof ServerLevel slOpen) {
            com.yourname.radaraddon.navalfc.NavalFcSlewBridge.noteFcr(slOpen, pos);
            if ((slOpen.getGameTime() % 20L) == 0L) {
                com.yourname.radaraddon.network.FcrWeaponActionPacket.syncOpenMenus(slOpen, pos);
            }
        }
        if (!entity.powered && !entity.warmingUp && !entity.coolingDown) {
            entity.haltIfNeeded();
            return;
        }
        if (entity.coolingDown) {
            entity.haltIfNeeded();
            entity.coolDownTicks--;
            if (entity.coolDownTicks <= 0) {
                entity.coolingDown = false;
                entity.coolDownTicks = 0;
                entity.setChanged();
                entity.syncToClients((ServerLevel) level);
            }
            return;
        }
        if (!VS2ReflectionHelper.isVS2Present()) return;
        if (entity.warmingUp) {
            entity.idleHalted = false;
            entity.warmUpTicks--;
            if (entity.warmUpTicks <= 0) {
                entity.warmingUp = false;
                entity.powered = true;
                entity.setChanged();
                entity.syncToClients((ServerLevel) level);
            } else {
                entity.setChanged();
                if (level.getGameTime() % 5 == 0) entity.syncToClients((ServerLevel) level);
                return;
            }
        }

        entity.idleHalted = false;
        if (entity.bandSwitchCooldown > 0) {
            entity.bandSwitchCooldown--;
            entity.setChanged();
        }
        if (level instanceof ServerLevel slIdle
                && SensorIdlePower.tickIdle(slIdle, pos, entity, SensorIdlePower.isGuiOrWatch(slIdle, pos)
                || entity.lockedShipId != 0L)) {
            return;
        }
        // 有锁时继续跟目标/诱饵脱锁/天线，不能等人站在 96 格内
        if (!SensorTickGate.shouldRun(level, pos) && entity.lockedShipId == 0L) return;
        if (level instanceof ServerLevel sl) {
            BlockPos rf = AntennaIndex.rfBlockOf(sl, pos);
            if (rf == null) {
                com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(sl, pos);
                if (entity.lockedShipId != 0) entity.unlock();
            } else {
                long sid = ScanContext.ownShipId(sl, pos);
                com.yourname.radaraddon.guidance.RadiatingEmitterIndex.upsert(sl, pos, sid,
                        com.yourname.radaraddon.guidance.RadiatingEmitterKind.TRACKING, true, rf);
            }
        }

        ACTIVE_TRACKING.computeIfAbsent(level.dimension(), k -> ConcurrentHashMap.newKeySet()).add(entity);

        entity.tickCounter++;

        if (entity.tickCounter % 80 == 0) {
            entity.rebindIffRegistry();
        }

        if (entity.tickCounter % 20 == 0) {
            entity.refreshDataLink((ServerLevel) level);
            entity.refreshQueueTimeout();
            entity.syncFromDataLink((ServerLevel) level);
        }

        if (entity.lockedShipId != 0 && level instanceof ServerLevel slDrop) {
            entity.refreshJam(slDrop, ScanContext.forTracking(entity, slDrop, pos));
            if (com.yourname.radaraddon.sensor.RadarJamRules.lockState(entity.getLastJam())
                    == com.yourname.radaraddon.sensor.JamLockState.BLIND) {
                entity.unlock();
            }
        }
        if (entity.lockedShipId != 0) {
            entity.updateTracking((ServerLevel) level);
            ShipEchoProjector.tick((ServerLevel) level, entity.lockedShipId);
            entity.driveAntenna((ServerLevel) level);
        }

        if (entity.tickCounter % 100 == 0 && entity.lockedShipId != 0) {
            entity.applyRWR((ServerLevel) level);
        }

        // 投影扫描：进度变化时每 3 tick；否则每 5 tick 心跳（目标运动）
        boolean echoScanning = entity.lockedShipId > 0
                && !ShipEchoProjector.get(entity.lockedShipId).complete();
        float echoProg = entity.lockedShipId > 0 ? ShipEchoProjector.get(entity.lockedShipId).progress() : 0f;
        boolean echoDirty = echoScanning && Float.compare(echoProg, entity.lastSyncedEchoProgress) != 0;
        boolean shouldSync = false;
        if (echoDirty && entity.tickCounter % 3 == 0) {
            shouldSync = true;
            entity.lastSyncedEchoProgress = echoProg;
        } else if (entity.tickCounter % 5 == 0) {
            shouldSync = true;
        }
        if (shouldSync) {
            entity.syncToClients((ServerLevel) level);
        }
    }

    private void refreshDataLink(ServerLevel level) {
        long myShipId = 0L;
        if (VS2ReflectionHelper.isVS2Present()) {
            Object myShip = VS2ReflectionHelper.getShipManagingPos(level, this.worldPosition);
            if (myShip != null) myShipId = VS2ReflectionHelper.getShipId(myShip);
        }

        if (!this.manualShortName.isEmpty()) {
            String full = DataLinkRegistry.findFullChannelByShortName(level, this.manualShortName);
            if (full != null) {
                var entry = DataLinkRegistry.getEntry(level, full);
                if (DataLinkRegistry.linkAllows(level, this.worldPosition, myShipId, this.iffCode, entry, this.dataLinkOp)) {
                    this.linkedChannel = full;
                    setChanged();
                    return;
                }
            }
            if (!this.linkedChannel.isEmpty() && !isChannelStale(level, this.linkedChannel)) {
                var keep = DataLinkRegistry.getEntry(level, this.linkedChannel);
                if (DataLinkRegistry.linkAllows(level, this.worldPosition, myShipId, this.iffCode, keep, this.dataLinkOp)) {
                    return;
                }
            }
            this.linkedChannel = "";
            setChanged();
            return;
        }

        if (this.autoLink) {
            String best = DataLinkRegistry.findBestAutoChannel(level, this.worldPosition, myShipId);
            if (best == null) best = "";
            if (!best.equals(this.linkedChannel)) {
                this.linkedChannel = best;
                setChanged();
            }
        }
    }

    private boolean isChannelStale(ServerLevel level, String channel) {
        return !DataLinkRegistry.isLive(level, DataLinkRegistry.getEntry(level, channel));
    }

    private void syncFromDataLink(ServerLevel level) {
        if (this.linkedChannel.isEmpty()) return;
        var entry = DataLinkRegistry.getEntry(level, this.linkedChannel);
        if (!DataLinkRegistry.isLive(level, entry)) return;
        long myShipId = ScanContext.ownShipId(level, worldPosition);
        if (!DataLinkRegistry.linkAllows(level, worldPosition, myShipId, iffCode, entry, this.dataLinkOp)) {
            this.linkedChannel = "";
            setChanged();
            return;
        }

        int maxSize = (trackMode == TrackMode.STT) ? 1 : 4;
        boolean changed = false;
        RadarBand srcBand = dataLinkSourceBand(level, entry);
        for (long shipId : entry.targetShipIds()) {
            if (!targetQueue.contains(shipId)) {
                if (srcBand != null) {
                    int gap = RadarBand.letterGap(this.radarBand, srcBand);
                    if (gap >= 2) continue;
                    if (gap == 1) degradedCueIds.add(shipId);
                    else degradedCueIds.remove(shipId);
                }
                if (targetQueue.size() >= maxSize) break;
                targetQueue.add(shipId);
                targetTimeout.put(shipId, QUEUE_TIMEOUT);
                changed = true;
            } else {
                targetTimeout.put(shipId, QUEUE_TIMEOUT);
                if (srcBand != null) {
                    int gap = RadarBand.letterGap(this.radarBand, srcBand);
                    if (gap == 1) degradedCueIds.add(shipId);
                    else if (gap == 0) degradedCueIds.remove(shipId);
                }
            }
            if (entry.radarSourceIds() != null && entry.radarSourceIds().contains(shipId)) {
                if (!radarSourceIds.contains(shipId)) {
                    radarSourceIds.add(shipId);
                    changed = true;
                }
            }
        }
        if (changed) {
            setChanged();
            syncToClients(level);
        }
    }

    public void setManualChannel(String shortName) {
        setManualChannel(shortName, false);
    }

    public void setManualChannel(String shortName, boolean op) {
        if ("__AUTO__".equals(shortName)) {
            this.manualShortName = "";
            this.autoLink = true;
            this.dataLinkOp = false;
            if (this.level instanceof ServerLevel sl) {
                refreshDataLink(sl);
                setChanged();
                syncToClients(sl);
            }
        } else if ("__CANCEL__".equals(shortName)) {
            this.manualShortName = "";
            this.linkedChannel = "";
            this.autoLink = false;
            this.dataLinkOp = false;
            setChanged();
            if (this.level instanceof ServerLevel sl) syncToClients(sl);
        } else {
            this.manualShortName = shortName != null ? shortName : "";
            this.autoLink = false;
            this.dataLinkOp = op;
            if (this.level instanceof ServerLevel sl) {
                refreshDataLink(sl);
                setChanged();
                syncToClients(sl);
            }
        }
    }

    private void refreshQueueTimeout() {
        targetTimeout.replaceAll((k, v) -> v - 20);
        targetTimeout.entrySet().removeIf(e -> e.getValue() <= 0);
        targetQueue.removeIf(id -> !targetTimeout.containsKey(id));
        radarSourceIds.removeIf(id -> !targetQueue.contains(id));
        degradedCueIds.removeIf(id -> !targetQueue.contains(id));
    }

    // v3.5：队列容量限制 STT=1, TWS=4，FIFO
    public void addToQueue(long shipId) { addToQueue(shipId, false); }

    public void addToQueue(long shipId, boolean isRadarSource) {
        if (!targetQueue.contains(shipId)) {
            int maxSize = (trackMode == TrackMode.STT) ? 1 : 4;
            while (targetQueue.size() >= maxSize) {
                long old = targetQueue.remove(0);
                targetTimeout.remove(old);
                radarSourceIds.remove(old);
                if (old == lockedShipId) unlock();
            }
            targetQueue.add(shipId);
        }
        targetTimeout.put(shipId, QUEUE_TIMEOUT);
        degradedCueIds.remove(shipId);
        if (isRadarSource) radarSourceIds.add(shipId);
        else {
            radarSourceIds.remove(shipId);
            radarSourceEmitters.remove(shipId);
        }
        setChanged();
        if (this.level instanceof ServerLevel sl) syncToClients(sl);
    }

    public void bindRadarSourceEmitter(long targetId, BlockPos emitterPos) {
        if (targetId == 0 || emitterPos == null) return;
        radarSourceIds.add(targetId);
        radarSourceEmitters.put(targetId, emitterPos.immutable());
        setChanged();
    }

    public BlockPos getRadarSourceEmitter(long targetId) {
        return radarSourceEmitters.get(targetId);
    }

    public void removeFromQueue(long shipId) {
        targetQueue.remove(shipId);
        targetTimeout.remove(shipId);
        radarSourceIds.remove(shipId);
        radarSourceEmitters.remove(shipId);
        if (this.lockedShipId == shipId) {
            unlock();
        }
        setChanged();
        if (this.level instanceof ServerLevel sl) syncToClients(sl);
    }

    public List<Long> getTargetQueue() { return new ArrayList<>(targetQueue); }
    public Set<Long> getRadarSourceIds() { return new HashSet<>(radarSourceIds); }

    private void updateTracking(ServerLevel level) {
        ScanContext ctx = ScanContext.forTracking(this, level, worldPosition);
        Vec3 radarPos = ctx.origin;

        var realOpt = VsShipCache.get(level, lockedShipId);
        if (realOpt.isPresent()) {
            var ship = realOpt.get();
            Vec3 aim = SensorScanOps.lockAim(level, radarPos, lockedShipId, ship.pos(), ctx);
            Vec3 toTarget = aim.subtract(radarPos);
            double dist = toTarget.length();

            if (dist > lockRange) {
                unlock();
                return;
            }
            if (!ctx.targetVisible(ship.pos())) {
                unlock();
                return;
            }
            if (!com.yourname.radaraddon.sensor.SensorCore.enabled() && !ctx.rfLock(ship.pos())) {
                missCount++;
                if (missCount >= 10) {
                    unlock();
                }
                return;
            }
            if (tryDecoyUnlock(level, ship.predictedPos(level.getGameTime()))) {
                return;
            }

            refreshJam(level, ctx);
            lastTargetBurn = com.yourname.radaraddon.ew.EwBurnThrough.lockBurn(radarPos, aim, ship.vel());
            com.yourname.radaraddon.sensor.JamLockState jamState =
                    com.yourname.radaraddon.sensor.RadarJamRules.lockState(lastJam);
            this.jamHint = com.yourname.radaraddon.sensor.RadarJamRules.anyJam(lastJam);
            if (jamState == com.yourname.radaraddon.sensor.JamLockState.BEAM) {
                missCount += 3;
            }

            double targetBearing = Math.toDegrees(Math.atan2(toTarget.z, toTarget.x));
            double angleDiff = slewAntennaTo(targetBearing);

            if (lockSettleTicks > 0) {
                lockSettleTicks--;
                this.trackQuality = Math.max(0.05f, 1f - lockSettleTicks / (float) SETTLE_DURATION) * 0.45f;
                return;
            }

            if(com.yourname.radaraddon.campaign.CampaignSavedData.contactId(lockedShipId)&&com.yourname.radaraddon.sensor.SensorCore.enabled()&&!SensorScanOps.kernelSees(level,radarPos,lockedShipId,ctx)){
                trackQuality=Math.max(0,trackQuality-.1f);if(++missCount>=10)unlock();return;
            }
            double effectiveFov = com.yourname.radaraddon.sensor.RadarJamRules.burnLamp(lastJam, lastTargetBurn)
                    ? 30.0 : FOV_HALF;
            if (jamState == com.yourname.radaraddon.sensor.JamLockState.BEAM) {
                // keep missCount from jam
            } else if (Math.abs(angleDiff) > effectiveFov) {
                missCount++;
            } else {
                missCount = 0;
            }

            // 锁稳度：视场居中 + 距离适中 + 无干扰
            float fovQ = (float) Math.max(0, 1.0 - Math.abs(angleDiff) / effectiveFov);
            float rangeQ = (float) Math.max(0.2, 1.0 - dist / Math.max(1.0, lockRange));
            float jamQ = com.yourname.radaraddon.sensor.RadarJamRules.suppressed(lastJam) ? 0.35f : 1f;
            float missQ = Math.max(0f, 1f - missCount / 3f);
            this.trackQuality = Math.max(0.05f, Math.min(1f, 0.25f * fovQ + 0.25f * rangeQ + 0.25f * jamQ + 0.25f * missQ));
            float manQ = com.yourname.radaraddon.radar.SearchEchoQuality.maneuverMul(ship.vel());
            float losQ = com.yourname.radaraddon.radar.SensorRf.clarity(level, radarPos, ship.pos(),
                    com.yourname.radaraddon.radar.SensorRf.lambdaGhz(feedGhz));
            this.trackQuality *= 0.55f + 0.45f * manQ;
            this.trackQuality *= 0.45f + 0.55f * losQ;
            RadarAntennaBlockEntity dish = AntennaIndex.findForConsole(level, worldPosition);
            float tx = dish != null && dish.hasFeed() ? dish.illuminEta() : 1f;
            this.trackQuality *= com.yourname.radaraddon.radar.RadarWaveQuality.echoMul(tx);
            this.trackQuality = Math.max(0.05f, Math.min(1f, this.trackQuality));

            if (missCount >= 3) {
                unlock();
            } else {
                SensorIlluminateIndex.publish(level, lockedShipId, ctx.ownShipId,
                        com.yourname.radaraddon.sensor.IlluminateKind.SARH, targetBearing, this.trackQuality);
            }
            return;
        }

        var virOpt = VirtualTargetRegistry.get(level, lockedShipId);
        if (virOpt.isPresent()) {
            var vt = virOpt.get();
            Vec3 targetPos = vt.worldPos();
            double dist = targetPos.distanceTo(radarPos);
            if (dist > lockRange) {
                unlock();
                return;
            }
            if (tryDecoyUnlock(level, targetPos)) {
                return;
            }
            Vec3 toTarget = targetPos.subtract(radarPos);
            double targetBearing = Math.toDegrees(Math.atan2(toTarget.z, toTarget.x));
            slewAntennaTo(targetBearing);

            if (lockSettleTicks > 0) {
                lockSettleTicks--;
            }
            missCount = 0;
            return;
        }

        var ghostOpt = com.yourname.radaraddon.carrier.GhostAircraftRegistry.get(level, lockedShipId);
        if (ghostOpt.isPresent()) {
            var g = ghostOpt.get();
            Vec3 targetPos = g.pos();
            double dist = targetPos.distanceTo(radarPos);
            if (dist > lockRange) {
                unlock();
                return;
            }
            if (!ctx.targetVisible(targetPos)) {
                unlock();
                return;
            }
            if (!com.yourname.radaraddon.sensor.SensorCore.enabled() && !ctx.rfLock(targetPos)) {
                missCount++;
                if (missCount >= 10) unlock();
                return;
            }
            if (tryDecoyUnlock(level, targetPos)) {
                return;
            }
            lastTargetBurn = false;
            refreshJam(level, ctx);
            com.yourname.radaraddon.sensor.JamLockState ghostState =
                    com.yourname.radaraddon.sensor.RadarJamRules.lockState(lastJam);
            this.jamHint = com.yourname.radaraddon.sensor.RadarJamRules.anyJam(lastJam);
            if (ghostState == com.yourname.radaraddon.sensor.JamLockState.BEAM) {
                missCount += 3;
            }
            Vec3 toTarget = targetPos.subtract(radarPos);
            double targetBearing = Math.toDegrees(Math.atan2(toTarget.z, toTarget.x));
            double angleDiff = slewAntennaTo(targetBearing);
            if (lockSettleTicks > 0) {
                lockSettleTicks--;
                return;
            }
            double effectiveFov = com.yourname.radaraddon.sensor.RadarJamRules.burnLamp(lastJam, false)
                    ? 30.0 : FOV_HALF;
            if (ghostState == com.yourname.radaraddon.sensor.JamLockState.BEAM) {
                // keep missCount from the beam
            } else if (Math.abs(angleDiff) > effectiveFov) missCount++;
            else missCount = 0;
            if (missCount >= 3) unlock();
            return;
        }

        missCount++;
        if (missCount >= 3) unlock();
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
                    new com.yourname.radaraddon.network.GuidanceModeSyncPacket(worldPosition, mode.name(), true));
        }
    }

    private void applyRWR(ServerLevel level) {
        var effect = ForgeRegistries.MOB_EFFECTS.getValue(
                new ResourceLocation("radaraddon", "lockon_2")
        );
        if (effect == null) return;

        long myId = ScanContext.ownShipId(level, worldPosition);
        if (myId != 0L && IffRegistry.isFriend(level, myId, lockedShipId)) return;

        VsShipCache.get(level, lockedShipId).ifPresent(ship -> {
            VS2ReflectionHelper.forPlayersNearShip(level, ship.pos(), ship.dx(), ship.dy(), ship.dz(), sp ->
                    sp.addEffect(new MobEffectInstance(effect, 100, 1, false, false, false)));
        });
    }

    private void syncToClients(ServerLevel level) {
        Vec3 radarPos = VsShipCache.getRadarWorldPos(level, worldPosition);
        Vec3 tPos = Vec3.ZERO;
        Vec3 tVel = Vec3.ZERO;
        double dist = 0.0;
        boolean burnThrough = false;
        double tDx = 0, tDy = 0, tDz = 0;

        if (lockedShipId != 0) {
            var realOpt = VsShipCache.get(level, lockedShipId);
            if (realOpt.isPresent()) {
                var ship = realOpt.get();
                tPos = ship.pos();
                tVel = ship.vel();
                dist = ship.pos().distanceTo(radarPos);
                burnThrough = com.yourname.radaraddon.sensor.RadarJamRules.burnLamp(getLastJam(), lastTargetBurn);
                tDx = ship.dx();
                tDy = ship.dy();
                tDz = ship.dz();
            } else {
                var virOpt = VirtualTargetRegistry.get(level, lockedShipId);
                if (virOpt.isPresent()) {
                    tPos = virOpt.get().worldPos();
                    tVel = Vec3.ZERO;
                    dist = tPos.distanceTo(radarPos);
                } else {
                    var ghostOpt = com.yourname.radaraddon.carrier.GhostAircraftRegistry.get(level, lockedShipId);
                    if (ghostOpt.isPresent()) {
                        var g = ghostOpt.get();
                        tPos = g.pos();
                        tVel = g.vel();
                        dist = tPos.distanceTo(radarPos);
                        tDx = g.dx();
                        tDy = g.dy();
                        tDz = g.dz();
                        com.yourname.radaraddon.carrier.AircraftEchoSilhouette.ensureProjected(lockedShipId, g.modelId());
                    }
                }
            }
        }

        byte[] echoSide = new byte[0];
        byte[] echoTop = new byte[0];
        boolean echoComplete = false;
        float echoProgress = 0f;
        if (lockedShipId > 0) {
            var echo = ShipEchoProjector.get(lockedShipId);
            if (echo.hasBits()) {
                echoSide = echo.side();
                echoTop = echo.top();
                echoComplete = echo.complete();
                echoProgress = echo.progress();
            }
        }

        TrackingDataPacket pkt = buildTrackingPacket(tPos, tVel, dist, burnThrough, tDx, tDy, tDz,
                echoSide, echoTop, echoComplete, echoProgress);

        RadarAddonNetwork.sendToNearbyPlayers(level, worldPosition, pkt);

        DataLinkStatusPacket dlPkt = buildDataLinkStatusPacket();
        RadarAddonNetwork.sendToNearbyPlayers(level, worldPosition, dlPkt);
        com.yourname.radaraddon.display.SensorFeedWatchRegistry.forEachWatcher(level, worldPosition, this::syncToPlayer);
        com.yourname.radaraddon.radar.AntennaBindOps.syncDirectory(level, worldPosition,
                com.yourname.radaraddon.radar.AntennaBindOps.Kind.FCR);
    }

    private TrackingDataPacket buildTrackingPacket(Vec3 tPos, Vec3 tVel, double dist, boolean burnThrough,
                                                   double tDx, double tDy, double tDz,
                                                   byte[] echoSide, byte[] echoTop,
                                                   boolean echoComplete, float echoProgress) {
        float cpa = -1f, cpaT = -1f;
        if (level instanceof ServerLevel sl && lockedShipId != 0 && tPos != null) {
            var c = com.yourname.radaraddon.guidance.aam.InboundMissDistance.bestAgainstShip(
                    sl, lockedShipId, tPos, tVel != null ? tVel : Vec3.ZERO);
            if (Double.isFinite(c.missMeters()) && c.missMeters() < 1e5) {
                cpa = (float) c.missMeters();
                cpaT = (float) c.timeToCpaSec();
            }
        }
        boolean lockedFriend = false;
        long myId = 0L;
        float heading = 90f;
        float lrx = 0f, lry = 0f, lrz = 0f;
        java.util.List<com.yourname.radaraddon.network.FcrSaContact> queueC = java.util.List.of();
        java.util.List<com.yourname.radaraddon.network.FcrSaContact> inboundC = java.util.List.of();
        if (level instanceof ServerLevel sl) {
            heading = FcrSaSync.ownHeadingDeg(sl, worldPosition);
            Vec3 origin = FcrSaSync.radarOrigin(sl, worldPosition);
            if (lockedShipId != 0 && tPos != null && origin != null) {
                Vec3 r = tPos.subtract(origin);
                lrx = (float) r.x;
                lry = (float) r.y;
                lrz = (float) r.z;
            }
            Object own = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
            myId = own == null ? 0L : VS2ReflectionHelper.getShipId(own);
            lockedFriend = lockedShipId != 0 && IffRegistry.isFriend(sl, myId, lockedShipId);
            queueC = FcrSaSync.queueContacts(sl, worldPosition, targetQueue, radarSourceIds, lockedShipId, myId);
            inboundC = FcrSaSync.inboundAtLocked(sl, worldPosition, lockedShipId, tPos,
                    FcrStrikeTracker.activeMunitionIds());
        }
        return new TrackingDataPacket(
                worldPosition, lockedShipId, normalizeAngle(antennaAngle), tPos, tVel, dist, burnThrough,
                warmingUp, warmUpTicks, coolingDown, coolDownTicks, powered,
                radarBand, trackMode, bandSwitchCooldown, guidanceMode.name(),
                tDx, tDy, tDz,
                echoSide, echoTop, echoComplete, echoProgress, cpa, cpaT,
                trackQuality, jamHint, lockSettleTicks, missCount, iffCode, lockedFriend,
                heading, lrx, lry, lrz, queueC, inboundC,
                feedGhz, feedHpbw, apW, apH
        );
    }

    @Nullable
    private RadarBand dataLinkSourceBand(ServerLevel level, DataLinkRegistry.DataLinkEntry entry) {
        if (level == null || entry == null || entry.radarPos() == null) return null;
        var be = com.yourname.radaraddon.world.ExistingBlockEntities.get(level, entry.radarPos());
        if (be instanceof SearchRadarBlockEntity sr) return sr.getRadarBand();
        if (be instanceof AirborneRadarBlockEntity) {
            RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, entry.radarPos());
            if (ant != null && ant.hasFeed()) return RadarBand.fromGHz(ant.feedGhz());
            return RadarBand.X;
        }
        return null;
    }

    private DataLinkStatusPacket buildDataLinkStatusPacket() {
        boolean live = false;
        java.util.List<DataLinkStatusRow> dir = java.util.List.of();
        if (level instanceof ServerLevel sl) {
            live = DataLinkRegistry.isLive(sl, DataLinkRegistry.getEntry(sl, linkedChannel));
            dir = buildLinkDirectory(sl);
        }
        return new DataLinkStatusPacket(
                worldPosition, linkedChannel, live,
                new ArrayList<>(targetQueue), new ArrayList<>(radarSourceIds),
                warmingUp, warmUpTicks, coolingDown, coolDownTicks, manualShortName, powered,
                autoLink, dir);
    }

    private java.util.List<DataLinkStatusRow> buildLinkDirectory(ServerLevel sl) {
        long myId = ScanContext.ownShipId(sl, worldPosition);
        java.util.List<DataLinkStatusRow> rows = new ArrayList<>();
        for (var c : DataLinkRegistry.snapshot(sl, worldPosition, myId)) {
            rows.add(new DataLinkStatusRow(
                    c.callsign(),
                    (byte) (c.kind() == DataLinkRegistry.Kind.AIRBORNE ? 1 : 0),
                    c.contacts(),
                    c.sameShip(),
                    c.channel().equals(linkedChannel),
                    (float) c.distance()));
        }
        return rows;
    }

    /** 推给指定玩家（墙屏远程拉取），不依赖 TRACKING_CHUNK。 */
    public void syncToPlayer(ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return;
        Vec3 radarPos = VsShipCache.getRadarWorldPos(sl, worldPosition);
        Vec3 tPos = Vec3.ZERO;
        Vec3 tVel = Vec3.ZERO;
        double dist = 0.0;
        boolean burnThrough = false;
        double tDx = 0, tDy = 0, tDz = 0;

        if (lockedShipId != 0) {
            var realOpt = VsShipCache.get(sl, lockedShipId);
            if (realOpt.isPresent()) {
                var ship = realOpt.get();
                tPos = ship.pos();
                tVel = ship.vel();
                dist = ship.pos().distanceTo(radarPos);
                burnThrough = com.yourname.radaraddon.sensor.RadarJamRules.burnLamp(getLastJam(), lastTargetBurn);
                tDx = ship.dx();
                tDy = ship.dy();
                tDz = ship.dz();
            } else {
                var virOpt = VirtualTargetRegistry.get(sl, lockedShipId);
                if (virOpt.isPresent()) {
                    tPos = virOpt.get().worldPos();
                    tVel = Vec3.ZERO;
                    dist = tPos.distanceTo(radarPos);
                } else {
                    var ghostOpt = com.yourname.radaraddon.carrier.GhostAircraftRegistry.get(sl, lockedShipId);
                    if (ghostOpt.isPresent()) {
                        var g = ghostOpt.get();
                        tPos = g.pos();
                        tVel = g.vel();
                        dist = tPos.distanceTo(radarPos);
                        tDx = g.dx();
                        tDy = g.dy();
                        tDz = g.dz();
                    }
                }
            }
        }

        byte[] echoSide = new byte[0];
        byte[] echoTop = new byte[0];
        boolean echoComplete = false;
        float echoProgress = 0f;
        if (lockedShipId > 0) {
            var echo = ShipEchoProjector.get(lockedShipId);
            if (echo.hasBits()) {
                echoSide = echo.side();
                echoTop = echo.top();
                echoComplete = echo.complete();
                echoProgress = echo.progress();
            }
        }

        RadarAddonNetwork.sendToClient(player, buildTrackingPacket(tPos, tVel, dist, burnThrough, tDx, tDy, tDz,
                echoSide, echoTop, echoComplete, echoProgress));
        RadarAddonNetwork.sendToClient(player, buildDataLinkStatusPacket());
        RadarAddonNetwork.sendToClient(player,
                com.yourname.radaraddon.radar.AntennaBindOps.buildDirectory(sl, worldPosition,
                        com.yourname.radaraddon.radar.AntennaBindOps.Kind.FCR, boundAnt, antennaExclusive));
    }

    public com.yourname.radaraddon.sensor.RadarJamVerdict getLastJam() {
        return lastJam != null ? lastJam : com.yourname.radaraddon.sensor.RadarJamVerdict.NONE;
    }

    private void refreshJam(ServerLevel level, ScanContext ctx) {
        Vec3 origin = ctx != null ? ctx.origin : VsShipCache.getRadarWorldPos(level, worldPosition);
        lastJam = com.yourname.radaraddon.radar.SensorScanOps.jamVerdict(level,
                com.yourname.radaraddon.radar.SensorScanOps.trackingQuery(level, origin, lockedShipId, ctx));
    }

    public void lock(long shipId) {
        lock(shipId, null);
    }

    public void lock(long shipId, Player actor) {
        if (!this.powered) return;  // ← 关机状态下拒绝锁定
        if (this.level instanceof ServerLevel slJam) {
            long own = ScanContext.ownShipId(slJam, worldPosition);
            if (com.yourname.radaraddon.ew.AiGroundEwIndex.tryJamLock(slJam, own, shipId, actor)) {
                return;
            }
        }
        if (this.level instanceof ServerLevel slJamQ) {
            refreshJam(slJamQ, ScanContext.forTracking(this, slJamQ, worldPosition));
            if (com.yourname.radaraddon.sensor.RadarJamRules.suppressed(getLastJam())) {
                lastJam = com.yourname.radaraddon.sensor.RadarJamVerdict.NONE;
                return;
            }
        }
        if (this.level instanceof ServerLevel sl0 && AntennaIndex.findForConsole(sl0, worldPosition) == null) {
            return;
        }
        if (this.level instanceof ServerLevel sl) {
            Vec3 pos = null;
            var real = VsShipCache.get(sl, shipId);
            if (real.isPresent()) pos = real.get().pos();
            else {
                var ghost = com.yourname.radaraddon.carrier.GhostAircraftRegistry.get(sl, shipId);
                if (ghost.isPresent()) pos = ghost.get().pos();
            }
            if (pos != null) {
                ScanContext ctx = ScanContext.forTracking(this, sl, worldPosition);
                if (!ctx.targetVisible(pos) || !ctx.inRange(pos) || !ctx.rfAcquire(pos)) {
                    return;
                }
            }
        }
        this.lockedShipId = shipId;
        this.missCount = 0;
        this.lockSettleTicks = SETTLE_DURATION;
        this.trackQuality = 0.15f;
        this.jamHint = false;
        this.lastSyncedEchoProgress = -1f;
        ShipEchoProjector.clear(shipId);
        setChanged();
        if (this.level instanceof ServerLevel sl) {
            RadarRegistry.registerTracking(sl, this.worldPosition, shipId);
            if (com.yourname.radaraddon.carrier.GhostAircraftRegistry.isGhostId(shipId)) {
                com.yourname.radaraddon.carrier.GhostAircraftRegistry.get(sl, shipId).ifPresent(g ->
                        com.yourname.radaraddon.carrier.AircraftEchoSilhouette.ensureProjected(shipId, g.modelId()));
            } else {
                ShipEchoProjector.tick(sl, shipId);
            }
            syncToClients(sl);
            sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    private boolean tryDecoyUnlock(ServerLevel level, Vec3 targetPos) {
        int n = DecoyBreakLock.countNear(level, targetPos);
        if (n <= 0) {
            decoyBreakTicks = 0;
            return false;
        }
        decoyBreakTicks++;
        if (decoyBreakTicks >= 8 || DecoyBreakLock.tryBreakRadar(level, targetPos, 1)) {
            decoyBreakTicks = 0;
            unlock();
            return true;
        }
        return false;
    }

    public void unlock() {
        if (this.lockedShipId != 0) {
            long oldId = this.lockedShipId;
            this.lockedShipId = 0L;
            releaseDishStare();
            this.missCount = 0;
            this.decoyBreakTicks = 0;
            this.lockSettleTicks = 0;
            this.trackQuality = 0f;
            this.jamHint = false;
            this.lastJam = com.yourname.radaraddon.sensor.RadarJamVerdict.NONE;
            this.lastTargetBurn = false;
            this.lastSyncedEchoProgress = -1f;
            ShipEchoProjector.clear(oldId);
            if (this.level instanceof ServerLevel sl) {
                RadarRegistry.unregisterTracking(sl, this.worldPosition);
            }
            setChanged();
            if (this.level instanceof ServerLevel sl) {
                syncToClients(sl);
                sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            }
        }
    }

    private void removeFromActive() {
        if (this.level != null) {
            ACTIVE_TRACKING.computeIfPresent(this.level.dimension(), (k, v) -> {
                v.remove(this);
                return v;
            });
        }
    }

    @Override
    public void onChunkUnloaded() {
        this.chunkUnloading = true;
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        if (this.level instanceof ServerLevel sl) {
            try {
                RadarRegistry.unregisterTracking(sl, this.worldPosition);
            } catch (Throwable ignored) {}
            if (!chunkUnloading && boundAnt != null) {
                try {
                    AntennaIndex.releaseConsole(sl, boundAnt, worldPosition);
                } catch (Throwable ignored) {}
            }
        }
        super.setRemoved();
        removeFromActive();
    }

    public boolean isLocked() { return lockedShipId != 0; }
    public long getLockedShipId() { return lockedShipId; }
    /** 操作台火控席手动跟踪（PL-008 FC-2）：手动指向期间搜索台让出共享碟（同已锁定）。操作台每 tick 续一次。 */
    private long manualUntil = Long.MIN_VALUE;

    public void markManual(long gameTime) {
        manualUntil = gameTime + 10;
        if (level != null) ACTIVE_TRACKING.computeIfAbsent(level.dimension(), k -> ConcurrentHashMap.newKeySet()).add(this);
    }

    /** 操作台火控席（PL-008 FC-1）只读：跟踪质量 0..1。 */
    public float getTrackQuality() { return trackQuality; }
    /** 操作台火控席只读：锁定后稳定还剩几 tick（0 = 已稳定跟踪）。 */
    public int getLockSettleTicks() { return lockSettleTicks; }
    /** 操作台火控席只读：锁定且已过稳定期。 */
    public boolean isLockSettled() { return lockedShipId != 0 && lockSettleTicks <= 0; }
    /** 操作台火控席只读：锁定目标世界坐标（无锁 / 丢失 → null）。 */
    @Nullable
    public Vec3 lockedTargetPos(ServerLevel sl) { return lockedShipId == 0 ? null : lockedWorldPos(sl); }
    public double getAntennaAngle() { return normalizeAngle(antennaAngle); }
    public double getLockRange() { return lockRange; }

    public void clientMirrorLock(long shipId, boolean on, boolean warming, boolean cooling) {
        if (level == null || !level.isClientSide) return;
        this.lockedShipId = shipId;
        this.powered = on;
        this.warmingUp = warming;
        this.coolingDown = cooling;
        if (shipId != 0L && on) {
            this.clientLockUntil = level.getGameTime() + 40L;
        } else {
            this.clientLockUntil = Long.MIN_VALUE;
            releaseDishStare();
        }
    }

    public void clientTick() {
        if (level == null || !level.isClientSide) return;
        boolean live = powered && lockedShipId != 0L && level.getGameTime() <= clientLockUntil;
        if (live) {
            ACTIVE_TRACKING.computeIfAbsent(level.dimension(), k -> ConcurrentHashMap.newKeySet()).add(this);
            driveAntenna(level);
        } else {
            if (clientLockUntil != Long.MIN_VALUE && level.getGameTime() > clientLockUntil) {
                clientLockUntil = Long.MIN_VALUE;
                releaseDishStare();
            }
            removeFromActive();
        }
    }

    private void releaseDishStare() {
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, worldPosition);
        if (ant != null) ant.endStare();
    }

    /** 锁定 / 手动时是否把碟拧向目标（跟踪雷达方块恒为 true；操作台火控席可由 ANT CTL 放开，PL-008 FC-6）。 */
    public boolean controlsDish() {
        return true;
    }

    public void driveAntenna(Level sl) {
        if (sl == null || !powered || lockedShipId == 0) return;
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(sl, worldPosition);
        if (ant == null) return;
        Vec3 tgt = resolveLockedWorldPos(sl);
        float hdg = tgt != null
                ? ant.headingToward(tgt)
                : (float) ScanContext.normalizeAngle(antennaAngle);
        ant.commandStare(RadarAntennaBlockEntity.PRI_TRACK_STARE, hdg, worldPosition);
    }

    private double slewAntennaTo(double targetBearing) {
        double angleDiff = normalizeAngle(targetBearing - antennaAngle);
        antennaAngle = normalizeAngle(
                antennaAngle + Math.signum(angleDiff) * Math.min(Math.abs(angleDiff), SCAN_RATE));
        setChanged();
        return angleDiff;
    }

    @Nullable
    private Vec3 resolveLockedWorldPos(Level sl) {
        if (sl instanceof ServerLevel server) return lockedWorldPos(server);
        if (lockedShipId == 0L || !VS2ReflectionHelper.isVS2Present()) return null;
        Object ship = VS2ReflectionHelper.getShipById(sl, lockedShipId);
        if (ship == null) return null;
        return VS2ReflectionHelper.getShipPosFromShipyard(ship);
    }

    @Nullable
    private Vec3 lockedWorldPos(ServerLevel sl) {
        var real = VsShipCache.get(sl, lockedShipId);
        if (real.isPresent()) return real.get().pos();
        var vir = VirtualTargetRegistry.get(sl, lockedShipId);
        if (vir.isPresent()) return vir.get().worldPos();
        var ghost = com.yourname.radaraddon.carrier.GhostAircraftRegistry.get(sl, lockedShipId);
        return ghost.map(g -> g.pos()).orElse(null);
    }
    public String getLinkedChannel() { return linkedChannel; }
    public boolean isAutoLink() { return autoLink; }
    public String getManualShortName() { return manualShortName; }

    public Vec3 getWorldPos() {
        if (this.level != null && !this.level.isClientSide) {
            return VsShipCache.getRadarWorldPos((ServerLevel) this.level, this.worldPosition);
        }
        return Vec3.atCenterOf(this.worldPosition);
    }

    public void setPowered(boolean targetPowered) {
        if (targetPowered) {
            if (this.warmingUp || this.powered) return;
            this.coolingDown = false;
            this.coolDownTicks = 0;
            this.warmingUp = true;
            this.warmUpTicks = WARM_UP_TOTAL;
            this.idleHalted = false;
            setChanged();
            if (this.level != null && !this.level.isClientSide) syncToClients((ServerLevel) this.level);
        } else {
            boolean wasOn = this.powered || this.warmingUp;
            this.powered = false;
            this.warmingUp = false;
            if (this.lockedShipId != 0) unlock();
            if (wasOn) {
                this.coolingDown = true;
                this.coolDownTicks = COOL_DOWN_TOTAL;
            }
            haltIfNeeded();
            setChanged();
            if (this.level != null && !this.level.isClientSide) syncToClients((ServerLevel) this.level);
        }
    }

    private void haltIfNeeded() {
        if (idleHalted) return;
        idleHalted = true;
        removeFromActive();
        SensorHalt.haltRadar(level, worldPosition);
    }
    public boolean isPowered() { return powered; }
    public boolean isWarmingUp() { return warmingUp; }

    public boolean isCoolingDown() { return coolingDown; }

    @Override
    public Component getDisplayName() { return Component.literal("舰载火控雷达"); }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new com.yourname.radaraddon.menu.TrackingRadarMenu(containerId, this.worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putBoolean("powered", powered);
        tag.putLong("locked_ship", lockedShipId);
        tag.putDouble("antenna_angle", normalizeAngle(antennaAngle));
        tag.putString("linked_channel", linkedChannel);
        tag.putBoolean("auto_link", autoLink);
        tag.putBoolean("warming_up", warmingUp);
        tag.putInt("warm_up_ticks", warmUpTicks);
        tag.putBoolean("cooling_down", coolingDown);
        tag.putInt("cool_down_ticks", coolDownTicks);
        tag.putString("manual_channel", manualShortName);
        tag.putString("radar_band", radarBand.name());
        tag.putString("track_mode", trackMode.name());
        tag.putInt("band_cd", bandSwitchCooldown);
        tag.putString("guidance_mode", guidanceMode.name());
        tag.putInt("iff_code", iffCode);
        tag.putBoolean("ant_bound", boundAnt != null);
        if (boundAnt != null) {
            tag.putInt("ant_x", boundAnt.getX());
            tag.putInt("ant_y", boundAnt.getY());
            tag.putInt("ant_z", boundAnt.getZ());
        }
        tag.putBoolean("ant_excl", antennaExclusive);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("powered")) this.powered = tag.getBoolean("powered");
        if (tag.contains("locked_ship")) this.lockedShipId = tag.getLong("locked_ship");
        if (tag.contains("antenna_angle")) this.antennaAngle = normalizeAngle(tag.getDouble("antenna_angle"));
        if (tag.contains("linked_channel")) this.linkedChannel = tag.getString("linked_channel");
        if (tag.contains("auto_link")) this.autoLink = tag.getBoolean("auto_link");
        if (tag.contains("warming_up")) this.warmingUp = tag.getBoolean("warming_up");
        if (tag.contains("warm_up_ticks")) this.warmUpTicks = tag.getInt("warm_up_ticks");
        if (tag.contains("cooling_down")) this.coolingDown = tag.getBoolean("cooling_down");
        if (tag.contains("cool_down_ticks")) this.coolDownTicks = tag.getInt("cool_down_ticks");
        if (tag.contains("manual_channel")) this.manualShortName = tag.getString("manual_channel");
        if (tag.contains("radar_band")) this.radarBand = RadarBand.fromString(tag.getString("radar_band"));
        this.lockRange = com.yourname.radaraddon.combat.CombatRangeConfig.SEARCH_MIN_EFFECTIVE;
        if (tag.contains("track_mode")) this.trackMode = TrackMode.valueOf(tag.getString("track_mode"));
        if (tag.contains("band_cd")) this.bandSwitchCooldown = tag.getInt("band_cd");
        if (tag.contains("guidance_mode")) this.guidanceMode = GuidanceMode.fromString(tag.getString("guidance_mode"));
        if (tag.contains("iff_code")) this.iffCode = IffRegistry.clamp(tag.getInt("iff_code"));
        if (tag.getBoolean("ant_bound")) {
            this.boundAnt = new BlockPos(tag.getInt("ant_x"), tag.getInt("ant_y"), tag.getInt("ant_z"));
        } else {
            this.boundAnt = null;
        }
        this.antennaExclusive = tag.getBoolean("ant_excl");
    }

    @Override
    public void onLoad() {
        super.onLoad();
        rebindIffRegistry();
    }

    private void rebindIffRegistry() {
        if (!(level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isVS2Present()) return;
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
        if (ship == null) return;
        long id = VS2ReflectionHelper.getShipId(ship);
        if (id == 0L) return;
        int adopted = IffRegistry.adopt(sl, id, iffCode, "trackingradar@ship=" + id);
        if (adopted != iffCode) {
            iffCode = adopted;
            setChanged();
        }
    }

    public void forceSync() {
        if (this.level != null && !this.level.isClientSide) {
            syncToClients((ServerLevel) this.level);
        }
    }

    private static double normalizeAngle(double angle) {
        while (angle > 180) angle -= 360;
        while (angle < -180) angle += 360;
        return angle;
    }
}