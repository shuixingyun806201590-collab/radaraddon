package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.network.ArmSeekerHudPacket;
import com.yourname.radaraddon.network.ExtNetwork;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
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
        if (!sl.isLoaded(rack) || !LaserPodRackScan.isArmKind(LaserPodRackScan.kindOf(sl.getBlockState(rack)))) return;

        long now = sl.getGameTime();
        ArmPilotLockState st = STATES.computeIfAbsent(player.getUUID(), u -> new ArmPilotLockState());
        if (!radar.equals(st.radar) || !rack.equals(st.rack) || now - st.lastPoll > STALE_TICKS) {
            st.radar = radar.immutable();
            st.rack = rack.immutable();
            clear(st);
        }
        int dt = (int) Math.max(1, Math.min(20, now - st.lastPoll));
        st.lastPoll = now;

        Vec3 origin = RackVsLaunch.opticalOrigin(sl, rack);
        Vec3 axis = RackVsLaunch.seekerBoresight(sl, rack.getX() + 0.5, rack.getY() + 0.5, rack.getZ() + 0.5);
        Object ownShip = VS2ReflectionHelper.getShipManagingPos(sl, rack);
        long own = ownShip != null ? VS2ReflectionHelper.getShipId(ownShip) : 0L;
        List<RadiatingEmitterEntry> seen = visible(sl, own, origin, axis);

        int state = maintain(sl, st, origin, axis, dt);
        if (lockPress) {
            state = cycle(player, st, seen, origin);
        }

        List<RadiatingEmitterEntry> shown = new ArrayList<>();
        for (RadiatingEmitterEntry e : seen) {
            if (st.emitter != null && st.emitter.equals(e.pos())) continue;
            if (shown.size() >= MAX_SHOWN) break;
            shown.add(e);
        }
        float[] dirs = new float[shown.size() * 3];
        byte[] kinds = new byte[shown.size()];
        for (int i = 0; i < shown.size(); i++) {
            Vec3 d = RadiatingEmitterIndex.worldPos(sl, shown.get(i).pos()).subtract(origin).normalize();
            dirs[i * 3] = (float) d.x;
            dirs[i * 3 + 1] = (float) d.y;
            dirs[i * 3 + 2] = (float) d.z;
            kinds[i] = (byte) shown.get(i).kind().ordinal();
        }
        Vec3 ld = st.lastDir != null ? st.lastDir : Vec3.ZERO;
        ExtNetwork.sendToClient(player, new ArmSeekerHudPacket(rack, (float) axis.x, (float) axis.y, (float) axis.z,
                dirs, kinds, state, st.kind, (float) ld.x, (float) ld.y, (float) ld.z));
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
            if (!EmitterWatch.isRadiating(sl, e.pos())) continue;
            Vec3 to = RadiatingEmitterIndex.worldPos(sl, e.pos()).subtract(origin);
            double d2 = to.lengthSqr();
            if (d2 < 1.0 || d2 > RANGE * RANGE) continue;
            if (to.normalize().dot(axis) < cosMin) continue;
            out.add(e);
        }
        out.sort(Comparator.comparingDouble(e -> -RadiatingEmitterIndex.worldPos(sl, e.pos()).subtract(origin).normalize().dot(axis)));
        return out;
    }

    private static int maintain(ServerLevel sl, ArmPilotLockState st, Vec3 origin, Vec3 axis, int dt) {
        if (st.emitter == null) return NONE;
        Vec3 to = RadiatingEmitterIndex.worldPos(sl, st.emitter).subtract(origin);
        double d2 = to.lengthSqr();
        boolean radiating = EmitterWatch.isRadiating(sl, st.emitter);
        if (radiating) {
            if (d2 < 1.0 || d2 > RANGE * RANGE || to.normalize().dot(axis) < Math.cos(Math.toRadians(GIMBAL_DEG))) {
                clear(st);
                return NONE;
            }
            st.lastDir = to.normalize();
            st.memory = 0;
            return LOCKED;
        }
        // 关机：方向停在最后测得的那一刻（不跟随目标），记忆期内仍可发射
        st.memory += dt;
        if (st.memory > EmitterWatch.MEMORY_TICKS || st.lastDir == null || st.lastDir.dot(axis) < Math.cos(Math.toRadians(GIMBAL_DEG))) {
            clear(st);
            return NONE;
        }
        return MEMORY;
    }

    private static int cycle(ServerPlayer player, ArmPilotLockState st, List<RadiatingEmitterEntry> seen, Vec3 origin) {
        if (seen.isEmpty()) {
            boolean had = st.emitter != null;
            clear(st);
            player.displayClientMessage(Component.literal(had ? "§eARM 解锁" : "§e导引头视场内没有辐射源"), true);
            return NONE;
        }
        int idx = -1;
        for (int i = 0; i < seen.size(); i++) {
            if (seen.get(i).pos().equals(st.emitter)) {
                idx = i;
                break;
            }
        }
        RadiatingEmitterEntry pick = seen.get((idx + 1) % seen.size());
        ServerLevel sl = (ServerLevel) player.level();
        st.emitter = pick.pos().immutable();
        st.ship = pick.shipId();
        st.kind = pick.kind().ordinal();
        st.memory = 0;
        st.lastDir = RadiatingEmitterIndex.worldPos(sl, pick.pos()).subtract(origin).normalize();
        player.displayClientMessage(Component.literal("§aARM 锁定 " + kindName(pick.kind())
                + (seen.size() > 1 ? "（" + ((idx + 1) % seen.size() + 1) + "/" + seen.size() + "，再按 K 换下一个）" : "")), true);
        return LOCKED;
    }

    private static void clear(ArmPilotLockState st) {
        st.emitter = null;
        st.ship = 0L;
        st.kind = 0;
        st.memory = 0;
        st.lastDir = null;
    }

    /** 按 {@link RadiatingEmitterKind} 序号（不用 enum switch：会生成 $1 内部类）。 */
    private static final String[] KIND_NAMES = {"搜索雷达", "火控雷达", "机载雷达", "干扰源"};

    static String kindName(RadiatingEmitterKind k) {
        int i = k.ordinal();
        return i < KIND_NAMES.length ? KIND_NAMES[i] : k.name();
    }
}
