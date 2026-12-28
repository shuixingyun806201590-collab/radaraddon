package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.network.ArmSeekerHudPacket;
import com.yourname.radaraddon.network.ExtNetwork;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 飞行员反辐射导引头锁定（10-21，参照战争雷霆）：选中反辐射挂架时 HUD 轮询，服务端用挂架光轴看导引头视场里
 * 正在辐射的源（不给距离），按 K 锁离光轴最近的、再按换下一个；发射时导弹直接锁这个源（有前置测向）。
 * 锁定的源关机 → 记忆 {@link EmitterWatch#MEMORY_TICKS}，出万向架 {@link #GIMBAL_DEG} 或超距 → 丢锁。
 */
public final class ArmPilotLock {
    /** 导引头视场：与有测向时的截获锥一致 */
    public static final double FOV_DEG = ArmSeeker.CUED_HALF_CONE_DEG;
    public static final double RANGE = ArmSeeker.CUED_RANGE;
    /** 锁定后导引头可随动的角度（超出丢锁） */
    public static final double GIMBAL_DEG = 45.0;
    public static final int MAX_SHOWN = 8;
    /** 多久没轮询就当 HUD 已关（发射不再用这个锁） */
    public static final int STALE_TICKS = 40;
    public static final int NONE = 0, LOCKED = 1, MEMORY = 2;

    private static final Map<UUID, ArmPilotLockState> STATES = new ConcurrentHashMap<>();

    private ArmPilotLock() {}

    /** HUD 轮询（lockPress=按 K）：维护锁定、回发视场里的辐射源。 */
    public static void poll(ServerPlayer player, BlockPos radar, BlockPos rack, boolean lockPress) {
        if (player == null || radar == null || rack == null || !(player.level() instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        if (!NetworkGuards.requireNearBlock(player, radar) || !NetworkGuards.requireNearBlock(player, rack)) return;
        if (!sl.isLoaded(rack)) return;
        byte rackKind = LaserPodRackScan.kindOf(sl.getBlockState(rack));
        if (!LaserPodRackScan.isArmKind(rackKind)) return;

        long now = sl.getGameTime();
        ArmPilotLockState st = STATES.computeIfAbsent(player.getUUID(), u -> new ArmPilotLockState());
        if (!radar.equals(st.radar) || !rack.equals(st.rack) || now - st.lastPoll > STALE_TICKS) {
            st.radar = radar.immutable();
            st.rack = rack.immutable();
            clear(st);
            st.bearings.clear();
            st.lastSwitch = Long.MIN_VALUE / 4;
        }
        st.limit = rackKind == 15 ? EmitterWatch.MEMORY_TICKS : EmitterWatch.MODERN_MEMORY_TICKS;
        st.lastPoll = now;

        Vec3 origin = RackVsLaunch.opticalOrigin(sl, rack);
        Vec3 axis = RackVsLaunch.seekerBoresight(sl, rack.getX() + 0.5, rack.getY() + 0.5, rack.getZ() + 0.5);
        Object ownShip = VS2ReflectionHelper.getShipManagingPos(sl, rack);
        long own = ownShip != null ? VS2ReflectionHelper.getShipId(ownShip) : 0L;
        List<RadiatingEmitterEntry> seen = visible(sl, own, origin, axis);

        int state = maintain(sl, st, origin, axis, now);
        if (state != MEMORY || lockPress) state = autoSelect(sl, st, seen, origin, now, state);
        int flags = st.relockedUntil > now ? ArmSeekerHudPacket.RELOCK : 0;
        // Only a confirmed radiating -> silent transition qualifies. Rank, gimbal and chunk loss do not.
        for (var it = st.bearings.entrySet().iterator(); it.hasNext();) {
            var row = it.next();
            ArmBearing mark = row.getValue();
            if (mark.silentUntil != 0) {
                if (now >= mark.silentUntil || EmitterWatch.receiving(sl, row.getKey())) it.remove();
            } else if (now - mark.observed > 12 || mark.dir.dot(axis) < Math.cos(Math.toRadians(
                    row.getKey().equals(st.emitter) ? GIMBAL_DEG : FOV_DEG))) {
                it.remove();
            } else if (EmitterWatch.known(sl, row.getKey()) && !EmitterWatch.isRadiating(sl, row.getKey())) {
                mark.silentUntil = now + ArmSeekerHudPacket.OFF_TICKS;
                flags |= ArmSeekerHudPacket.ALERT;
            }
        }
        if (state == LOCKED) remember(st, st.emitter, st.lastDir, st.kind, now);
        int count = 0;
        for (RadiatingEmitterEntry e : seen) {
            if (e.pos().equals(st.emitter)) continue;
            if (++count > MAX_SHOWN) break;
            remember(st, e.pos(), RadiatingEmitterIndex.worldPos(sl, e.pos()).subtract(origin).normalize(),
                    e.kind().ordinal(), now);
        }
        int shown = 0;
        for (var row : st.bearings.entrySet()) {
            ArmBearing mark = row.getValue();
            if (row.getKey().equals(st.emitter)) {
                if (mark.silentUntil > now) flags |= ArmSeekerHudPacket.SILENT;
            } else if (mark.observed == now || mark.silentUntil > now) shown++;
        }
        float[] dirs = new float[shown * 3];
        byte[] kinds = new byte[shown];
        int i = 0;
        for (var row : st.bearings.entrySet()) {
            ArmBearing mark = row.getValue();
            if (row.getKey().equals(st.emitter) || (mark.observed != now && mark.silentUntil <= now)) continue;
            dirs[i * 3] = (float)mark.dir.x;
            dirs[i * 3 + 1] = (float)mark.dir.y;
            dirs[i * 3 + 2] = (float)mark.dir.z;
            kinds[i++] = (byte)(mark.kind | (mark.silentUntil > now ? ArmSeekerHudPacket.OFF_KIND : 0));
        }
        Vec3 ld = st.lastDir != null ? st.lastDir : Vec3.ZERO;
        ExtNetwork.sendToClient(player, new ArmSeekerHudPacket(rack, (float) axis.x, (float) axis.y, (float) axis.z,
                dirs, kinds, state, st.kind, (float) ld.x, (float) ld.y, (float) ld.z,
                radar, 0, state == MEMORY ? Math.max(0, st.limit - st.memory) : 0, flags));
    }

    private static void remember(ArmPilotLockState st, BlockPos key, Vec3 dir, int kind, long now) {
        ArmBearing mark = st.bearings.remove(key);
        if (mark == null) {
            if (st.bearings.size() == ArmSeekerHudPacket.MAX)
                st.bearings.remove(st.bearings.keySet().iterator().next());
            mark = new ArmBearing();
        }
        mark.see(dir, kind, now);
        st.bearings.put(key.immutable(), mark);
    }

    static void clearPlayer(UUID id) { STATES.remove(id); }
    static void clearAll() { STATES.clear(); }

    /** Only the projectile acknowledged by the successful rack transaction can be linked to this pilot. */
    public static void released(ServerPlayer pilot, BlockPos radar, BlockPos rack, Entity shot,
                                @Nullable ArmPilotLockState cue, long preferredShip, boolean assign) {
        if (shot == null || shot.level() != pilot.level() || shot.isRemoved() || !shot.isAddedToWorld()
                || !com.yourname.radaraddon.AntiRadiationHelper.isArmCapable(shot)) return;
        ServerLevel level = pilot.serverLevel();
        if (assign) {
            boolean bound = false;
            if (cue != null && rack.equals(cue.rack) && cue.lastPoint != null && cue.emitter != null) {
                long age = level.getGameTime() - cue.seenAt;
                if (age >= 0 && age <= EmitterWatch.memoryLimit(shot)) {
                    bound = ArmSeeker.lockMeasured(level, shot, cue.emitter, cue.ship, cue.lastPoint,
                            EmitterWatch.receiving(level, cue.emitter) ? 0 : (int)Math.max(1, age));
                }
            }
            if (!bound) {
                if (preferredShip != 0) shot.getPersistentData().putLong(ArmSeeker.NBT_PREFER_SHIP, preferredShip);
                ArmSeeker.tryAutonomousAcquire(shot);
            }
        }
        ArmFlightHud.track(pilot, radar, rack, shot, cue != null ? cue.kind : 0);
    }

    /** 发射用：HUD 仍在轮询、且该座舱有锁定（含记忆）时返回状态，否则 null。 */
    @Nullable
    public static ArmPilotLockState lockFor(ServerPlayer player, BlockPos radar) {
        if (player == null || radar == null) return null;
        ArmPilotLockState st = STATES.get(player.getUUID());
        if (st == null || st.emitter == null || !radar.equals(st.radar)) return null;
        if (player.level().getGameTime() - st.lastPoll > STALE_TICKS) return null;
        return st;
    }

    private static List<RadiatingEmitterEntry> visible(ServerLevel sl, long own, Vec3 origin, Vec3 axis) {
        double cosMin = Math.cos(Math.toRadians(FOV_DEG));
        List<RadiatingEmitterEntry> out = new ArrayList<>();
        for (RadiatingEmitterEntry e : RadiatingEmitterIndex.all(sl).values()) {
            if (own != 0L && e.shipId() == own) continue;
            if (!EmitterWatch.known(sl, e.pos()) || !EmitterWatch.isRadiating(sl, e.pos())) continue;
            Vec3 to = RadiatingEmitterIndex.worldPos(sl, e.pos()).subtract(origin);
            double d2 = to.lengthSqr();
            if (d2 < 1.0 || d2 > RANGE * RANGE) continue;
            if (to.normalize().dot(axis) < cosMin) continue;
            out.add(e);
        }
        out.sort(Comparator.comparingDouble(e -> -RadiatingEmitterIndex.worldPos(sl, e.pos()).subtract(origin).normalize().dot(axis)));
        return out;
    }

    private static int maintain(ServerLevel sl, ArmPilotLockState st, Vec3 origin, Vec3 axis, long now) {
        if (st.emitter == null) return NONE;
        boolean radiating = EmitterWatch.receiving(sl, st.emitter);
        if (radiating) {
            Vec3 point = RadiatingEmitterIndex.worldPos(sl, st.emitter);
            Vec3 to = point.subtract(origin);
            double d2 = to.lengthSqr();
            if (d2 < 1.0 || d2 > RANGE * RANGE || to.normalize().dot(axis) < Math.cos(Math.toRadians(GIMBAL_DEG))) {
                clear(st);
                return NONE;
            }
            if (st.memory > 0) st.relockedUntil = now + 30;
            st.lastPoint = point;
            st.seenAt = now;
            st.lastDir = to.normalize();
            st.memory = 0;
            return LOCKED;
        }
        // 关机：方向停在最后测得的那一刻（不跟随目标），记忆期内仍可发射
        st.memory = (int)Math.max(0, Math.min(st.limit + 1L, now - st.seenAt));
        if (st.memory > st.limit || st.lastDir == null || st.lastDir.dot(axis) < Math.cos(Math.toRadians(GIMBAL_DEG))) {
            clear(st);
            return NONE;
        }
        return MEMORY;
    }

    private static int autoSelect(ServerLevel sl, ArmPilotLockState st, List<RadiatingEmitterEntry> seen,
                                  Vec3 origin, long now, int currentState) {
        // visible() is sorted by angular distance to the reticle axis, never by range to the aircraft.
        if (seen.isEmpty()) return currentState;
        RadiatingEmitterEntry pick = seen.get(0);
        if (pick.pos().equals(st.emitter)) return currentState;
        if (now >= st.lastSwitch && now - st.lastSwitch < 10L) return currentState;
        st.emitter = pick.pos().immutable();
        st.ship = pick.shipId();
        st.kind = pick.kind().ordinal();
        st.memory = 0;
        st.lastPoint = RadiatingEmitterIndex.worldPos(sl, pick.pos());
        st.seenAt = now;
        st.relockedUntil = 0;
        st.lastDir = st.lastPoint.subtract(origin).normalize();
        st.lastSwitch = now;
        return LOCKED;
    }

    private static void clear(ArmPilotLockState st) {
        st.emitter = null;
        st.ship = 0L;
        st.kind = 0;
        st.memory = 0;
        st.lastDir = null;
        st.lastPoint = null;
        st.relockedUntil = 0;
    }

    /** 按 {@link RadiatingEmitterKind} 序号（不用 enum switch：会生成 $1 内部类）。 */
    private static final String[] KIND_NAMES = {"搜索雷达", "火控雷达", "机载雷达", "干扰源"};

    static String kindName(RadiatingEmitterKind k) {
        int i = k.ordinal();
        return i < KIND_NAMES.length ? KIND_NAMES[i] : k.name();
    }
}
