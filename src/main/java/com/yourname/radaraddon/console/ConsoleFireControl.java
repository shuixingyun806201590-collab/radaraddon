package com.yourname.radaraddon.console;

import com.yourname.radaraddon.FcrStrikeTracker;
import com.yourname.radaraddon.GuidanceMode;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.firecontrol.FcrDirector;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.network.FcrWeaponActionPacket;
import com.yourname.radaraddon.network.FcrWeaponListEntry;
import com.yourname.radaraddon.radar.ScanContext;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 操作台火控席（PL-008 FC-1，TK-007 §20）：核心左面 {@code ext.fc_*} 端口 ↔ 一台跟踪雷达（{@link TrackingRadarBlockEntity}）。
 * <ul>
 *   <li>FC-5（§25）：核心<b>自己就是火控雷达</b>——接了任一火控端口，序号 0 就是核心内嵌的 {@link ConsoleFcrRadar}
 *       （用核心绑的天线），火控台 + 天线即可用；序号 1、2… 依次是同船（或同在地面）、核心 48 格内的跟踪雷达方块
 *       （按已加载区块里<b>已有的方块实体</b>找，不新建、不加载区块），没绑上每 40 tick 再找一次；不存档。</li>
 *   <li>IN：只认<b>接着线</b>的端口（火控有自己的窗口，没接线的操作台不能抢它）：开机、锁定（锁本台雷达机 {@code set.mark} 选中的目标）、
 *       解锁、STT/TWS、制导方式、武器序号、总保险、发射。</li>
 *   <li>发射：核心先判门槛（{@link ConsoleFireControlPorts#fireVerdict}：总保险、<b>有人坐在本台席位</b>、火控开机、选中武器存在、非友军），
 *       再以该操作员身份调火控原发射流程 {@link FcrWeaponActionPacket#fire}（锁定 / 射程 / 弹药 / IR 捕获 / 打击追踪全照旧）。</li>
 *   <li>OUT：每 tick 末采 {@link ConsoleFcLive}，武器清单每 10 tick 刷一次。</li>
 * </ul>
 * 只在服务端主线程用。
 */
public final class ConsoleFireControl {

    static final int REBIND_TICKS = 40;
    static final int WEAPON_REFRESH_TICKS = 10;

    private final ConsoleCoreBlockEntity core;
    @Nullable
    private BlockPos fcrPos;
    private long nextBind = Long.MIN_VALUE;
    private List<FcrWeaponListEntry> weapons = List.of();
    private long weaponsAt = Long.MIN_VALUE;
    private long firedTick = Long.MIN_VALUE;
    /** FC-2：绑定时用的序号（{@code ext.fc_sel}），变了立即重绑 */
    private int boundSel;
    /** FC-2 手动跟踪状态：方位（PPI 数学角 0 东 / 90 南，与碟同制）、仰角（逻辑波门，碟只有一个转轴）、门中心（m） */
    private boolean manual;
    private float manAz, manEl = 5f, gateM;
    private boolean inGate;
    private long gateTarget;
    /** FC-3 敌我识别：最近一次询问 */
    private long iffTick = Long.MIN_VALUE;
    /** 没绑到火控时的提示：每 {@link #NO_FCR_TELL_TICKS} 最多一次 */
    static final long NO_FCR_TELL_TICKS = 40L;
    private long noFcrToldAt = Long.MIN_VALUE / 2;
    /** 上次找火控时 48 格内有机载火控雷达（不能接火控席）——提示用 */
    private boolean sawAirborneFcr;
    /** FC-6：火控控制天线（ANT CTL）；放开时不锁碟、不能手动跟踪 */
    private boolean dishControl = true;
    /** FC-5 核心自带的跟踪雷达（只在被选用时存在） */
    @Nullable
    private ConsoleFcrRadar own;
    /** FC-3 视线随动：本台正在写 {@link FcrDirector} */
    private boolean directing;
    private boolean iffFriend;

    ConsoleFireControl(ConsoleCoreBlockEntity core) {
        this.core = core;
    }

    @Nullable
    public BlockPos fcrPos() {
        return fcrPos;
    }

    /** FC-5：在用的核心自带跟踪雷达（{@code TrackingRadarBlockEntity.of(核心)} 取的就是它）；用的是外部跟踪雷达或没当火控席时为 null。 */
    @Nullable
    public TrackingRadarBlockEntity hosted() {
        return own != null && !own.isRemoved() ? own : null;
    }

    /** 唤醒（{@code SensorIdlePower.wake}）：自带跟踪雷达闲置关了机、开机开关没接或为开 → 开机。 */
    void wake(@Nullable ConsoleCoreInputs in) {
        if (own == null || own.isPowered() || own.isWarmingUp()) return;
        if (in != null && in.connected("ext.fc_pwr") && !in.bool("ext.fc_pwr")) return;
        own.setPowered(true);
    }

    /** 包 7：自带跟踪雷达锁着且控制天线 → 客户端碟盯目标。 */
    public boolean ownDishControl() {
        return dishControl;
    }

    /** 核心拆除 / 卸载。 */
    void dispose() {
        forget();
    }

    void tick(ServerLevel sl, ConsoleCoreInputs in) {
        long now = sl.getGameTime();
        int sel = in != null && in.connected("ext.fc_sel") ? ConsoleFireControlPorts.selIndex(in.value("ext.fc_sel")) : 0;
        if (sel != boundSel) {
            boundSel = sel;
            forget();
        }
        TrackingRadarBlockEntity fcr = resolve(sl, now, in);
        // FC-6 ANT CTL：只管核心自带的跟踪雷达（外部跟踪雷达方块的客户端碟自己按锁定盯视，放开会与服务端不一致）
        dishControl = fcr != own || own == null || ConsoleAntPanel.dishControl(sl, core);
        if (own != null) own.setDishControl(dishControl);
        if (fcr == own && own != null) own.tickOnce(sl); // 同跟踪雷达方块的服务端 tick
        if (fcr != null && in != null) apply(sl, fcr, in, now);
        if (fcr == null && in != null && ConsoleFireControlPorts.anyWiredInputChanged(in) && now - noFcrToldAt > NO_FCR_TELL_TICKS) {
            // 火控席没绑到火控：动了火控席的开关却什么都不发生时，告诉坐着的人为什么
            noFcrToldAt = now;
            tell(sl, sawAirborneFcr ? "console.fc.no_fcr_airborne" : "console.fc.no_fcr");
        }
        if (now % ConsoleAntPanel.REFRESH_TICKS == 0) ConsoleAntPanel.refreshAll(sl, core, fcr == null ? null : fcrPos); // FC-4 天线部件显示
        core.setFcLive(snapshot(sl, fcr, in, now));
    }

    void forget() {
        if (own != null) {
            own.dispose();
            own = null;
        }
        fcrPos = null;
        weapons = List.of();
        nextBind = Long.MIN_VALUE;
        manual = false;
        inGate = false;
        directing = false; // 旧火控的视线点 HOLD_TICKS 后自然作废
    }

    // ---------------------------------------------------------------- 绑定

    @Nullable
    private TrackingRadarBlockEntity resolve(ServerLevel sl, long now, @Nullable ConsoleCoreInputs in) {
        boolean seat = in != null && ConsoleFireControlPorts.anyWiredInput(in);
        if (!seat) {
            if (fcrPos != null) forget(); // 不当火控席了：放掉自带 / 外部火控
            return null;
        }
        if (own != null && fcrPos != null) return own;
        if (fcrPos != null) {
            BlockEntity be = com.yourname.radaraddon.world.ExistingBlockEntities.get(sl, fcrPos);
            if (be instanceof TrackingRadarBlockEntity t && !t.isRemoved()) return t;
            fcrPos = null;
            weapons = List.of();
        }
        if (now < nextBind) return null;
        nextBind = now + REBIND_TICKS;
        BlockPos c = core.getBlockPos();
        long myShip = ScanContext.ownShipId(sl, c);
        sawAirborneFcr = false;
        List<TrackingRadarBlockEntity> found = new ArrayList<>();
        List<double[]> cand = new ArrayList<>();
        // 序号 0 = 核心自己（距离 0、同船；chooseNth 按距离排，它总在最前）
        found.add(null);
        cand.add(new double[]{0, 1, c.asLong()});
        int r = (int) Math.ceil(ConsoleFireControlPorts.BIND_RADIUS / 16.0);
        int ccx = c.getX() >> 4, ccz = c.getZ() >> 4;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                LevelChunk ch = sl.getChunkSource().getChunkNow(ccx + dx, ccz + dz);
                if (ch == null) continue;
                for (BlockEntity be : ch.getBlockEntities().values()) {
                    if (be instanceof com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity && !be.isRemoved()
                            && be.getBlockPos().distSqr(c) <= ConsoleFireControlPorts.BIND_RADIUS * ConsoleFireControlPorts.BIND_RADIUS) {
                        sawAirborneFcr = true; // 只用来提示：机载火控雷达接不了火控席
                    }
                    if (!(be instanceof TrackingRadarBlockEntity t) || t.isRemoved()) continue;
                    BlockPos p = t.getBlockPos();
                    found.add(t);
                    cand.add(new double[]{p.distSqr(c), ScanContext.ownShipId(sl, p) == myShip ? 1 : 0, p.asLong()});
                }
            }
        }
        int i = ConsoleFireControlPorts.chooseNth(cand, boundSel);
        if (i < 0) return null;
        weaponsAt = Long.MIN_VALUE;
        if (found.get(i) == null) {
            own = new ConsoleFcrRadar(sl, c);
            if (in.connected("ext.fc_pwr") && !in.bool("ext.fc_pwr")) own.setPowered(false); // 开机开关接着且为关：照开关
            fcrPos = c.immutable();
            return own;
        }
        fcrPos = found.get(i).getBlockPos().immutable();
        return found.get(i);
    }

    // ---------------------------------------------------------------- IN

    private void apply(ServerLevel sl, TrackingRadarBlockEntity fcr, ConsoleCoreInputs in, long now) {
        if (wiredChange(in, "ext.fc_pwr")) fcr.setPowered(in.bool("ext.fc_pwr"));
        if (wiredChange(in, "ext.fc_tws")) {
            fcr.setTrackMode(in.bool("ext.fc_tws") ? TrackingRadarBlockEntity.TrackMode.TWS : TrackingRadarBlockEntity.TrackMode.STT);
        }
        if (wiredChange(in, "ext.fc_guid")) {
            fcr.setGuidanceMode(GuidanceMode.values()[ConsoleFireControlPorts.guidanceIndex(in.value("ext.fc_guid"))]);
        }
        if (wiredPulse(in, "ext.fc_unlock")) fcr.unlock();
        manualStep(sl, fcr, in, now);
        directorStep(sl, fcr, in);
        if (wiredPulse(in, "ext.fc_lock") && manual) {
            // 手动：捕获波门里的目标 → 转自动跟踪
            if (gateTarget != 0L) {
                fcr.addToQueue(gateTarget);
                fcr.lock(gateTarget, null);
                if (fcr.isLocked()) manual = false;
                else tellLockFail(sl, fcr);
            } else {
                tell(sl, "console.fc.lock_nogate");
            }
        } else if (wiredPulse(in, "ext.fc_lock")) {
            long id = core.radarSet().selected;
            if (id == 0L) {
                tell(sl, "console.fc.lock_nomark");
            } else {
                fcr.addToQueue(id);
                if (fcr.isLocked() && fcr.getLockedShipId() != id) fcr.unlock();
                if (!fcr.isLocked()) fcr.lock(id, null);
                if (!fcr.isLocked()) tellLockFail(sl, fcr);
            }
        }
        if (wiredPulse(in, "ext.fc_fire")) fire(sl, fcr, in, now);
        // FC-3 敌我识别：拨轮码 → 本船应答机码（0 不改）；询问 → 友方 / 无应答灯 3 s
        if (wiredChange(in, "ext.fc_iff_code")) {
            int code = ConsoleFireControlPorts.iffCode(in.value("ext.fc_iff_code"));
            if (code != 0 && code != fcr.getIffCode()) fcr.setIffCode(code, 0L);
        }
        if (wiredPulse(in, "ext.fc_iff")) {
            long target = ConsoleFireControlPorts.iffTarget(fcr.getLockedShipId(), manual, gateTarget, core.radarSet().selected);
            if (target != 0L) {
                long mine = ScanContext.ownShipId(sl, fcrPos);
                iffFriend = mine != 0L && IffRegistry.isFriend(sl, mine, target);
                iffTick = now;
            }
        }
    }

    /**
     * 手动跟踪一拍：手动开关接着且为开、火控开机、未锁定时，速率积分出方位 / 仰角，碟按方位凝视（每 tick 续，
     * 优先级同锁定跟踪；并标记火控"手动用碟"让搜索台让路），门 = {@code ext.fc_gate} × 锁定距离；在门里挑目标。
     */
    private void manualStep(ServerLevel sl, TrackingRadarBlockEntity fcr, ConsoleCoreInputs in, long now) {
        boolean want = in.connected("ext.fc_man") && in.bool("ext.fc_man") && fcr.isPowered() && !fcr.isLocked() && dishControl;
        RadarAntennaBlockEntity ant = want ? AntennaIndex.findForConsole(sl, fcrPos) : null;
        if (!want || ant == null) {
            manual = false;
            inGate = false;
            gateTarget = 0L;
            return;
        }
        if (!manual) {
            manAz = ConsoleFireControlPorts.wrap360((float) ant.headingDegWorld());
            manEl = 5f;
        }
        manual = true;
        float[] a = ConsoleFireControlPorts.steer(manAz, manEl,
                in.connected("ext.fc_az_rate") ? in.value("ext.fc_az_rate") : 0, in.connected("ext.fc_el_rate") ? in.value("ext.fc_el_rate") : 0);
        manAz = a[0];
        manEl = a[1];
        ant.commandStare(RadarAntennaBlockEntity.PRI_TRACK_STARE, ant.headingFromWorldAzimuth(manAz), fcrPos);
        fcr.markManual(now);
        float range = (float) fcr.getLockRange();
        double gate = in.connected("ext.fc_gate") ? in.value("ext.fc_gate") : 0.5;
        gateM = (float) (Math.max(0, Math.min(1, gate)) * range);
        float half = ConsoleFireControlPorts.gateHalfM(range);
        Vec3 o = fcr.getWorldPos();
        List<double[]> cand = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        long own = ScanContext.ownShipId(sl, fcrPos);
        if (o != null) {
            for (VsShipCache.CachedShip c : VsShipCache.queryAround(sl, o, range + half, sl.getMinBuildHeight())) {
                if (c.id() == own) continue;
                cand.add(ConsoleFireControlPorts.aimOf(c.pos().x - o.x, c.pos().y - o.y, c.pos().z - o.z));
                ids.add(c.id());
            }
            for (var g : com.yourname.radaraddon.carrier.GhostAircraftRegistry.inRange(sl, o, range + half)) {
                cand.add(ConsoleFireControlPorts.aimOf(g.pos().x - o.x, g.pos().y - o.y, g.pos().z - o.z));
                ids.add(g.id());
            }
        }
        int i = ConsoleFireControlPorts.pickInGate(cand, manAz, manEl, gateM, half);
        inGate = i >= 0;
        gateTarget = inGate ? ids.get(i) : 0L;
    }

    /**
     * FC-3 视线随动：{@code ext.fc_slave} 接着且为开、正在手动跟踪时，把火控视线点交给 {@link FcrDirector}，
     * TAOV 视线火控在没有锁时据此拧炮座 / 发射架。锁定后走原火控锁联动（手动随之退出）。
     */
    private void directorStep(ServerLevel sl, TrackingRadarBlockEntity fcr, ConsoleCoreInputs in) {
        boolean want = manual && in.connected("ext.fc_slave") && in.bool("ext.fc_slave");
        Vec3 o = want ? fcr.getWorldPos() : null;
        if (o == null) {
            if (directing) FcrDirector.clear(sl, fcrPos);
            directing = false;
            return;
        }
        double[] p = ConsoleFireControlPorts.directorPoint(o.x, o.y, o.z, manAz, manEl, gateM);
        FcrDirector.set(sl, fcrPos, ScanContext.ownShipId(sl, fcrPos), new Vec3(p[0], p[1], p[2]));
        directing = true;
    }

    private void fire(ServerLevel sl, TrackingRadarBlockEntity fcr, ConsoleCoreInputs in, long now) {
        ServerPlayer op = operator(sl);
        refreshWeapons(sl, now, true);
        FcrWeaponListEntry w = selected(in);
        boolean armed = in.connected("ext.fc_arm") && in.bool("ext.fc_arm");
        int verdict = ConsoleFireControlPorts.fireVerdict(true, armed, op != null, fcr.isPowered(), w != null, hold(sl, fcr));
        if (verdict != ConsoleFireControlPorts.OK) {
            tell(sl, "console.fc." + ConsoleFireControlPorts.verdictName(verdict));
            return;
        }
        if (FcrWeaponActionPacket.fire(sl, op, fcr, fcrPos, w.rackPos(), true, w.rail(), w.kind())) {
            firedTick = now;
            weaponsAt = Long.MIN_VALUE;
        }
    }

    /** 锁不上的原因（跟踪雷达 {@code lock} 本身不说话）：没天线 / 没开机 / 看不到或超出锁定距离。 */
    private void tellLockFail(ServerLevel sl, TrackingRadarBlockEntity fcr) {
        String why = AntennaIndex.findForConsole(sl, fcrPos) == null ? "no_antenna"
                : !fcr.isPowered() || fcr.isWarmingUp() ? "lock_off" : "lock_fail";
        tell(sl, "console.fc." + why);
    }

    /** 动作栏提示操作员（坐着的或台边站着的，{@link ConsoleOperator}）。 */
    private void tell(ServerLevel sl, String key) {
        for (ServerPlayer p : ConsoleOperator.at(sl, core.getBlockPos())) p.displayClientMessage(Component.translatable(key), true);
    }

    private static boolean wiredChange(ConsoleCoreInputs in, String id) {
        return in.connected(id) && in.changed(id);
    }

    private static boolean wiredPulse(ConsoleCoreInputs in, String id) {
        return in.connected(id) && in.pulse(id);
    }

    /** 操作员：坐在本台席位上的优先，否则核心 8 格内站着的人（不要求坐着）。 */
    @Nullable
    private ServerPlayer operator(ServerLevel sl) {
        return ConsoleOperator.first(sl, core.getBlockPos());
    }

    // ---------------------------------------------------------------- OUT

    private ConsoleFcLive snapshot(ServerLevel sl, @Nullable TrackingRadarBlockEntity fcr, @Nullable ConsoleCoreInputs in, long now) {
        if (fcr == null) return new ConsoleFcLive(false, false, false, false, 0f, 0f, false, 0, firedTick);
        refreshWeapons(sl, now, false);
        FcrWeaponListEntry w = in == null ? null : selected(in);
        int ready = w != null && w.fireReady() ? Math.max(1, w.readyCount()) : 0;
        float range = 0f;
        if (fcr.isLocked()) {
            Vec3 t = fcr.lockedTargetPos(sl);
            Vec3 o = fcr.getWorldPos();
            if (t != null && o != null) range = (float) t.distanceTo(o);
        }
        boolean on = fcr.isPowered() && !fcr.isWarmingUp() && !fcr.isCoolingDown();
        // 方位 / 仰角：手动 = 手动指向；锁定 = 目标方向；否则 = 碟当前方位
        float az = manAz, el = manEl;
        if (!manual) {
            Vec3 t = fcr.isLocked() ? fcr.lockedTargetPos(sl) : null, o = fcr.getWorldPos();
            if (t != null && o != null) {
                double[] a = ConsoleFireControlPorts.aimOf(t.x - o.x, t.y - o.y, t.z - o.z);
                az = (float) a[0];
                el = (float) a[1];
            } else {
                RadarAntennaBlockEntity ant = AntennaIndex.findForConsole(sl, fcrPos);
                az = ant != null ? ConsoleFireControlPorts.wrap360((float) ant.headingDegWorld()) : 0f;
                el = 0f;
            }
        }
        FcrStrikeTracker.Latest st = FcrStrikeTracker.latest(sl, fcrPos);
        float ttg = 0f;
        long hit = Long.MIN_VALUE, miss = Long.MIN_VALUE;
        if (st != null) {
            if (st.result() < 0) ttg = ConsoleFireControlPorts.ttgNow(st.ttg(), st.tick(), now);
            else if (st.result() == 1) hit = st.tick();
            else miss = st.tick();
        }
        return new ConsoleFcLive(true, on, fcr.isLocked(), fcr.isLockSettled(), fcr.getTrackQuality(), range, hold(sl, fcr), ready, firedTick,
                manual, az, el, manual ? gateM : range, inGate, ttg, hit, miss, iffTick, iffFriend);
    }

    private void refreshWeapons(ServerLevel sl, long now, boolean force) {
        if (fcrPos == null) return;
        if (!force && weaponsAt != Long.MIN_VALUE && now - weaponsAt < WEAPON_REFRESH_TICKS) return;
        weaponsAt = now;
        weapons = FcrWeaponActionPacket.buildList(sl, fcrPos);
    }

    @Nullable
    private FcrWeaponListEntry selected(ConsoleCoreInputs in) {
        int i = ConsoleFireControlPorts.weaponIndex(in.value("ext.fc_wpn"));
        return i < weapons.size() ? weapons.get(i) : null;
    }

    private static boolean hold(ServerLevel sl, TrackingRadarBlockEntity fcr) {
        if (!fcr.isLocked()) return false;
        long mine = ScanContext.ownShipId(sl, fcr.getBlockPos());
        return mine != 0L && IffRegistry.isFriend(sl, mine, fcr.getLockedShipId());
    }
}
