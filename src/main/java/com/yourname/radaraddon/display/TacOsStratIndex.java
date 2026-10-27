package com.yourname.radaraddon.display;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.SensorDisplayBlockEntity;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.TacOsStratActionPacket;
import com.yourname.radaraddon.network.TacOsStratPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

/**
 * 服务端战略桌：IFF 友舰点 + MOVE 示意。禁止内部类。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class TacOsStratIndex {

    private static final long ORDER_TTL_MS = 180_000L;
    private static final double RANGE = 8192.0;
    private static final ConcurrentHashMap<Integer, ConcurrentHashMap<Long, TacOsStratOrder>> ORDERS =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Integer, float[]> VIEW = new ConcurrentHashMap<>();

    private TacOsStratIndex() {}

    /** 服务端停服（单机退档）：静态表跨存档残留，全部丢弃。见 {@link TacOsServerStopReset}。 */
    public static void clearAll() {
        ORDERS.clear();
        VIEW.clear();
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        if ((server.getTickCount() % 8) != 0) return;
        long now = System.currentTimeMillis();
        expire(now);
        for (ServerLevel level : server.getAllLevels()) {
            if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) continue;
            TacOsDesktopIndex.tickStrat(level, now);
        }
    }

    public static void hello(ServerPlayer player, ServerLevel level, BlockPos display) {
        TacOsStratSnap snap = build(level, display, System.currentTimeMillis());
        if (snap != null) {
            RadarAddonNetwork.sendToClient(player, new TacOsStratPacket(display, snap));
        }
    }

    public static void apply(ServerPlayer player, ServerLevel level, TacOsStratActionPacket p) {
        if (!guard(player, level, p.display)) return;
        long now = System.currentTimeMillis();
        int iff = iffOf(level, p.display);
        if (p.cmd == TacOsStratActionPacket.VIEW) {
            VIEW.put(viewKey(iff, p.display), new float[]{p.camX, p.camZ,
                    Mth.clamp(p.pxPerBlock, 0.008f, 8f)});
            broadcast(level, p.display, build(level, p.display, now));
            return;
        }
        if (p.cmd == TacOsStratActionPacket.CLEAR) {
            ConcurrentHashMap<Long, TacOsStratOrder> map = ORDERS.get(iffKey(iff, p.display));
            if (map != null) map.remove(p.shipId);
            broadcast(level, p.display, build(level, p.display, now));
            return;
        }
        if (p.cmd != TacOsStratActionPacket.ORDER || p.shipId == 0L) return;
        Object ship = VS2ReflectionHelper.getShipById(level, p.shipId);
        Vec3 pos = ship != null ? VS2ReflectionHelper.getShipPos(ship) : null;
        int fx = pos != null ? Mth.floor(pos.x) : p.destX;
        int fz = pos != null ? Mth.floor(pos.z) : p.destZ;
        String by = player.getGameProfile().getName();
        if (by != null && by.length() > 16) by = by.substring(0, 16);
        ORDERS.computeIfAbsent(iffKey(iff, p.display), k -> new ConcurrentHashMap<>())
                .put(p.shipId, new TacOsStratOrder(p.shipId, fx, fz, p.destX, p.destZ, by, now + ORDER_TTL_MS));
        broadcastSameIff(level, p.display, iff, now);
    }

    public static void sync(ServerLevel level, BlockPos display, long now) {
        TacOsStratSnap snap = build(level, display, now);
        if (snap != null) broadcast(level, display, snap);
    }

    @Nullable
    private static TacOsStratSnap build(ServerLevel level, BlockPos display, long now) {
        if (level == null || display == null) return null;
        if (!VS2ReflectionHelper.isVS2Present()) return null;
        Object own = VS2ReflectionHelper.getShipManagingPos(level, display);
        long ownId = own != null ? VS2ReflectionHelper.getShipId(own) : 0L;
        int iff = ownId > 0 ? IffRegistry.get(level, ownId) : 0;
        Vec3 ownPos = own != null ? VS2ReflectionHelper.getShipPos(own) : Vec3.atCenterOf(display);
        if (ownPos == null) ownPos = Vec3.atCenterOf(display);

        TacOsStratSnap snap = new TacOsStratSnap();
        snap.iffCode = iff;
        snap.ownShip = ownId;
        float[] view = VIEW.get(viewKey(iff, display));
        if (view != null) {
            snap.camX = view[0];
            snap.camZ = view[1];
            snap.pxPerBlock = view[2];
        } else {
            snap.camX = (float) ownPos.x;
            snap.camZ = (float) ownPos.z;
            snap.pxPerBlock = TacOsStratSnap.DEFAULT_PPB;
        }

        List<TacOsStratShip> ships = new ArrayList<>(12);
        addShip(ships, own, ownPos, true);
        for (Object ship : VS2ReflectionHelper.getAllShips(level)) {
            if (ships.size() >= TacOsStratSnap.MAX_SHIPS) break;
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id <= 0 || id == ownId) continue;
            if (iff == 0 || !IffRegistry.isFriend(level, ownId, id)) continue;
            Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
            if (pos == null) continue;
            if (pos.distanceToSqr(ownPos) > RANGE * RANGE) continue;
            addShip(ships, ship, pos, false);
        }
        snap.ships = ships;

        List<TacOsStratOrder> orders = new ArrayList<>(8);
        ConcurrentHashMap<Long, TacOsStratOrder> map = ORDERS.get(iffKey(iff, display));
        if (map != null) {
            for (TacOsStratOrder o : map.values()) {
                if (o == null || now > o.untilMs) continue;
                orders.add(o);
                if (orders.size() >= TacOsStratSnap.MAX_ORDERS) break;
            }
        }
        snap.orders = orders;
        return snap;
    }

    private static void addShip(List<TacOsStratShip> out, Object ship, Vec3 pos, boolean own) {
        if (ship == null || pos == null) return;
        long id = VS2ReflectionHelper.getShipId(ship);
        if (id <= 0) return;
        Vec3 fwd = VS2ReflectionHelper.getShipForward(ship);
        float yaw = 0f;
        if (fwd != null && fwd.lengthSqr() > 1e-6) {
            yaw = (float) Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
        }
        float span = 16f;
        AABB box = VS2ReflectionHelper.getShipAABB(ship);
        if (box != null) {
            span = (float) Math.max(8.0, Math.max(box.getXsize(), box.getZsize()));
        }
        String name = VS2ReflectionHelper.getShipSlug(ship);
        if (name == null || name.isBlank()) name = own ? "OWN" : "FND";
        if (name.length() > 16) name = name.substring(0, 16);
        out.add(new TacOsStratShip(id, (float) pos.x, (float) pos.y, (float) pos.z, yaw, span, name, own));
    }

    private static void expire(long now) {
        for (ConcurrentHashMap<Long, TacOsStratOrder> map : ORDERS.values()) {
            Iterator<Map.Entry<Long, TacOsStratOrder>> it = map.entrySet().iterator();
            while (it.hasNext()) {
                TacOsStratOrder o = it.next().getValue();
                if (o == null || now > o.untilMs) it.remove();
            }
        }
    }

    private static void broadcast(ServerLevel level, BlockPos display, TacOsStratSnap snap) {
        if (level == null || display == null || snap == null) return;
        TacOsStratPacket pkt = new TacOsStratPacket(display, snap);
        for (ServerPlayer p : level.players()) {
            if (p == null) continue;
            if (!NetworkGuards.isPlayerNear(p, level, display, NetworkGuards.SENSOR_WATCH_RANGE)) continue;
            RadarAddonNetwork.sendToClient(p, pkt);
        }
    }

    private static void broadcastSameIff(ServerLevel level, BlockPos origin, int iff, long now) {
        broadcast(level, origin, build(level, origin, now));
        Map<BlockPos, TacOsDesktopSnap> desks = TacOsDesktopIndex.desksOf(level);
        if (desks == null || iff == 0) return;
        for (BlockPos pos : desks.keySet()) {
            if (pos.equals(origin)) continue;
            if (iffOf(level, pos) != iff) continue;
            if (!TacOsDesktopIndex.hasOpenApp(desks.get(pos), TacOsStratSnap.APP)) continue;
            broadcast(level, pos, build(level, pos, now));
        }
    }

    private static int iffOf(ServerLevel level, BlockPos display) {
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, display);
        long id = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        return id > 0 ? IffRegistry.get(level, id) : 0;
    }

    private static int iffKey(int iff, BlockPos display) {
        return iff != 0 ? iff : (display == null ? 0 : display.hashCode());
    }

    private static int viewKey(int iff, BlockPos display) {
        return iffKey(iff, display);
    }

    private static boolean guard(ServerPlayer player, ServerLevel level, BlockPos display) {
        if (player == null || level == null || display == null) return false;
        if (!NetworkGuards.requireNearBlock(player, display, NetworkGuards.SENSOR_WATCH_RANGE)) return false;
        if (!(level.getBlockEntity(display) instanceof SensorDisplayBlockEntity be)) return false;
        SensorDisplayBlockEntity master = be.resolveMaster();
        return master != null && master.getBlockPos().equals(display);
    }
}
