package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.DataLinkRegistry;
import com.yourname.radaraddon.DeceptionRegistry;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.ScanExposureRegistry;
import com.yourname.radaraddon.VirtualTargetRegistry;
import com.yourname.radaraddon.menu.SearchRadarMenu;
import com.yourname.radaraddon.navalfc.NavalFcSlewBridge;
import com.yourname.radaraddon.network.ScanDataPacket;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.radar.SensorHalt;
import com.yourname.radaraddon.radar.SensorIdlePower;
import com.yourname.radaraddon.radar.SensorTickGate;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.vs2.ShipScanResult;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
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
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public class SearchRadarBlockEntity extends BlockEntity implements MenuProvider {

    private int searchRadius = 100;
    private final List<ShipScanResult> scanResults = new ArrayList<>();
    private int tickCounter = 0;
    /** ANT 名录：上次发给界面观众的内容哈希 / 上次心跳 gametime。 */
    private int dirHash;
    private long dirBeatGt = -1000L;
    private boolean powered = true;

    // 预热 / 冷却
    private boolean warmingUp = false;
    private int warmUpTicks = 0;
    private boolean coolingDown = false;
    private int coolDownTicks = 0;
    private static final int WARM_UP_TOTAL = 60;
    private static final int COOL_DOWN_TOTAL = 100;
    /** 关机后已拆辐射/停碟，避免每 tick 再清一次。 */
    private boolean idleHalted;

    // v3.5 舰载波段与模式
    private RadarBand radarBand = RadarBand.S;
    public enum RadarMode { SCAN, TWS }
    private RadarMode radarMode = RadarMode.SCAN;
    private float manualScanAngle = 0.0f;
    private int bandSwitchCooldown = 0;
    private static final int BAND_SWITCH_COOLDOWN = 60;
    public static final float TWS_HALF_ANGLE = 75.0f;

    /** 本舰 IFF 数字码 0=未绑定；与他舰同码视为友军 */
    private int iffCode = 0;
    /** 数据链呼号，空则用坐标默认号 */
    private String callsign = "";
    @Nullable
    private BlockPos boundAnt;
    /** Forge 区块卸载：setRemoved 也会走，但不能解绑天线。 */
    private boolean chunkUnloading;
    private boolean antennaExclusive;

    /** 物理天线扫过的航迹；TTL 约一圈，位置只在下次 dwell 刷新。 */
    private final Map<Long, ShipScanResult> painted = new HashMap<>();
    private final Map<Long, Integer> paintedAt = new HashMap<>();
    /** 钻进山影：残影约 2.4s 钉在最后可见点。 */
    private static final int TERRAIN_COAST_TTL = 48;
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

    public com.yourname.radaraddon.sensor.RadarJamVerdict getLastJam() {
        return lastJam != null ? lastJam : com.yourname.radaraddon.sensor.RadarJamVerdict.NONE;
    }

    public void setLastJam(com.yourname.radaraddon.sensor.RadarJamVerdict jam) {
        lastJam = jam != null ? jam : com.yourname.radaraddon.sensor.RadarJamVerdict.NONE;
    }

    public SearchRadarBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.SEARCH_RADAR_ENTITY.get(), pos, state);
    }

    public int getIffCode() { return iffCode; }

    public String effectiveCallsign() {
        if (callsign != null && !callsign.isEmpty()) return callsign;
        return DataLinkRegistry.defaultCallsign(DataLinkRegistry.Kind.SEARCH, worldPosition);
    }

    public void setCallsign(String raw) {
        String cs = DataLinkRegistry.sanitizeCallsign(raw);
        this.callsign = cs;
        setChanged();
        if (level instanceof ServerLevel sl) {
            if (powered) publishLink(sl);
            syncStatus(sl);
        }
    }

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

    private void publishLink(ServerLevel sl) {
        if (!powered || warmingUp || coolingDown || AntennaIndex.findForConsole(sl, worldPosition) == null) {
            DataLinkRegistry.unregister(sl, worldPosition);
            return;
        }
        long sid = ScanContext.ownShipId(sl, worldPosition);
        java.util.List<Long> ids = scanResults.stream().map(s -> s.shipId).collect(Collectors.toList());
        DataLinkRegistry.register(sl, worldPosition, ids, java.util.Set.of(),
                DataLinkRegistry.Kind.SEARCH, sid, effectiveCallsign(), iffCode);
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
        if (sid != 0L) IffRegistry.setByPlayer(sl, sid, this.iffCode, "searchradar@ship=" + sid, null);
        syncStatus(sl);
        if (powered) performScan(sl, worldPosition);
    }

    public int peekTickCounter() { return tickCounter; }

    public com.yourname.radaraddon.sensor.SensorDisplayField sensorField() { return sensorField; }

    public com.yourname.radaraddon.sensor.RadarTrackBank sensorTracks() { return sensorTracks; }

    public void setLastSensorFrame(com.yourname.radaraddon.sensor.RadarFrame frame) {
        this.lastSensorFrame = frame;
    }

    @Nullable
    public com.yourname.radaraddon.sensor.RadarFrame lastSensorFrame() { return lastSensorFrame; }

    public void replaceScanResults(List<ShipScanResult> hits) {
        scanResults.clear();
        if (hits != null) scanResults.addAll(hits);
    }

    public RadarBand getRadarBand() { return radarBand; }
    public RadarMode getRadarMode() { return radarMode; }
    public float getManualScanAngle() { return manualScanAngle; }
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
        if (this.searchRadius > cap) {
            this.searchRadius = cap;
            setChanged();
        }
    }

    public void setRadarMode(RadarMode mode) {
        if (this.radarMode == mode) return;
        this.radarMode = mode;
        setChanged();
        if (level instanceof ServerLevel sl) {
            driveAntenna(sl);
            syncStatus(sl);
            sl.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public void setManualScanAngle(float angle) {
        this.manualScanAngle = angle;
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
        if (!entity.powered && !entity.warmingUp && !entity.coolingDown) {
            entity.haltIfNeeded(level, pos);
            return;
        }

        if (entity.coolingDown) {
            entity.haltIfNeeded(level, pos);
            entity.coolDownTicks--;
            if (entity.coolDownTicks <= 0) {
                entity.coolingDown = false;
                entity.coolDownTicks = 0;
                entity.setChanged();
                if (level instanceof ServerLevel sl) entity.syncStatus(sl);
            }
            return;
        }

        if (entity.warmingUp) {
            entity.idleHalted = false;
            entity.warmUpTicks--;
            if (entity.warmUpTicks <= 0) {
                entity.warmingUp = false;
                entity.powered = true;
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
        if (!powered || warmingUp || coolingDown) return;
        if (!(level instanceof ServerLevel sl)) return;
        ScanContext ctx = ScanContext.forSearch(this, sl, pos);
        lastScanHeading = (float) ctx.headingDeg;
        Vec3 radarPos = ctx.origin;

        if (!ctx.dishBound) {
            scanResults.clear();
            painted.clear();
            paintedAt.clear();
            lastSensorFrame = null;
            sensorField.clear();
            lastJam = com.yourname.radaraddon.sensor.RadarJamVerdict.NONE;
            DataLinkRegistry.unregister(sl, worldPosition);
            emitScan(level, pos, radarPos, new ArrayList<>(), false, ctx);
            setChanged();
            return;
        }

        // 搜索雷达潜太深：失效（有效海平面，避免超平坦 getSeaLevel=63 误判）
        if (ctx.searchFlooded()) {
            scanResults.clear();
            painted.clear();
            paintedAt.clear();
            lastJam = com.yourname.radaraddon.sensor.RadarJamVerdict.NONE;
            DataLinkRegistry.unregister(sl, worldPosition);
            emitScan(level, pos, radarPos, new ArrayList<>(), false, ctx);
            setChanged();
            return;
        }

        long myShipId = ctx.ownShipId;
        com.yourname.radaraddon.sensor.RadarQuery jamQuery =
                com.yourname.radaraddon.radar.SensorScanOps.queryFrom(
                        ctx, sl, com.yourname.radaraddon.sensor.RadarQueryMode.RWS);
        lastJam = com.yourname.radaraddon.radar.SensorScanOps.jamVerdict(sl, jamQuery);
        if (com.yourname.radaraddon.sensor.RadarJamRules.suppressed(lastJam)) {
            scanResults.removeIf(s -> s == null || !s.iffFriend);
            painted.entrySet().removeIf(e -> e.getValue() == null || !e.getValue().iffFriend);
            paintedAt.keySet().removeIf(id -> !painted.containsKey(id));
            lastSensorFrame = null;
            sensorField.clear();
            refreshIffFriends(sl, ctx);
            emitScan(level, pos, radarPos, new ArrayList<>(scanResults), true, ctx);
            setChanged();
            return;
        }

        scanResults.clear();

        // 口径表决定距离，searchRadius 只做显示上限
        double effectiveRadius = ctx.maxRange;

        boolean usedCore = false;
        if (com.yourname.radaraddon.sensor.SensorCore.enabled()) {
            try {
                usedCore = com.yourname.radaraddon.radar.SensorScanOps.fillSearch(this, sl, pos, ctx);
            } catch (Throwable t) {
                RadarAddonMod.LOGGER.warn("[sensor] search core failed, legacy scan", t);
            }
        }

        if (!usedCore) {
            lastSensorFrame = null;
            if (VS2ReflectionHelper.isVS2Present()) {
                // 统一 VsShipCache，不再每雷达二次 getAllShips 反射
                List<ShipScanResult> all = VsShipCache.scanCached(sl, radarPos, effectiveRadius);

                for (ShipScanResult ship : all) {
                    if (ship.shipId == myShipId) continue;
                    if (ship.distance < com.yourname.radaraddon.combat.CombatRangeConfig.SEARCH_MIN_EFFECTIVE) continue;
                    if (!ctx.targetVisible(ship.center)) continue;
                    if (isIffFriend(sl, myShipId, ship.shipId)) continue;
                    if (!ctx.inSector(ship.center)) continue;
                    if (!ctx.rfDetect(ship.center)) continue;
                    scanResults.add(ship.withIff(false));
                }
            }

            for (ShipScanResult ship : scanResults) {
                ScanExposureRegistry.register(sl, ship.shipId, worldPosition);
            }

            // 幽灵舰载机：判为小型目标；同舰己方编队过滤
            for (var g : com.yourname.radaraddon.carrier.GhostAircraftRegistry.inRange(sl, radarPos, effectiveRadius)) {
                if (myShipId != 0 && g.hostShipId() == myShipId) continue;
                if (isIffFriend(sl, myShipId, g.hostShipId())) continue;
                if (!ctx.targetVisible(g.pos())) continue;
                if (!ctx.inSector(g.pos())) continue;
                if (!ctx.rfDetect(g.pos())) continue;
                double dist = radarPos.distanceTo(g.pos());
                scanResults.add(new ShipScanResult(
                        g.id(), g.pos(), g.vel(),
                        g.dx(), g.dy(), g.dz(),
                        g.volume(), g.maxDim(), dist, "小型目标"));
            }
        }

        if (!usedCore) {
        List<ShipScanResult> decoys = new ArrayList<>();
        final Vec3 finalRadarPos = radarPos;
        for (ShipScanResult ship : new ArrayList<>(scanResults)) {
            List<Long> ids = DeceptionRegistry.getDecoyIds(sl, ship.shipId);
            for (Long vid : ids) {
                VirtualTargetRegistry.get(sl, vid).ifPresent(vt -> {
                    if (!ctx.rfDetect(vt.worldPos())) return;
                    double dist = finalRadarPos.distanceTo(vt.worldPos());
                    decoys.add(new ShipScanResult(vid, vt.worldPos(), vt.vel() != null ? vt.vel() : Vec3.ZERO,
                            12, 12, 12, 5000, 12, dist, "中型目标"));
                });
            }
        }
        scanResults.addAll(decoys);
        for (com.yourname.radaraddon.ew.EwShipState st : com.yourname.radaraddon.ew.EwPodIndex.all(sl)) {
            if (st == null || !st.spoofLive || st.shipId == myShipId) continue;
            if (isIffFriend(sl, myShipId, st.shipId)) continue;
            for (Long vid : DeceptionRegistry.getDecoyIds(sl, st.shipId)) {
                if (vid == null) continue;
                boolean have = false;
                for (ShipScanResult s : scanResults) {
                    if (s.shipId == vid) { have = true; break; }
                }
                if (have) continue;
                VirtualTargetRegistry.get(sl, vid).ifPresent(vt -> {
                    if (!ctx.rfDetect(vt.worldPos())) return;
                    if (!ctx.inSector(vt.worldPos())) return;
                    double dist = radarPos.distanceTo(vt.worldPos());
                    if (dist > effectiveRadius) return;
                    scanResults.add(new ShipScanResult(vid, vt.worldPos(),
                            vt.vel() != null ? vt.vel() : Vec3.ZERO,
                            10, 8, 10, 3200, 10, dist, "小型目标"));
                });
            }
        }

        mergePainted(ctx);
        }

        keepByWave(sl);
        refreshIffFriends(sl, ctx);

        publishLink(sl);

        setChanged();
        emitScan(level, pos, radarPos, scanResults,
                com.yourname.radaraddon.sensor.RadarJamRules.suppressed(lastJam), ctx);
        com.yourname.radaraddon.display.SensorFeedWatchRegistry.forEachWatcher(sl, worldPosition, this::syncToPlayer);
    }

    /** 发波差的时候，这一圈有机会刷不到，航迹靠余晖撑。对准锅张角时不丢。 */
    private void keepByWave(ServerLevel sl) {
        if (sl == null || scanResults.isEmpty()) return;
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(sl, worldPosition);
        float tx = ant != null && ant.hasFeed() ? ant.illuminEta() : 1f;
        float mul = com.yourname.radaraddon.radar.RadarWaveQuality.echoMul(tx);
        if (mul >= 0.80f) return;
        float drop = (1f - mul) * 0.22f;
        scanResults.removeIf(s -> s != null && !s.iffFriend && sl.random.nextFloat() < drop);
    }

    private void mergePainted(ScanContext ctx) {
        int now = tickCounter;
        java.util.HashSet<Long> fresh = new java.util.HashSet<>();
        for (ShipScanResult s : scanResults) {
            painted.put(s.shipId, s);
            paintedAt.put(s.shipId, now);
            fresh.add(s.shipId);
        }
        ServerLevel sl = ctx.level;
        Vec3 origin = ctx.origin;
        double range = ctx.maxRange;
        long gt = sl != null ? sl.getGameTime() : 0L;
        for (Long id : new java.util.ArrayList<>(painted.keySet())) {
            ShipScanResult old = painted.get(id);
            if (old == null) continue;
            if (old.iffFriend) continue;
            int age = now - paintedAt.getOrDefault(id, now);
            if (age > paintTtl(ctx)) {
                painted.remove(id);
                paintedAt.remove(id);
                continue;
            }
            if (fresh.contains(id)) continue;
            ShipScanResult coasted = coastContact(sl, origin, range, gt, old, age, getRadarBand());
            if (coasted == null) {
                painted.remove(id);
                paintedAt.remove(id);
            } else {
                painted.put(id, coasted);
            }
        }
        painted.keySet().removeIf(id -> !paintedAt.containsKey(id));
        scanResults.clear();
        scanResults.addAll(painted.values());
    }

    @Nullable
    private static ShipScanResult coastContact(ServerLevel sl, Vec3 origin, double range, long gameTime,
                                               ShipScanResult old, int age,
                                               com.yourname.radaraddon.RadarBand band) {
        if (old == null || origin == null) return null;
        Vec3 vel = old.velocity != null ? old.velocity : Vec3.ZERO;
        Vec3 pos = old.center.add(vel.scale(age / 20.0));
        double dx = old.dx, dy = old.dy, dz = old.dz;
        double dist = origin.distanceTo(pos);
        if (dist > range) return null;
        if (sl != null && !com.yourname.radaraddon.RadarSeaMask.isVisible(sl, pos)) return null;
        if (sl != null && !com.yourname.radaraddon.radar.SensorRf.detect(sl, origin, pos,
                com.yourname.radaraddon.radar.SensorRf.lambdaOf(band))) {
            if (age > TERRAIN_COAST_TTL) return null;
            dist = origin.distanceTo(old.center);
            if (dist > range) return null;
            return new ShipScanResult(old.shipId, old.center, Vec3.ZERO, old.dx, old.dy, old.dz,
                    old.volume, old.maxDim, dist, old.targetType, old.iffFriend);
        }
        return new ShipScanResult(old.shipId, pos, vel, dx, dy, dz, old.volume, old.maxDim, dist,
                old.targetType, old.iffFriend);
    }

    /** Hold a plot for about one antenna revolution (CHL / WT phosphor + plot table). */
    private int paintTtl(ScanContext ctx) {
        float rate = com.yourname.radaraddon.radar.RadarAntennaMotion.SPIN_DEG_PER_TICK;
        if (ctx != null && ctx.level != null && ctx.radarBlock != null) {
            RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(ctx.level, ctx.radarBlock);
            if (ant != null) rate = Math.abs(ant.headingRateDegPerTick());
        }
        int rev = (int) Math.ceil(360.0f / Math.max(0.6f, rate));
        return Mth.clamp(rev + 12, 48, 240);
    }

    /** 本舰 IFF 码（BE 优先，避免注册表晚一拍）。 */
    private int ownIff(ServerLevel sl, long myShipId) {
        if (iffCode != 0) return iffCode;
        return IffRegistry.get(sl, myShipId);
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

    /** IFF 同码或 TAOV 雇佣友军：全向、不掷 RCS、持续上图。 */
    private void refreshIffFriends(ServerLevel sl, ScanContext ctx) {
        if (!powered || !ctx.dishBound || ctx.searchFlooded()) {
            stripIffFriends();
            return;
        }
        Set<Long> live = new HashSet<>();
        Vec3 origin = ctx.origin;
        double range = ctx.maxRange;
        long myId = ctx.ownShipId;
        int min = com.yourname.radaraddon.combat.CombatRangeConfig.SEARCH_MIN_EFFECTIVE;
        if (VS2ReflectionHelper.isVS2Present()) {
            for (ShipScanResult ship : VsShipCache.scanCached(sl, origin, range)) {
                if (ship.shipId == myId) continue;
                if (ship.distance < min) continue;
                if (!isIffFriend(sl, myId, ship.shipId)) continue;
                if (!ctx.targetVisible(ship.center)) continue;
                live.add(ship.shipId);
                replaceContact(ship.withIff(true));
            }
        }
        for (var g : com.yourname.radaraddon.carrier.GhostAircraftRegistry.inRange(sl, origin, range)) {
            if (myId != 0 && g.hostShipId() == myId) continue;
            if (!isIffFriend(sl, myId, g.hostShipId())) continue;
            if (!ctx.targetVisible(g.pos())) continue;
            live.add(g.id());
            double dist = origin.distanceTo(g.pos());
            replaceContact(new ShipScanResult(
                    g.id(), g.pos(), g.vel(),
                    g.dx(), g.dy(), g.dz(),
                    g.volume(), g.maxDim(), dist, "小型目标", true));
        }
        scanResults.removeIf(s -> s.iffFriend && !live.contains(s.shipId));
        painted.entrySet().removeIf(e -> e.getValue() != null && e.getValue().iffFriend && !live.contains(e.getKey()));
        paintedAt.keySet().removeIf(id -> !painted.containsKey(id));
    }

    private void stripIffFriends() {
        scanResults.removeIf(s -> s.iffFriend);
        painted.entrySet().removeIf(e -> e.getValue() != null && e.getValue().iffFriend);
        paintedAt.keySet().removeIf(id -> !painted.containsKey(id));
    }

    private void replaceContact(ShipScanResult s) {
        scanResults.removeIf(x -> x.shipId == s.shipId);
        scanResults.add(s);
        painted.put(s.shipId, s);
        paintedAt.put(s.shipId, tickCounter);
    }

    private void syncStatus(ServerLevel level) {
        ScanContext ctx = ScanContext.forSearch(this, level, worldPosition);
        Vec3 radarPos = ctx.origin;
        long myShipId = ctx.ownShipId;
        boolean jammed = com.yourname.radaraddon.sensor.RadarJamRules.suppressed(getLastJam());
        refreshIffFriends(level, ctx);
        publishLink(level);
        // 保留当前回波，并推给墙屏观察者（旧实现清空列表且不通知 watcher → TWS 角变了画面不动）
        emitScan(level, worldPosition, radarPos, new ArrayList<>(scanResults), jammed, ctx);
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
        if (mode != null) this.radarMode = mode;
        this.manualScanAngle = scanAngle;
        this.powered = on;
        this.warmingUp = warming;
        this.coolingDown = cooling;
    }

    public void clientDrive() {
        if (level == null || !level.isClientSide) return;
        if (!powered || warmingUp || coolingDown) return;
        driveAntenna(level);
    }

    public void driveAntenna(Level level) {
        if (level == null || !powered || warmingUp || coolingDown) return;
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(level, worldPosition);
        if (ant == null) return;
        if (ant.isOwner(worldPosition)) {
            // 搜索独占：锁定火控也不能抢这面碟
        } else if (TrackingRadarBlockEntity.isLockedUsingDish(level, ant.getBlockPos())) {
            return;
        } else if (ant.driveMode() == RadarAntennaBlockEntity.Drive.STARE) {
            // 火控已脱锁但船坞姿态包没到：客户端碟还钉在盯视上，不交还 TWS 永远转不起来
            ant.endStare();
        }
        if (radarMode == RadarMode.TWS) {
            ant.commandSector(RadarAntennaBlockEntity.PRI_SEARCH_TWS,
                    ant.headingFromWorldAzimuth(manualScanAngle), TWS_HALF_ANGLE, worldPosition);
        } else {
            ant.commandSpin(RadarAntennaBlockEntity.PRI_SEARCH_SCAN, worldPosition);
        }
    }

    private float packetSweepHeading(ScanContext ctx) {
        if (radarMode == RadarMode.TWS) return manualScanAngle;
        return ctx.headingForPacket();
    }

    private int packetRadius(ScanContext ctx) {
        return Mth.clamp((int) Math.round(Math.min(searchRadius, ctx.maxRange)),
                CombatRangeConfig.SEARCH_MIN_EFFECTIVE, CombatRangeConfig.SEARCH_MAX);
    }

    private void emitScan(Level level, BlockPos pos, Vec3 radarPos, List<ShipScanResult> results,
                          boolean jammed, ScanContext ctx) {
        ScanDataPacket.syncToClients(level, pos, radarPos, results, packetRadius(ctx), jammed,
                powered, warmingUp, warmUpTicks, coolingDown, coolDownTicks, effectiveCallsign(),
                radarBand, radarMode, packetSweepHeading(ctx), bandSwitchCooldown, iffCode,
                ctx.feedOk, ctx.aperture, ctx.physicalHalfDeg, lastSensorFrame,
                ctx.freqGhz, ctx.feedHpbw, ctx.apW, ctx.apH);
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

    public int getSearchRadius() { return searchRadius; }

    public void setSearchRadius(int radius) {
        this.searchRadius = Mth.clamp(radius, CombatRangeConfig.SEARCH_MIN_EFFECTIVE, dishMaxRange());
        setChanged();
        if (level != null && !level.isClientSide && powered) {
            performScan(level, worldPosition);
        }
    }

    public float peekLastScanHeading() {
        return lastScanHeading;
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
            if (level != null && !level.isClientSide) syncStatus((ServerLevel) level);
        } else {
            boolean wasOn = this.powered || this.warmingUp;
            this.powered = false;
            this.warmingUp = false;
            if (wasOn) {
                this.coolingDown = true;
                this.coolDownTicks = COOL_DOWN_TOTAL;
            }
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

    public boolean isPowered() { return powered; }
    public boolean isWarmingUp() { return warmingUp; }
    public boolean isCoolingDown() { return coolingDown; }
    public List<ShipScanResult> getScanResults() { return new ArrayList<>(scanResults); }

    public int paintAgeTicks(long shipId) {
        Integer at = paintedAt.get(shipId);
        if (at == null) return 0;
        return Math.max(0, tickCounter - at);
    }

    public void forceSync() {
        if (this.level == null || this.level.isClientSide) return;
        if (powered && !warmingUp && !coolingDown) {
            performScan(this.level, this.worldPosition);
        } else {
            syncStatus((ServerLevel) this.level);
        }
    }

    /** 把当前缓存扫描结果推给指定玩家（不重扫），供墙屏/远程 GUI 拉取。 */
    public void syncToPlayer(net.minecraft.server.level.ServerPlayer player) {
        if (!(level instanceof ServerLevel sl)) return;
        ScanContext ctx = ScanContext.forSearch(this, sl, worldPosition);
        Vec3 radarPos = ctx.origin;
        long myShipId = ctx.ownShipId;
        boolean jammed = com.yourname.radaraddon.sensor.RadarJamRules.suppressed(getLastJam());
        ScanDataPacket.syncToPlayer(player, worldPosition, radarPos, new ArrayList<>(scanResults), packetRadius(ctx), jammed,
                powered, warmingUp, warmUpTicks, coolingDown, coolDownTicks, effectiveCallsign(),
                radarBand, radarMode, packetSweepHeading(ctx), bandSwitchCooldown, iffCode,
                ctx.feedOk, ctx.aperture, ctx.physicalHalfDeg, lastSensorFrame,
                ctx.freqGhz, ctx.feedHpbw, ctx.apW, ctx.apH);
        com.yourname.radaraddon.network.RadarAddonNetwork.sendToClient(player,
                com.yourname.radaraddon.radar.AntennaBindOps.buildDirectory(sl, worldPosition,
                        com.yourname.radaraddon.radar.AntennaBindOps.Kind.SEARCH, boundAnt, antennaExclusive));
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
            if (!chunkUnloading && boundAnt != null) {
                AntennaIndex.releaseConsole(sl, boundAnt, worldPosition);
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
        tag.putInt("radius", searchRadius);
        tag.putBoolean("powered", powered);
        tag.putBoolean("warming_up", warmingUp);
        tag.putInt("warm_up_ticks", warmUpTicks);
        tag.putBoolean("cooling_down", coolingDown);
        tag.putInt("cool_down_ticks", coolDownTicks);
        tag.putString("radar_band", radarBand.name());
        tag.putString("radar_mode", radarMode.name());
        tag.putFloat("manual_scan_angle", manualScanAngle);
        tag.putInt("band_cd", bandSwitchCooldown);
        tag.putInt("iff_code", iffCode);
        tag.putString("dl_callsign", callsign == null ? "" : callsign);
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
        if (tag.contains("radius")) this.searchRadius = tag.getInt("radius");
        if (tag.contains("powered")) this.powered = tag.getBoolean("powered");
        if (tag.contains("warming_up")) this.warmingUp = tag.getBoolean("warming_up");
        if (tag.contains("warm_up_ticks")) this.warmUpTicks = tag.getInt("warm_up_ticks");
        if (tag.contains("cooling_down")) this.coolingDown = tag.getBoolean("cooling_down");
        if (tag.contains("cool_down_ticks")) this.coolDownTicks = tag.getInt("cool_down_ticks");
        if (tag.contains("radar_band")) this.radarBand = RadarBand.fromString(tag.getString("radar_band"));
        if (tag.contains("radar_mode")) this.radarMode = RadarMode.valueOf(tag.getString("radar_mode"));
        if (tag.contains("manual_scan_angle")) this.manualScanAngle = tag.getFloat("manual_scan_angle");
        if (tag.contains("band_cd")) this.bandSwitchCooldown = tag.getInt("band_cd");
        if (tag.contains("iff_code")) this.iffCode = IffRegistry.clamp(tag.getInt("iff_code"));
        if (tag.contains("dl_callsign")) this.callsign = DataLinkRegistry.sanitizeCallsign(tag.getString("dl_callsign"));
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

    /** 读档后内存注册表为空，必须按 BE 码重新写入，否则同码也不判友。 */
    private void rebindIffRegistry() {
        if (!(level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isVS2Present()) return;
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, worldPosition);
        if (ship == null) return;
        long id = VS2ReflectionHelper.getShipId(ship);
        if (id == 0L) return;
        int adopted = IffRegistry.adopt(sl, id, iffCode, "searchradar@ship=" + id);
        if (adopted != this.iffCode) {
            this.iffCode = adopted;
            setChanged();
        }
    }

    private static double normalizeAngle(double angle) {
        while (angle > 180.0) angle -= 360.0;
        while (angle < -180.0) angle += 360.0;
        return angle;
    }
}