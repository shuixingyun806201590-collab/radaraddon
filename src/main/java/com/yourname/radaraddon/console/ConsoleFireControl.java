package com.yourname.radaraddon.console;

import com.yourname.radaraddon.GuidanceMode;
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
 * 操作台火控席（PL-008 FC-1，TK-007 §20）：核心左面 {@code ext.fc_*} 端口 ↔ 一台现有火控雷达（{@link TrackingRadarBlockEntity}）。
 * <ul>
 *   <li>绑定：同船（或同在地面）、核心 48 格内最近的火控雷达，按已加载区块里<b>已有的方块实体</b>找（不新建、不加载区块），
 *       没绑上每 40 tick 再找一次；不存档（读档后重找，同一规则同一结果）。</li>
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

    ConsoleFireControl(ConsoleCoreBlockEntity core) {
        this.core = core;
    }

    @Nullable
    public BlockPos fcrPos() {
        return fcrPos;
    }

    void tick(ServerLevel sl, ConsoleCoreInputs in) {
        long now = sl.getGameTime();
        TrackingRadarBlockEntity fcr = resolve(sl, now);
        if (fcr != null && in != null) apply(sl, fcr, in, now);
        core.setFcLive(snapshot(sl, fcr, in, now));
    }

    void forget() {
        fcrPos = null;
        weapons = List.of();
        nextBind = Long.MIN_VALUE;
    }

    // ---------------------------------------------------------------- 绑定

    @Nullable
    private TrackingRadarBlockEntity resolve(ServerLevel sl, long now) {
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
        List<TrackingRadarBlockEntity> found = new ArrayList<>();
        List<double[]> cand = new ArrayList<>();
        int r = (int) Math.ceil(ConsoleFireControlPorts.BIND_RADIUS / 16.0);
        int ccx = c.getX() >> 4, ccz = c.getZ() >> 4;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                LevelChunk ch = sl.getChunkSource().getChunkNow(ccx + dx, ccz + dz);
                if (ch == null) continue;
                for (BlockEntity be : ch.getBlockEntities().values()) {
                    if (!(be instanceof TrackingRadarBlockEntity t) || t.isRemoved()) continue;
                    BlockPos p = t.getBlockPos();
                    found.add(t);
                    cand.add(new double[]{p.distSqr(c), ScanContext.ownShipId(sl, p) == myShip ? 1 : 0, p.asLong()});
                }
            }
        }
        int i = ConsoleFireControlPorts.choose(cand);
        if (i < 0) return null;
        fcrPos = found.get(i).getBlockPos().immutable();
        weaponsAt = Long.MIN_VALUE;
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
        if (wiredPulse(in, "ext.fc_lock")) {
            long id = core.radarSet().selected;
            if (id != 0L) {
                fcr.addToQueue(id);
                if (fcr.isLocked() && fcr.getLockedShipId() != id) fcr.unlock();
                if (!fcr.isLocked()) fcr.lock(id, null);
            }
        }
        if (wiredPulse(in, "ext.fc_fire")) fire(sl, fcr, in, now);
    }

    private void fire(ServerLevel sl, TrackingRadarBlockEntity fcr, ConsoleCoreInputs in, long now) {
        ServerPlayer op = operator(sl);
        refreshWeapons(sl, now, true);
        FcrWeaponListEntry w = selected(in);
        boolean armed = in.connected("ext.fc_arm") && in.bool("ext.fc_arm");
        int verdict = ConsoleFireControlPorts.fireVerdict(true, armed, op != null, fcr.isPowered(), w != null, hold(sl, fcr));
        if (verdict != ConsoleFireControlPorts.OK) {
            if (op != null) op.displayClientMessage(Component.translatable("console.fc." + ConsoleFireControlPorts.verdictName(verdict)), true);
            return;
        }
        if (FcrWeaponActionPacket.fire(sl, op, fcr, fcrPos, w.rackPos(), true)) {
            firedTick = now;
            weaponsAt = Long.MIN_VALUE;
        }
    }

    private static boolean wiredChange(ConsoleCoreInputs in, String id) {
        return in.connected(id) && in.changed(id);
    }

    private static boolean wiredPulse(ConsoleCoreInputs in, String id) {
        return in.connected(id) && in.pulse(id);
    }

    /** 坐在本台席位上的操作员（多人取第一个）。 */
    @Nullable
    private ServerPlayer operator(ServerLevel sl) {
        for (ServerPlayer p : sl.players()) if (ConsoleSeats.isSeatedAt(p, core.getBlockPos())) return p;
        return null;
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
        return new ConsoleFcLive(true, on, fcr.isLocked(), fcr.isLockSettled(), fcr.getTrackQuality(), range, hold(sl, fcr), ready, firedTick);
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
