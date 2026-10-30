package com.yourname.radaraddon.console;

import com.yourname.radaraddon.DataLinkRegistry;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.display.SensorFeedWatchRegistry;
import com.yourname.radaraddon.guidance.RadiatingEmitterIndex;
import com.yourname.radaraddon.guidance.RadiatingEmitterKind;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.radar.RadarFeedOps;
import com.yourname.radaraddon.radar.RadarSetDriver;
import com.yourname.radaraddon.radar.RadarSetEmit;
import com.yourname.radaraddon.radar.RadarSetHost;
import com.yourname.radaraddon.radar.RadarSetScan;
import com.yourname.radaraddon.radar.RadarSetState;
import com.yourname.radaraddon.radar.ScanContext;
import com.yourname.radaraddon.radar.SensorHalt;
import com.yourname.radaraddon.radar.SensorIdlePower;
import com.yourname.radaraddon.radar.SensorTickGate;
import com.yourname.radaraddon.sensor.RadarFrame;
import com.yourname.radaraddon.sensor.RadarJamRules;
import com.yourname.radaraddon.sensor.RadarJamVerdict;
import com.yourname.radaraddon.sensor.RadarTrackBank;
import com.yourname.radaraddon.sensor.SensorDisplayField;
import com.yourname.radaraddon.vs2.ShipScanResult;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 操作台核心的雷达机（PL-008 D3b，TK-007 §1.3 / §4.3）：核心 BE 持有一份，键 = 核心坐标。
 * 状态本体 {@link RadarSetState} 在核心 BE（存档键 {@code RadarSet}）；这里只放扫描缓存与 tick 流程，
 * 流程照 {@code SearchRadarBlockEntity.tick}（预热 / 冷却 / 闲置关机 / 门控 / 驱天线 / 按间隔扫描），
 * 扫描与发包走 D3a 抽出的 {@link RadarSetScan}（{@code ScanDataPacket} 以核心坐标发出，主通道不加包）。
 * 与旧搜索雷达的差别只有三处：开机/辐射/数据链默认全关（必须接线）；{@code set.tx=false} 时开机转天线但不辐射、无回波；
 * 量程按端口档位，不被碟口径永久削掉（显示量程照旧 {@link RadarSetEmit#radius} 取较小值）。
 * 只在服务端主线程用。
 */
public final class ConsoleRadar implements RadarSetHost {

    private final ConsoleCoreBlockEntity core;
    private final List<ShipScanResult> results = new ArrayList<>();
    private final Map<Long, ShipScanResult> painted = new HashMap<>();
    private final Map<Long, Integer> paintedAt = new HashMap<>();
    private final SensorDisplayField sensorField = new SensorDisplayField();
    private final RadarTrackBank sensorTracks = new RadarTrackBank();
    @Nullable
    private RadarFrame lastSensorFrame;
    private RadarJamVerdict lastJam = RadarJamVerdict.NONE;
    private RadarBand band = RadarBand.S;
    private int bandCd;
    private int tickCounter;
    private float lastScanHeading = Float.NaN;
    /** 关机后已拆辐射/停碟，避免每 tick 再清一次。 */
    private boolean idleHalted;
    /** setter 改了状态：本 tick 末发一次状态包（同 tick 多个端口变化只发一次）。 */
    private boolean syncDue;

    ConsoleRadar(ConsoleCoreBlockEntity core) {
        this.core = core;
    }

    /** 读档夹限（同搜索雷达：IFF 码按 {@link IffRegistry#clamp}，呼号按数据链规则）。 */
    static int clampIff(int code) {
        return IffRegistry.clamp(code);
    }

    static String sanitizeCallsign(String raw) {
        return DataLinkRegistry.sanitizeCallsign(raw);
    }

    // ---------------------------------------------------------------- tick（核心 serverTick 调）

    /** TK-007 §3.5 第 3 步：本拍变了的核心 IN 端口 → setter（RadarSetDriver 固定次序）。 */
    void apply(ServerLevel sl, ConsoleCoreInputs inputs) {
        Map<String, Object> changed = ConsoleRadarPorts.changedInputs(inputs, core.graph());
        if (!changed.isEmpty()) RadarSetDriver.apply(sl, core.getBlockPos(), this, changed);
    }

    /** 雷达机一拍；末尾采 OUT 端口快照（下一拍求值读）。 */
    void tick(ServerLevel sl) {
        try {
            step(sl);
        } finally {
            if (syncDue) syncStatus(sl);
            core.setRadarLive(live(sl));
        }
    }

    private void step(ServerLevel sl) {
        BlockPos pos = core.getBlockPos();
        RadarSetState s = radarSet();
        pullFeedRf(sl);
        if (!s.powered && !s.warmingUp && !s.coolingDown) {
            halt(sl);
            return;
        }
        if (s.coolingDown) {
            halt(sl);
            if (s.stepCoolDown()) {
                setChanged();
                syncDue = true;
            }
            return;
        }
        if (s.warmingUp) {
            idleHalted = false;
            setChanged();
            if (s.stepWarmUp()) {
                scanNow(sl);
            } else {
                if (sl.getGameTime() % 5 == 0) syncDue = true;
                radiate(sl, s.tx); // 预热期也算辐射（照旧搜索雷达），不发射则不算
            }
            return;
        }
        idleHalted = false;
        if (bandCd > 0) bandCd--;
        if (SensorIdlePower.tickIdle(sl, pos, core, SensorIdlePower.isGuiOrWatch(sl, pos))) return;
        if (!SensorTickGate.shouldRun(sl, pos)) {
            RadarSetScan.drive(sl, pos, s);
            return;
        }
        tickCounter++;
        RadarSetScan.drive(sl, pos, s);
        if (!s.tx) {
            quiet(sl);
            if (tickCounter % 5 == 0) syncDue = true;
            return;
        }
        radiate(sl, true);
        if (AntennaIndex.rfBlockOf(sl, pos) == null) {
            clearContacts();
            DataLinkRegistry.unregister(sl, pos);
            if (tickCounter % 10 == 0) syncDue = true;
            return;
        }
        if (tickCounter % scanInterval(sl) == 0) scanNow(sl);
        else if (tickCounter % 5 == 0) syncDue = true;
    }

    /** 扫一圈并发包；不发射时只清空（不辐射就没有回波）。 */
    private void scanNow(ServerLevel sl) {
        if (!radarSet().tx) {
            quiet(sl);
            syncDue = true;
            return;
        }
        RadarSetScan.scan(this, sl);
        syncDue = false;
    }

    /** {@code set.tx=false}：天线照转，不进辐射源表、不登记数据链、没有回波。 */
    private void quiet(ServerLevel sl) {
        clearContacts();
        lastSensorFrame = null;
        sensorField.clear();
        RadiatingEmitterIndex.remove(sl, core.getBlockPos());
        DataLinkRegistry.unregister(sl, core.getBlockPos());
    }

    private void radiate(ServerLevel sl, boolean on) {
        BlockPos pos = core.getBlockPos();
        BlockPos rf = on ? AntennaIndex.rfBlockOf(sl, pos) : null;
        if (rf == null) {
            RadiatingEmitterIndex.remove(sl, pos);
        } else {
            RadiatingEmitterIndex.upsert(sl, pos, ScanContext.ownShipId(sl, pos), RadiatingEmitterKind.SEARCH, true, rf);
        }
    }

    private void halt(ServerLevel sl) {
        if (idleHalted) return;
        idleHalted = true;
        clearContacts();
        sensorField.clear();
        sensorTracks.clear();
        lastSensorFrame = null;
        SensorHalt.haltRadar(sl, core.getBlockPos());
    }

    private void clearContacts() {
        results.clear();
        painted.clear();
        paintedAt.clear();
    }

    /** 状态包：保留当前回波推给附近玩家与 CRT 观众（同搜索雷达 syncStatus，不发天线名录——核心 serverTick 自己发）。 */
    private void syncStatus(ServerLevel sl) {
        syncDue = false;
        RadarSetState s = radarSet();
        BlockPos pos = core.getBlockPos();
        ScanContext ctx = ScanContext.forSearch(this, sl, pos);
        if (s.tx) {
            RadarSetScan.refreshIffFriends(this, sl, ctx);
            RadarSetScan.publishLink(this, sl);
        } else {
            DataLinkRegistry.unregister(sl, pos);
        }
        RadarSetScan.emit(this, sl, new ArrayList<>(results), RadarJamRules.suppressed(getLastJam()), ctx);
        SensorFeedWatchRegistry.forEachWatcher(sl, pos, this::syncToPlayer);
    }

    private void pullFeedRf(ServerLevel sl) {
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(sl, core.getBlockPos());
        RadarBand next = ant != null ? RadarBand.fromGHz(ant.feedGhz()) : RadarBand.S;
        if (band != next) {
            band = next;
            bandCd = RadarFeedOps.TUNE_COOLDOWN;
        }
    }

    private int scanInterval(ServerLevel sl) {
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(sl, core.getBlockPos());
        if (ant == null) return 10;
        float rate = Math.abs(ant.headingRateDegPerTick());
        int base;
        if (rate > 20f) base = 2;
        else if (rate > 8f) base = 4;
        else if (rate > 2f) base = 8;
        else base = 10;
        float half = ant.searchHalfDeg(band);
        return Mth.clamp(Math.round(base * (60f / Math.max(8f, half))), 2, 12);
    }

    /** OUT 端口要的世界实况（TK-007 §4.2 右面）。 */
    private ConsoleRadarLive live(ServerLevel sl) {
        BlockPos pos = core.getBlockPos();
        RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(sl, pos);
        boolean dish = AntennaIndex.rfBlockOf(sl, pos) != null;
        float az = ant != null ? (float) ScanContext.headingOf(ant.viewVectorWorld()) : lastScanHeading;
        DataLinkRegistry.DataLinkEntry link = DataLinkRegistry.getEntry(sl, DataLinkRegistry.generateChannelName(sl, pos));
        boolean linkOk = link != null && pos.equals(link.radarPos()) && DataLinkRegistry.isLive(sl, link);
        int friends = 0;
        for (ShipScanResult r : results) if (r != null && r.iffFriend) friends++;
        return new ConsoleRadarLive(dish, ant != null, Float.isFinite(az) ? az : 0f,
                RadarJamRules.suppressed(getLastJam()), results.size(), linkOk, friends);
    }

    /** 客户端：按包 7 镜像的开机/模式/扇区自己转碟（照 {@code SearchRadarBlockEntity.clientDrive}）。 */
    void clientDrive(net.minecraft.world.level.Level level) {
        if (level == null || !level.isClientSide || !radarSet().active()) return;
        RadarSetScan.drive(level, core.getBlockPos(), radarSet());
    }

    // ---------------------------------------------------------------- 闲置关机 / 拆除

    /** {@link SensorIdlePower} 闲置 10 分钟：关机。电源拨杆仍在"开"时要扳一下（或有人看 CRT 唤醒）才再开。 */
    void idleSleep() {
        setPowered(false);
    }

    /** 唤醒（墙屏 / CRT 观众）：只在电源端口接着线且为"开"时开机（不变量 2：不接线不开机）。 */
    void wake() {
        RadarSetState s = radarSet();
        if (!s.powered && !s.warmingUp && core.inputs().bool("set.pwr")) setPowered(true);
    }

    /** 核心被拆：停碟、拆辐射、注销数据链。 */
    void onBroken(ServerLevel sl) {
        idleHalted = false;
        halt(sl);
        DataLinkRegistry.unregister(sl, core.getBlockPos());
    }

    // ---------------------------------------------------------------- RadarSetHost

    @Override
    public RadarSetState radarSet() {
        return core.radarSet();
    }

    @Override
    public BlockPos radarSetPos() {
        return core.getBlockPos();
    }

    @Override
    public RadarBand getRadarBand() {
        return band;
    }

    @Override
    public int getBandSwitchCooldown() {
        return bandCd;
    }

    @Override
    public int peekTickCounter() {
        return tickCounter;
    }

    @Override
    public float peekLastScanHeading() {
        return lastScanHeading;
    }

    @Override
    public void noteScanHeading(float heading) {
        lastScanHeading = heading;
    }

    @Override
    public List<ShipScanResult> radarSetResults() {
        return results;
    }

    @Override
    public Map<Long, ShipScanResult> radarSetPainted() {
        return painted;
    }

    @Override
    public Map<Long, Integer> radarSetPaintedAt() {
        return paintedAt;
    }

    @Override
    public SensorDisplayField sensorField() {
        return sensorField;
    }

    @Override
    public RadarTrackBank sensorTracks() {
        return sensorTracks;
    }

    @Override
    @Nullable
    public RadarFrame lastSensorFrame() {
        return lastSensorFrame;
    }

    @Override
    public void setLastSensorFrame(@Nullable RadarFrame frame) {
        lastSensorFrame = frame;
    }

    @Override
    public RadarJamVerdict getLastJam() {
        return lastJam != null ? lastJam : RadarJamVerdict.NONE;
    }

    @Override
    public void setLastJam(RadarJamVerdict jam) {
        lastJam = jam != null ? jam : RadarJamVerdict.NONE;
    }

    @Override
    public String effectiveCallsign() {
        String cs = radarSet().callsign;
        return cs != null && !cs.isEmpty() ? cs : DataLinkRegistry.defaultCallsign(DataLinkRegistry.Kind.SEARCH, core.getBlockPos());
    }

    @Override
    public void syncToPlayer(ServerPlayer player) {
        if (!(core.getLevel() instanceof ServerLevel sl) || player == null) return;
        RadarSetScan.emitTo(this, player, ScanContext.forSearch(this, sl, core.getBlockPos()));
    }

    @Override
    public void setChanged() {
        core.setChanged();
    }

    @Override
    public void setPowered(boolean on) {
        RadarSetState s = radarSet();
        if (on) {
            if (!s.powerOn()) return;
            idleHalted = false;
        } else {
            boolean was = s.powered || s.warmingUp;
            s.powerOff();
            if (was && core.getLevel() instanceof ServerLevel sl) {
                idleHalted = false;
                halt(sl);
            }
        }
        setChanged();
        syncDue = true;
    }

    @Override
    public void setSearchRadius(int radius) {
        RadarSetState s = radarSet();
        int r = Mth.clamp(radius, CombatRangeConfig.SEARCH_MIN_EFFECTIVE, CombatRangeConfig.SEARCH_MAX);
        if (s.searchRadius == r) return;
        s.searchRadius = r;
        setChanged();
        if (s.active() && core.getLevel() instanceof ServerLevel sl) scanNow(sl);
        else syncDue = true;
    }

    @Override
    public void setTws(boolean tws) {
        RadarSetState s = radarSet();
        if (s.tws == tws) return;
        s.tws = tws;
        setChanged();
        if (core.getLevel() != null) RadarSetScan.drive(core.getLevel(), core.getBlockPos(), s);
        syncDue = true;
    }

    @Override
    public void setSectorCenter(float deg) {
        RadarSetState s = radarSet();
        if (s.sectorCtr == deg) return;
        s.sectorCtr = deg;
        setChanged();
        if (core.getLevel() != null) RadarSetScan.drive(core.getLevel(), core.getBlockPos(), s);
        syncDue = true;
    }

    /** 动作栏提示坐在本台席位上的人（MARK / TO FC 的结果；按钮本身在台上没有回显）。 */
    @Override
    public void tell(String langKey, Object... args) {
        if (!(core.getLevel() instanceof ServerLevel sl)) return;
        for (net.minecraft.server.level.ServerPlayer p : sl.players()) {
            if (ConsoleSeats.isSeatedAt(p, core.getBlockPos())) {
                p.displayClientMessage(net.minecraft.network.chat.Component.translatable(langKey, args), true);
            }
        }
    }

    /** {@code set.mark}：方位标线 × 距离标线交点最近的回波（{@link ConsoleRadarPorts#pickMark}）。 */
    @Override
    public long markTarget() {
        if (!(core.getLevel() instanceof ServerLevel sl) || results.isEmpty()) return 0L;
        RadarSetState s = radarSet();
        ScanContext ctx = ScanContext.forSearch(this, sl, core.getBlockPos());
        int n = results.size();
        double[] xs = new double[n], zs = new double[n];
        long[] ids = new long[n];
        for (int i = 0; i < n; i++) {
            ShipScanResult r = results.get(i);
            xs[i] = r.center.x;
            zs[i] = r.center.z;
            ids[i] = r.shipId;
        }
        return ConsoleRadarPorts.pickMark(ctx.origin.x, ctx.origin.z, xs, zs, ids, s.azMark, s.rngMark,
                RadarSetEmit.radius(s, ctx.maxRange));
    }
}
