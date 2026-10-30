package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.DataLinkRegistry;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.menu.SearchRadarMenu;
import com.yourname.radaraddon.navalfc.NavalFcSlewBridge;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.radar.RadarSetEmit;
import com.yourname.radaraddon.radar.RadarSetHost;
import com.yourname.radaraddon.radar.RadarSetScan;
import com.yourname.radaraddon.radar.RadarSetState;
import com.yourname.radaraddon.radar.SensorHalt;
import com.yourname.radaraddon.radar.SensorIdlePower;
import com.yourname.radaraddon.radar.SensorTickGate;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.vs2.ShipScanResult;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SearchRadarBlockEntity extends BlockEntity implements MenuProvider, RadarSetHost {

    /** 雷达机状态（PL-008 D3a）：开关机/量程/模式/扇区/IFF/呼号/天线绑定。旧 NBT 键原样读写。 */
    private final RadarSetState set = new RadarSetState();
    private final List<ShipScanResult> scanResults = new ArrayList<>();
    private int tickCounter = 0;
    /** ANT 名录：上次发给界面观众的内容哈希 / 上次心跳 gametime。 */
    private int dirHash;
    private long dirBeatGt = -1000L;

    /** 关机后已拆辐射/停碟，避免每 tick 再清一次。 */
    private boolean idleHalted;

    // v3.5 舰载波段与模式
    private RadarBand radarBand = RadarBand.S;
    public enum RadarMode { SCAN, TWS }
    private int bandSwitchCooldown = 0;
    private static final int BAND_SWITCH_COOLDOWN = 60;
    /** 默认 TWS 半角；实际用 {@code radarSet().sectorHalf}（旧搜索雷达恒为此值，客户端画扇区仍用它）。 */
    public static final float TWS_HALF_ANGLE = RadarSetState.DEFAULT_SECTOR_HALF;

    /** Forge 区块卸载：setRemoved 也会走，但不能解绑天线。 */
    private boolean chunkUnloading;

    /** 物理天线扫过的航迹；TTL 约一圈，位置只在下次 dwell 刷新。 */
    private final Map<Long, ShipScanResult> painted = new HashMap<>();
    private final Map<Long, Integer> paintedAt = new HashMap<>();
    /** 钻进山影：残影约 2.4s 钉在最后可见点。 */
    private float lastScanHeading = Float.NaN;
    private final com.yourname.radaraddon.sensor.SensorDisplayField sensorField =
            new com.yourname.radaraddon.sensor.SensorDisplayField();
    private final com.yourname.radaraddon.sensor.RadarTrackBank sensorTracks =
            new com.yourname.radaraddon.sensor.RadarTrackBank();
    @Nullable
    private com.yourname.radaraddon.sensor.RadarFrame lastSensorFrame;
    /** Memory only. Search display and the jam clear both read this, not the registry. */
    private transient com.yourname.radaraddon.sensor.RadarJamVerdict lastJam =
            com.yourname.radaraddon.sensor.RadarJamVerdict.NONE;

    @Override
    public com.yourname.radaraddon.sensor.RadarJamVerdict getLastJam() {
        return lastJam != null ? lastJam : com.yourname.radaraddon.sensor.RadarJamVerdict.NONE;
    }

    @Override
    public void setLastJam(com.yourname.radaraddon.sensor.RadarJamVerdict jam) {
        lastJam = jam != null ? jam : com.yourname.radaraddon.sensor.RadarJamVerdict.NONE;
    }

    public SearchRadarBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.SEARCH_RADAR_ENTITY.get(), pos, state);
    }

    public int getIffCode() { return set.iffCode; }

    @Override
    public RadarSetState radarSet() { return set; }

    @Override
    public BlockPos radarSetPos() { return worldPosition; }

    @Override
    public List<ShipScanResult> radarSetResults() { return scanResults; }

    @Override
    public Map<Long, ShipScanResult> radarSetPainted() { return painted; }

    @Override
    public Map<Long, Integer> radarSetPaintedAt() { return paintedAt; }

    @Override
    public void noteScanHeading(float heading) { lastScanHeading = heading; }

    @Override
    public String effectiveCallsign() {
        String callsign = set.callsign;
        if (callsign != null && !callsign.isEmpty()) return callsign;
        return DataLinkRegistry.defaultCallsign(DataLinkRegistry.Kind.SEARCH, worldPosition);
    }

    public void setCallsign(String raw) {
        String cs = DataLinkRegistry.sanitizeCallsign(raw);
        set.callsign = cs;
        setChanged();
        if (level instanceof ServerLevel sl) {
            if (set.powered) RadarSetScan.publishLink(this, sl);
            syncStatus(sl);
        }
    }

    @Nullable
    public BlockPos getBoundAntennaPos() {
        return set.boundAnt;
    }

    public boolean isAntennaExclusive() {
        return set.antennaExclusive;
    }

    public void setAntennaBind(@Nullable BlockPos dish, boolean exclusive) {
        set.boundAnt = dish == null ? null : dish.immutable();
        set.antennaExclusive = dish != null && exclusive;
        setChanged();
    }

    public void setIffCode(int code, long shipId) {
        set.iffCode = IffRegistry.clamp(code);
        setChanged();
        if (!(level instanceof ServerLevel sl)) return;
        long sid = shipId;
        if (sid == 0L && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
            if (ship != null) sid = VS2ReflectionHelper.getShipId(ship);
        }
        if (sid != 0L) IffRegistry.setByPlayer(sl, sid, set.iffCode, "searchradar@ship=" + sid, null);
        syncStatus(sl);
        if (set.powered) performScan(sl, worldPosition);
    }

    public int peekTickCounter() { return tickCounter; }

    @Override
    public com.yourname.radaraddon.sensor.SensorDisplayField sensorField() { return sensorField; }

    @Override
    public com.yourname.radaraddon.sensor.RadarTrackBank sensorTracks() { return sensorTracks; }

    @Override
    public void setLastSensorFrame(com.yourname.radaraddon.sensor.RadarFrame frame) {
        this.lastSensorFrame = frame;
    }

    @Override
    @Nullable
    public com.yourname.radaraddon.sensor.RadarFrame lastSensorFrame() { return lastSensorFrame; }

    @Override
    public RadarBand getRadarBand() { return radarBand; }
    public RadarMode getRadarMode() { return RadarSetEmit.mode(set); }
    public float getManualScanAngle() { return set.sectorCtr; }
    @Override
    public int getBandSwitchCooldown() { return bandSwitchCooldown; }

    public void setRadarBand(RadarBand band) {
        // 波段由馈源频率覆盖，控制台按钮不再改。
    }

    private void pullFeedRf() {
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, worldPosition);
        RadarBand next = RadarBand.S;
        int dishR = CombatRangeConfig.SEARCH_MIN_EFFECTIVE;
        if (ant != null) {
            next = RadarBand.fromGHz(ant.feedGhz());
            if (ant.hasFeed()) {
                dishR = (int) Math.round(ant.detectRange());
            }
        }
        if (this.radarBand != next) {
            this.radarBand = next;
            this.bandSwitchCooldown = com.yourname.radaraddon.radar.RadarFeedOps.TUNE_COOLDOWN;
            setChanged();
        }
        int cap = Math.max(CombatRangeConfig.SEARCH_MIN_EFFECTIVE, dishR);
        if (set.searchRadius > cap) {
            set.searchRadius = cap;
            setChanged();
        }
    }

    public void setRadarMode(RadarMode mode) {
        if (getRadarMode() == mode) return;
        set.tws = mode == RadarMode.TWS;
        setChanged();
        if (level instanceof ServerLevel sl) {
            driveAntenna(sl);
            syncStatus(sl);
            sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    @Override
    public void setTws(boolean tws) {
        setRadarMode(tws ? RadarMode.TWS : RadarMode.SCAN);
    }

    @Override
    public void setSectorCenter(float deg) {
        setManualScanAngle(deg);
    }

    public void setManualScanAngle(float angle) {
        set.sectorCtr = angle;
        setChanged();
        if (level instanceof ServerLevel sl) {
            driveAntenna(sl);
            syncStatus(sl);
            sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public static void tick(Level level, BlockPos pos, BlockState state, SearchRadarBlockEntity entity) {
        if (level.isClientSide) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
        entity.pullFeedRf();
        if (level instanceof ServerLevel sl) {
            NavalFcSlewBridge.noteSearch(sl, pos);
        }
        RadarSetState s = entity.set;
        if (!s.powered && !s.warmingUp && !s.coolingDown) {
            entity.haltIfNeeded(level, pos);
            return;
        }

        if (s.coolingDown) {
            entity.haltIfNeeded(level, pos);
            if (s.stepCoolDown()) {
                entity.setChanged();
                if (level instanceof ServerLevel sl) entity.syncStatus(sl);
            }
            return;
        }

        if (s.warmingUp) {
            entity.idleHalted = false;
            if (s.stepWarmUp()) {
                entity.setChanged();
                entity.performScan(level, pos); // 开机完成立即扫描+同步
            } else {
                entity.setChanged();
                if (level.getGameTime() % 5 == 0) entity.syncStatus((ServerLevel) level);
                // 预热期也算辐射
                if (level instanceof ServerLevel sl) {
                    BlockPos rf = AntennaIndex.rfBlockOf(sl, pos);
                    if (rf != null) {
                        long sid = ScanContext.ownShipId(sl, pos);
                        com.yourname.radaraddon.guidance.RadiatingEmitterIndex.upsert(sl, pos, sid,
                                com.yourname.radaraddon.guidance.RadiatingEmitterKind.SEARCH, true, rf);
                    } else {
                        com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(sl, pos);
                    }
                }
            }
            return;
        }

        entity.idleHalted = false;
        if (entity.bandSwitchCooldown > 0) {
            entity.bandSwitchCooldown--;
            entity.setChanged();
        }
        if (level instanceof ServerLevel sl
                && SensorIdlePower.tickIdle(sl, pos, entity, SensorIdlePower.isGuiOrWatch(sl, pos))) {
            return;
        }
        if (!SensorTickGate.shouldRun(level, pos)) {
            entity.driveAntenna(level);
            return;
        }
        if (level instanceof ServerLevel sl) {
            BlockPos rf = AntennaIndex.rfBlockOf(sl, pos);
            if (rf == null) {
                com.yourname.radaraddon.guidance.RadiatingEmitterIndex.remove(sl, pos);
            } else {
                long sid = ScanContext.ownShipId(sl, pos);
                com.yourname.radaraddon.guidance.RadiatingEmitterIndex.upsert(sl, pos, sid,
                        com.yourname.radaraddon.guidance.RadiatingEmitterKind.SEARCH, true, rf);
            }
        }
        // 造船后晚到位：周期性把 BE 上的 IFF 写回注册表
        if (entity.tickCounter % 80 == 0) {
            entity.rebindIffRegistry();
        }
        entity.tickCounter++;
        entity.driveAntenna(level);
        boolean dish = entity.hasWorkingDish(level, pos);
        if (!dish) {
            if (level instanceof ServerLevel sl) {
                entity.scanResults.clear();
                entity.painted.clear();
                entity.paintedAt.clear();
                DataLinkRegistry.unregister(sl, entity.worldPosition);
                if (entity.tickCounter % 10 == 0) entity.syncStatus(sl);
            }
            return;
        }
        int interval = entity.scanInterval(level, pos);
        if (entity.tickCounter % interval == 0) {
            entity.performScan(level, pos);
        } else if (entity.tickCounter % 5 == 0 && level instanceof ServerLevel sl) {
            entity.syncStatus(sl);
        }
    }

    private void performScan(Level level, BlockPos pos) {
        RadarSetScan.scan(this, level);
    }

    private void syncStatus(ServerLevel level) {
        ScanContext ctx = ScanContext.forSearch(this, level, worldPosition);
        boolean jammed = com.yourname.radaraddon.sensor.RadarJamRules.suppressed(getLastJam());
        RadarSetScan.refreshIffFriends(this, level, ctx);
        RadarSetScan.publishLink(this, level);
        // 保留当前回波，并推给墙屏观察者（旧实现清空列表且不通知 watcher → TWS 角变了画面不动）
        RadarSetScan.emit(this, level, new ArrayList<>(scanResults), jammed, ctx);
        com.yourname.radaraddon.display.SensorFeedWatchRegistry.forEachWatcher(level, worldPosition, this::syncToPlayer);
        // 名录只发给开着本台界面的人：内容变了才发，40 tick 心跳一次（旧版每 5 tick 全量广播）
        long gt = level.getGameTime();
        boolean beat = gt - dirBeatGt >= 40L;
        if (beat) dirBeatGt = gt;
        dirHash = com.yourname.radaraddon.radar.AntennaBindOps.syncDirectoryToViewers(level, worldPosition,
                com.yourname.radaraddon.radar.AntennaBindOps.Kind.SEARCH, dirHash, beat);
    }

    /** 船坞方块包发不出去，客户端靠画面包记住模式，自己转碟。 */
    public void clientMirror(RadarMode mode, float scanAngle, boolean on, boolean warming, boolean cooling) {
        if (level == null || !level.isClientSide) return;
        if (mode != null) set.tws = mode == RadarMode.TWS;
        set.sectorCtr = scanAngle;
        set.powered = on;
        set.warmingUp = warming;
        set.coolingDown = cooling;
    }

    public void clientDrive() {
        if (level == null || !level.isClientSide) return;
        if (!set.active()) return;
        driveAntenna(level);
    }

    public void driveAntenna(Level level) {
        RadarSetScan.drive(level, worldPosition, set);
    }

    public int dishMaxRange() {
        if (level == null) return CombatRangeConfig.SEARCH_MIN_EFFECTIVE;
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, worldPosition);
        if (ant == null || !ant.hasFeed()) return CombatRangeConfig.SEARCH_MIN_EFFECTIVE;
        return (int) Math.round(ant.detectRange());
    }

    private int scanInterval(Level level, BlockPos pos) {
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, pos);
        if (ant == null) return 10;
        float rate = Math.abs(ant.headingRateDegPerTick());
        int base;
        if (rate > 20f) base = 2;
        else if (rate > 8f) base = 4;
        else if (rate > 2f) base = 8;
        else base = 10;
        float half = ant.searchHalfDeg(radarBand);
        int scaled = Math.round(base * (60f / Math.max(8f, half)));
        return Mth.clamp(scaled, 2, 12);
    }

    private boolean hasWorkingDish(Level level, BlockPos pos) {
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, pos);
        return ant != null && ant.hasFeed();
    }

    public int getSearchRadius() { return set.searchRadius; }

    @Override
    public void setSearchRadius(int radius) {
        set.searchRadius = Mth.clamp(radius, CombatRangeConfig.SEARCH_MIN_EFFECTIVE, dishMaxRange());
        setChanged();
        if (level != null && !level.isClientSide && set.powered) {
            performScan(level, worldPosition);
        }
    }

    @Override
    public float peekLastScanHeading() {
        return lastScanHeading;
    }

    @Override
    public void setPowered(boolean targetPowered) {
        if (targetPowered) {
            if (!set.powerOn()) return;
            this.idleHalted = false;
            setChanged();
            if (level != null && !level.isClientSide) syncStatus((ServerLevel) level);
        } else {
            set.powerOff();
            haltIfNeeded(level, worldPosition);
            setChanged();
            if (level != null && !level.isClientSide) syncStatus((ServerLevel) level);
        }
    }

    private void haltIfNeeded(Level level, BlockPos pos) {
        if (idleHalted) return;
        idleHalted = true;
        scanResults.clear();
        painted.clear();
        paintedAt.clear();
        sensorField.clear();
        sensorTracks.clear();
        lastSensorFrame = null;
        SensorHalt.haltRadar(level, pos);
    }

    public boolean isPowered() { return set.powered; }
    public boolean isWarmingUp() { return set.warmingUp; }
    public boolean isCoolingDown() { return set.coolingDown; }
    public List<ShipScanResult> getScanResults() { return new ArrayList<>(scanResults); }

    public int paintAgeTicks(long shipId) {
        Integer at = paintedAt.get(shipId);
        if (at == null) return 0;
        return Math.max(0, tickCounter - at);
    }

    public void forceSync() {
        if (this.level == null || this.level.isClientSide) return;
        if (set.active()) {
            performScan(this.level, this.worldPosition);
        } else {
            syncStatus((ServerLevel) this.level);
        }
    }

    /** 把当前缓存扫描结果推给指定玩家（不重扫），供墙屏/远程 GUI 拉取。 */
    @Override
    public void syncToPlayer(net.minecraft.server.level.ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return;
        ScanContext ctx = ScanContext.forSearch(this, sl, worldPosition);
        RadarSetScan.emitTo(this, player, ctx);
        com.yourname.radaraddon.network.RadarAddonNetwork.sendToClient(player,
                com.yourname.radaraddon.radar.AntennaBindOps.buildDirectory(sl, worldPosition,
                        com.yourname.radaraddon.radar.AntennaBindOps.Kind.SEARCH, set.boundAnt, set.antennaExclusive));
        com.yourname.radaraddon.network.RadarAddonNetwork.sendToClient(player,
                new com.yourname.radaraddon.network.SearchHandoffSyncPacket(
                worldPosition, com.yourname.radaraddon.navalfc.NavalFcSlewBridge.handoffDests(sl, worldPosition)));
    }

    @Override
    public void onChunkUnloaded() {
        this.chunkUnloading = true;
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        if (this.level instanceof ServerLevel sl) {
            DataLinkRegistry.unregister(sl, worldPosition);
            if (!chunkUnloading && set.boundAnt != null) {
                AntennaIndex.releaseConsole(sl, set.boundAnt, worldPosition);
            }
        }
        super.setRemoved();
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public Component getDisplayName() { return Component.literal("舰载搜索雷达"); }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new SearchRadarMenu(containerId, playerInventory, this.worldPosition);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        set.saveLegacy(tag, radarBand.name(), bandSwitchCooldown);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("radar_band")) this.radarBand = RadarBand.fromString(tag.getString("radar_band"));
        set.loadLegacy(tag, IffRegistry::clamp, DataLinkRegistry::sanitizeCallsign);
        if (tag.contains("band_cd")) this.bandSwitchCooldown = tag.getInt("band_cd");
    }

    @Override
    public void onLoad() {
        super.onLoad();
        rebindIffRegistry();
    }

    /** 读档后内存注册表为空，必须按 BE 码重新写入，否则同码也不判友。 */
    private void rebindIffRegistry() {
        if (!(level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isVS2Present()) return;
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
        if (ship == null) return;
        long id = VS2ReflectionHelper.getShipId(ship);
        if (id == 0L) return;
        int adopted = IffRegistry.adopt(sl, id, set.iffCode, "searchradar@ship=" + id);
        if (adopted != set.iffCode) {
            set.iffCode = adopted;
            setChanged();
        }
    }

    private static double normalizeAngle(double angle) {
        while (angle > 180.0) angle -= 360.0;
        while (angle < -180.0) angle += 360.0;
        return angle;
    }
}