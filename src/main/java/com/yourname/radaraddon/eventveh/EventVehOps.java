package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.combat.ShipLostReason;
import com.yourname.radaraddon.eventveh.net.EventVehActionPacket;
import com.yourname.radaraddon.eventveh.net.EventVehEntryView;
import com.yourname.radaraddon.eventveh.net.EventVehNetwork;
import com.yourname.radaraddon.eventveh.net.EventVehStatePacket;
import com.yourname.radaraddon.eventveh.net.EventVehStateView;
import com.yourname.radaraddon.vs2.ShipPresence;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * PL-010 活动载具服务端操作：VMod 蓝图采集、库/绑定、召唤区、召唤（单实例）、超距判定删实例 + 冷却、清理、状态同步。
 * 只在服务端主线程调用；每个请求复核权限、开关、绑定、区域、冷却与速率。
 * 用户 11-03 定：不做防复制（不剥空、拆块照常掉落、船坞/回收/保险照常）；死亡事件不触发任何事。
 * 查船/坐标变换只走 {@link VsPhysics}；删船走 {@link VS2ShipOps#deleteShipConfirmed}。
 */
public final class EventVehOps {

    /** 蓝图存取层（接口，后续可换实现）。 */
    public static final EventVehBackend BACKEND = new EventVehVModBackend();

    private static final Map<UUID, Long> LAST_ACTION = new HashMap<>();
    /** 状态查询/开面板的轻量限速（界面每 2 s 自动刷新一次）。 */
    private static final Map<UUID, Long> LAST_QUERY = new HashMap<>();
    private static final long QUERY_MS = 200L;
    /** VMod 异步进行中：玩家 → 开始时刻（每人同时只允许一个采集/召唤）。 */
    private static final Map<UUID, Long> PENDING = new HashMap<>();
    private static final UUID ZERO = new UUID(0, 0);

    private EventVehOps() {}

    // ------------------------------------------------------------------ 入口

    public static void handle(ServerPlayer p, EventVehActionPacket pkt) {
        if (p == null || pkt == null || pkt.action == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(p.serverLevel())) return;
        if (com.yourname.radaraddon.eventplatform.EventPlatform.active(p.server)
                && pkt.action != EventVehAction.REQUEST_STATE) {
            tell(p, "当前对抗活动已接管，请使用 /event");
            return;
        }
        boolean op = isOp(p);
        if (pkt.action.opOnly && !op) {
            tell(p, "§c只有 OP 可以执行该操作");
            return;
        }
        MinecraftServer server = p.server;
        EventVehSavedData d = EventVehSavedData.get(server);
        long now = System.currentTimeMillis();
        boolean cheap = pkt.action == EventVehAction.REQUEST_STATE || pkt.action == EventVehAction.OPEN_PANEL;
        if (cheap) {
            Long lq = LAST_QUERY.get(p.getUUID());
            if (lq != null && now - lq < QUERY_MS && now >= lq) return;
            LAST_QUERY.put(p.getUUID(), now);
        } else {
            Long last = LAST_ACTION.get(p.getUUID());
            if (last != null && !EventVehRules.rateOk(last, now)) {
                tell(p, "§e操作太快，请稍候");
                return;
            }
            LAST_ACTION.put(p.getUUID(), now);
        }
        String msg = null;
        boolean broadcast = false;
        int open = 0;
        switch (pkt.action) {
            case REQUEST_STATE -> {
                if (pkt.arg == 1) {
                    com.yourname.radaraddon.eventplatform.EventPlatform.shortcut(p);
                    return;
                }
                if (pkt.arg == 3 && op && !com.yourname.radaraddon.eventplatform.EventPlatform.active(server)) open = 1;
            }
            case OPEN_PANEL -> {
                String why = EventVehRules.canUse(d.enabled, d.nonOpAllowed, op);
                if (why != null) msg = "§c" + why;
                else open = 2;
            }
            case SUMMON -> msg = summon(p, d, pkt.entry, now);
            case RECALL -> msg = recall(p, d);
            case CAPTURE -> msg = capture(p, d, pkt.shipId, pkt.text, now);
            case RENAME -> msg = rename(d, pkt.entry, pkt.text);
            case DELETE -> msg = delete(server, d, pkt.entry);
            case BIND -> msg = bind(d, pkt.entry, pkt.text, true);
            case UNBIND -> msg = bind(d, pkt.entry, pkt.text, false);
            case SET_ZONE_HERE -> msg = setZoneHere(p, d, pkt.arg);
            case CLEAR_ZONE -> msg = clearZone(d, pkt.arg);
            case SET_ANCHOR -> msg = setAnchor(p, d, pkt.shipId);
            case CLEAR_ANCHOR -> {
                d.anchorShipId = 0L;
                d.anchorDim = "";
                d.anchorName = "";
                d.setDirty();
                msg = "§a已清除锚定船";
            }
            case SET_ENABLED -> { d.setEnabled(pkt.arg != 0); broadcast = true; msg = "§a活动" + (d.enabled ? "已开启" : "已关闭"); }
            case SET_NON_OP -> { d.nonOpAllowed = pkt.arg != 0; d.setDirty(); broadcast = true; msg = "§a非 OP " + (d.nonOpAllowed ? "可用" : "不可用"); }
            case SET_CAPTURE_MODE -> {
                if (!d.enabled && pkt.arg != 0) msg = "§c请先开启活动，再开启采集模式";
                else {
                    d.captureMode = pkt.arg != 0;
                    d.setDirty();
                    broadcast = true;
                    msg = "§a采集模式" + (d.captureMode ? "开" : "关");
                }
            }
            case SET_COOLDOWN -> { d.cooldownSec = EventVehRules.clampCooldown(pkt.arg); d.setDirty(); msg = "§a复活冷却 " + d.cooldownSec + " 秒"; }
            case SET_LEASH -> { d.leashBlocks = EventVehRules.clampLeash(pkt.arg); d.setDirty(); msg = "§a超距判定 " + d.leashBlocks + " 格"; }
            case CLEAR_ALL_LIVE -> msg = clearAllLive(server, d);
        }
        if (msg != null) tell(p, msg);
        if (broadcast) broadcastState(server);
        else sendState(p, open);
        if (pkt.action.opOnly && !broadcast) syncOps(server, p);
    }

    public static boolean isOp(ServerPlayer p) {
        return p != null && p.hasPermissions(EventVehRules.OP_LEVEL);
    }

    // ------------------------------------------------------------------ 采集（VMod）

    static String capture(ServerPlayer p, EventVehSavedData d, long shipId, String rawName, long now) {
        String why = EventVehRules.canCapture(d.enabled, d.captureMode, isOp(p));
        if (why != null) return "§c" + why;
        String backend = BACKEND.unavailableReason();
        if (backend != null) return "§c" + backend;
        if (d.entries.size() >= EventVehRules.MAX_ENTRIES) return "§c活动库已满（" + EventVehRules.MAX_ENTRIES + "）";
        if (pending(p.getUUID(), now)) return "§e上一个采集/召唤还在进行";
        ServerLevel level = p.serverLevel();
        Object ship = verifyAimedShip(p, level, shipId);
        if (ship == null) return "§c准星没有对准该船（或距离超过 " + (int) EventVehRules.CAPTURE_RANGE + " 格）";
        String name0 = EventVehRules.sanitizeName(rawName);
        if (name0 == null) name0 = EventVehRules.sanitizeName(VsPhysics.shipName(ship));
        if (name0 == null) name0 = "活动载具#" + shipId;
        final String name = name0;
        Vec3 ax = VsPhysics.directionToWorld(ship, new Vec3(1, 0, 0), false);
        final double shipYaw = ax == null ? 0.0 : EventVehRules.yawOf(ax.x, ax.z);
        Vec3 look = p.getViewVector(1.0f);
        final double opYaw = EventVehRules.yawOf(look.x, look.z);
        final UUID who = p.getUUID();
        final String by = p.getGameProfile().getName();
        final MinecraftServer server = p.server;
        PENDING.put(who, now);
        String err = BACKEND.capture(level, ship, res -> server.execute(() -> {
            PENDING.remove(who);
            ServerPlayer op = server.getPlayerList().getPlayer(who);
            String denied = EventVehRules.canCapture(d.enabled, d.captureMode, isOp(op));
            String m = denied == null ? finishCapture(server, res, name, shipYaw, opYaw, by) : "§c" + denied;
            if (op != null) {
                tell(op, m);
                sendState(op, 0);
            }
        }));
        if (err != null) {
            PENDING.remove(who);
            return "§c" + err;
        }
        return "§7正在用 VMod 采集「" + name + "」…";
    }

    private static String finishCapture(MinecraftServer server, EventVehSchem res, String name, double shipYaw,
                                        double opYaw, String by) {
        if (res == null || res.error != null || res.data == null) return "§c采集失败：" + (res == null ? "无结果" : res.error);
        EventVehSavedData d = EventVehSavedData.get(server);
        if (d.entries.size() >= EventVehRules.MAX_ENTRIES) return "§c活动库已满";
        UUID id = UUID.randomUUID();
        String err = EventVehLibrary.write(server, id, res.data);
        if (err != null) return "§c" + err;
        EventVehEntry e = new EventVehEntry();
        e.id = id;
        e.name = name;
        e.ships = res.ships;
        e.hx = res.hx;
        e.hy = res.hy;
        e.hz = res.hz;
        e.shipYaw = shipYaw;
        e.opYaw = opYaw;
        e.createdBy = by;
        e.createdAt = System.currentTimeMillis();
        d.entries.put(id, e);
        d.setDirty();
        RadarAddonMod.LOGGER.info("[EventVeh] captured '{}' ({} ships, {} bytes) by {}", name, e.ships, res.data.length, by);
        return "§a已保存活动载具「" + name + "」 " + e.ships + " 船 " + e.sizeX() + "×" + e.sizeY() + "×" + e.sizeZ()
                + "（" + (res.data.length / 1024) + " KiB）";
    }

    /** 服务端复核：客户端报的船必须在本维、在视线射线上（或玩家就在船盒里），≤ CAPTURE_RANGE。 */
    static Object verifyAimedShip(ServerPlayer p, ServerLevel level, long shipId) {
        if (shipId <= 0L) return null;
        Object ship = VsPhysics.shipById(level, shipId);
        if (ship == null || !VsPhysics.isShipInDimension(level, ship)) return null;
        Vec3 eye = p.getEyePosition();
        AABB box = VsPhysics.worldBounds(ship);
        if (box != null && box.inflate(4.0).contains(eye)) return ship;
        Vec3 end = eye.add(p.getViewVector(1.0f).scale(EventVehRules.CAPTURE_RANGE));
        for (Object s : VsPhysics.rayShips(level, eye, end)) {
            if (VsPhysics.shipId(s) == shipId) return ship;
        }
        return null;
    }

    // ------------------------------------------------------------------ 库 / 绑定

    static String rename(EventVehSavedData d, UUID entry, String raw) {
        EventVehEntry e = d.entries.get(entry);
        if (e == null) return "§c找不到该载具";
        String n = EventVehRules.sanitizeName(raw);
        if (n == null) return "§c名字不能为空";
        e.name = n;
        d.setDirty();
        return "§a已改名为「" + n + "」";
    }

    static String delete(MinecraftServer server, EventVehSavedData d, UUID entry) {
        EventVehEntry e = d.entries.remove(entry);
        if (e == null) return "§c找不到该载具";
        EventVehLibrary.delete(server, entry);
        d.setDirty();
        return "§a已删除「" + e.name + "」（在场实例照旧，超距/收回时清除）";
    }

    static String bind(EventVehSavedData d, UUID entry, String rawPlayer, boolean add) {
        EventVehEntry e = d.entries.get(entry);
        if (e == null) return "§c找不到该载具";
        String who = EventVehRules.normPlayer(rawPlayer);
        if (who == null) return "§c玩家名不合法（3–16 位字母数字下划线）";
        if (add) {
            if (e.bound.contains(who)) return "§e" + who + " 已绑定";
            if (e.bound.size() >= EventVehRules.MAX_BINDS) return "§c每辆最多绑定 " + EventVehRules.MAX_BINDS + " 人";
            e.bound.add(who);
            d.setDirty();
            return "§a「" + e.name + "」已绑定给 " + who;
        }
        if (!e.bound.remove(who)) return "§e" + who + " 未绑定该载具";
        d.setDirty();
        return "§a已解绑 " + who;
    }

    // ------------------------------------------------------------------ 召唤区

    static String setZoneHere(ServerPlayer p, EventVehSavedData d, int slot) {
        if (slot < 0 || slot >= EventVehRules.FIXED_ZONES) return "§c区号无效";
        EventVehZone z = new EventVehZone();
        z.set = true;
        z.dim = dimKey(p.serverLevel());
        z.cx = p.chunkPosition().x;
        z.cz = p.chunkPosition().z;
        d.zones[slot] = z;
        d.setDirty();
        return "§a固定区 " + (slot + 1) + " = 区块 " + z.cx + "," + z.cz + " 为中心 5×5（" + z.dim + "）";
    }

    static String clearZone(EventVehSavedData d, int slot) {
        if (slot < 0 || slot >= EventVehRules.FIXED_ZONES) return "§c区号无效";
        d.zones[slot] = new EventVehZone();
        d.setDirty();
        return "§a已清除固定区 " + (slot + 1);
    }

    static String setAnchor(ServerPlayer p, EventVehSavedData d, long shipId) {
        ServerLevel level = p.serverLevel();
        Object ship = verifyAimedShip(p, level, shipId);
        if (ship == null) return "§c准星没有对准该船";
        if (EventVehIndex.isEventShip(shipId)) return "§c活动实例不能做锚定船（超距删车会把区一起删掉）";
        d.anchorShipId = shipId;
        d.anchorDim = dimKey(level);
        String n = VsPhysics.shipName(ship);
        d.anchorName = n == null || n.isBlank() ? ("#" + shipId) : clip(n, 32);
        d.setDirty();
        return "§a锚定船 = 「" + d.anchorName + "」 #" + shipId + "：以它为中心 5×5 区块、包围盒上下各 32 格内可召唤";
    }

    /** 玩家所在召唤区说明；不在任何区返回 null。 */
    static String zoneOf(ServerPlayer p, EventVehSavedData d) {
        ServerLevel level = p.serverLevel();
        String dim = dimKey(level);
        int cx = p.chunkPosition().x, cz = p.chunkPosition().z;
        for (int i = 0; i < d.zones.length; i++) {
            if (d.zones[i].contains(dim, cx, cz)) return "固定区 " + (i + 1);
        }
        if (d.anchorShipId > 0L && dim.equals(d.anchorDim)) {
            Object ship = VsPhysics.shipById(level, d.anchorShipId);
            if (ship != null) {
                Vec3 local = VsPhysics.pointToLocal(ship, p.position(), false);
                AABB box = VsPhysics.localBounds(ship);
                if (local != null && box != null && EventVehRules.inAnchorZone(local.x, local.y, local.z,
                        new double[]{box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ})) {
                    return "锚定船「" + d.anchorName + "」";
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ 召唤 / 收回

    static String summon(ServerPlayer p, EventVehSavedData d, UUID entryId, long now) {
        boolean op = isOp(p);
        String why = EventVehRules.canUse(d.enabled, d.nonOpAllowed, op);
        if (why != null) return "§c" + why;
        String backend = BACKEND.unavailableReason();
        if (backend != null) return "§c" + backend;
        EventVehEntry e = d.entries.get(entryId);
        if (e == null) return "§c找不到该载具";
        String me = p.getGameProfile().getName().toLowerCase(Locale.ROOT);
        if (!op && !e.isBound(me)) return "§c该载具没有绑定给你";
        long left = d.cooldownLeftMs(p.getUUID(), now);
        if (!op && left > 0L) return "§c复活冷却中，还剩 " + ((left + 999L) / 1000L) + " 秒";
        long gap = EventVehRules.summonGapLeftMs(d.lastSummon.getOrDefault(p.getUUID(), 0L), now);
        if (gap > 0L) return "§e召唤太频繁，" + ((gap + 999L) / 1000L) + " 秒后再试";
        if (pending(p.getUUID(), now)) return "§e上一个召唤还在进行";
        String zone = zoneOf(p, d);
        if (zone == null) return "§c不在召唤区内（固定区 5×5 区块或锚定船周围）";
        byte[] data = EventVehLibrary.read(p.server, e.id);
        if (data == null) return "§c蓝图文件缺失或损坏";
        EventVehSchem info = BACKEND.inspect(data);
        if (info.error != null) return "§c" + info.error;

        ServerLevel level = p.serverLevel();
        Vec3 look = p.getViewVector(1.0f);
        double[] c = EventVehRules.summonCenter(p.getX(), p.getY(), p.getZ(), look.x, look.z, info.hx, info.hy, info.hz);
        double[] box = EventVehRules.summonBox(c, info.hx, info.hy, info.hz);
        EventVehLive old = d.live.get(p.getUUID());
        Set<Long> exclude = new java.util.HashSet<>();
        if (old != null) exclude.addAll(old.ships);
        String blocked = checkSpace(level, p, box, exclude);
        if (blocked != null) return "§c召唤位置不够：" + blocked;

        // 单实例：主动召唤新车先删旧车（不起冷却）；删不掉就不放新车
        if (old != null) {
            if (!deleteLive(p.server, old)) return "§c旧活动载具删除失败，暂不能召唤新车";
            d.removeLive(p.getUUID());
        }
        double yaw = EventVehRules.spawnYaw(e.shipYaw, e.opYaw, EventVehRules.yawOf(look.x, look.z));
        final UUID who = p.getUUID();
        final String whoName = p.getGameProfile().getName();
        final String dim = dimKey(level);
        final UUID entry = e.id;
        final String vname = e.name;
        final MinecraftServer server = p.server;
        PENDING.put(who, now);
        d.lastSummon.put(who, now);
        String err = BACKEND.spawn(level, data, new Vec3(c[0], c[1], c[2]), yaw, ids -> server.execute(() -> {
            PENDING.remove(who);
            ServerPlayer pl = server.getPlayerList().getPlayer(who);
            String m = finishSummon(server, who, whoName, dim, entry, vname, ids, zone);
            if (pl != null) {
                tell(pl, m);
                sendState(pl, 0);
            }
        }));
        if (err != null) {
            PENDING.remove(who);
            return "§c" + err;
        }
        return "§7正在召唤「" + e.name + "」…";
    }

    private static String finishSummon(MinecraftServer server, UUID who, String whoName, String dim, UUID entry,
                                       String vname, List<Long> ids, String zone) {
        if (ids == null || ids.isEmpty()) return "§c放出失败（VMod 未返回船）";
        EventVehSavedData d = EventVehSavedData.get(server);
        EventVehLive l = new EventVehLive();
        l.player = who;
        l.playerName = whoName;
        l.entryId = entry;
        l.dim = dim;
        l.ships.addAll(ids);
        // 异步期间又出现了一辆（PENDING 拦着，正常不会发生）：保守删旧
        EventVehLive prev = d.live.get(who);
        if (prev != null && deleteLive(server, prev)) d.removeLive(who);
        d.putLive(l);
        ServerLevel level = levelFor(server, dim);
        Object main = level == null ? null : VsPhysics.shipById(level, ids.get(0));
        if (main != null) VS2ShipOps.renameShip(main, vname);
        RadarAddonMod.LOGGER.info("[EventVeh] {} summoned '{}' ships={} ({})", whoName, vname, ids, zone);
        return "§a已召唤「" + vname + "」 #" + ids.get(0) + "（" + zone + "）";
    }

    /**
     * 空位检查（保守盒）：盒内世界方块须已加载且为空气/可替换/流体；盒内无玩家；与他船按船本地体素逐格查。
     * exclude = 将被替换的旧实例。盒过大（&gt; 2M 格）只查玩家与他船包围盒。
     */
    static String checkSpace(ServerLevel level, ServerPlayer self, double[] b, Set<Long> exclude) {
        int x0 = (int) Math.floor(b[0]), y0 = (int) Math.floor(b[1]), z0 = (int) Math.floor(b[2]);
        int x1 = (int) Math.ceil(b[3]) - 1, y1 = (int) Math.ceil(b[4]) - 1, z1 = (int) Math.ceil(b[5]) - 1;
        if (y0 < level.getMinBuildHeight() || y1 >= level.getMaxBuildHeight()) return "超出建筑高度";
        AABB box = new AABB(b[0], b[1], b[2], b[3], b[4], b[5]);
        for (ServerPlayer other : level.players()) {
            if (other.getBoundingBox().intersects(box)) {
                return other == self ? "你站在出生位置里，请后退" : ("有玩家 " + other.getGameProfile().getName() + " 在出生位置");
            }
        }
        long cells = (long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1);
        boolean voxel = cells <= 2_000_000L;
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        if (voxel) {
            for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) for (int z = z0; z <= z1; z++) {
                q.set(x, y, z);
                if (!level.isLoaded(q)) return "区块未加载 " + q.toShortString();
                BlockState st = level.getBlockState(q);
                if (!(st.isAir() || st.canBeReplaced() || !st.getFluidState().isEmpty())) {
                    return "被方块挡住 " + q.toShortString() + "（" + st.getBlock().getName().getString() + "）";
                }
            }
        }
        for (Object other : VsPhysics.allShips(level)) {
            long oid = VsPhysics.shipId(other);
            if (oid <= 0L || exclude.contains(oid)) continue;
            AABB ob = VsPhysics.worldBounds(other);
            if (ob == null || !ob.intersects(box)) continue;
            String n = VsPhysics.shipName(other);
            String label = "与船「" + (n == null || n.isBlank() ? "#" + oid : n) + "」重叠";
            if (!voxel) return label;
            Level shipLevel = VsPhysics.shipLevel(level, other);
            AABB ov = ob.intersect(box);
            for (int x = (int) Math.floor(ov.minX); x < Math.ceil(ov.maxX); x++)
                for (int y = (int) Math.floor(ov.minY); y < Math.ceil(ov.maxY); y++)
                    for (int z = (int) Math.floor(ov.minZ); z < Math.ceil(ov.maxZ); z++) {
                        Vec3 local = VsPhysics.pointToLocal(other, new Vec3(x + 0.5, y + 0.5, z + 0.5), false);
                        if (local == null) continue;
                        BlockPos lp = BlockPos.containing(local);
                        if (shipLevel.isLoaded(lp) && !shipLevel.getBlockState(lp).isAir()) return label;
                    }
        }
        return null;
    }

    static String recall(ServerPlayer p, EventVehSavedData d) {
        EventVehLive l = d.live.get(p.getUUID());
        if (l == null) return "§e你没有在场的活动载具";
        if (!deleteLive(p.server, l)) return "§c收回失败（船未加载或删除失败），稍后再试";
        d.removeLive(p.getUUID());
        return "§a已收回活动载具";
    }

    static String clearAllLive(MinecraftServer server, EventVehSavedData d) {
        int n = 0;
        for (EventVehLive l : new ArrayList<>(d.live.values())) {
            if (deleteLive(server, l)) {
                d.removeLive(l.player);
                n++;
            }
        }
        return "§a已清除 " + n + " 辆在场活动载具";
    }

    // ------------------------------------------------------------------ 超距判定（用户 11-03 定的"阵亡"）

    /**
     * 每秒：在线玩家与自己实例任一船世界包围盒最近点距离 &gt; leash（或不在同维）→ 删实例 + 起冷却。
     * 离线不判，上线后下一次检查再判。查不到船（未加载/已删）不判，交给 {@link #sweep}。
     */
    public static void checkLeash(MinecraftServer server) {
        EventVehSavedData d = EventVehSavedData.get(server);
        if (d.live.isEmpty()) return;
        long now = System.currentTimeMillis();
        for (EventVehLive l : new ArrayList<>(d.live.values())) {
            ServerPlayer p = server.getPlayerList().getPlayer(l.player);
            boolean online = p != null;
            boolean sameDim = online && dimKey(p.serverLevel()).equals(l.dim);
            double dist = -1.0;
            if (sameDim) {
                ServerLevel level = p.serverLevel();
                for (Long id : l.ships) {
                    Object s = id == null ? null : VsPhysics.shipById(level, id);
                    AABB b = s == null ? null : VsPhysics.worldBounds(s);
                    if (b == null) continue;
                    double dd = EventVehRules.distToBox(p.getX(), p.getY(), p.getZ(),
                            new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ});
                    if (dd >= 0.0 && (dist < 0.0 || dd < dist)) dist = dd;
                }
            }
            if (!EventVehRules.leashBroken(online, sameDim, dist, d.leashBlocks)) continue;
            if (!deleteLive(server, l)) continue;
            d.removeLive(l.player);
            d.cooldownUntil.put(l.player, EventVehRules.extendCooldown(d.cooldownUntil.getOrDefault(l.player, 0L), now, d.cooldownSec));
            d.setDirty();
            RadarAddonMod.LOGGER.info("[EventVeh] {} left instance (dist={} sameDim={}); removed, cooldown {}s",
                    l.playerName, dist < 0 ? "?" : String.format(Locale.ROOT, "%.0f", dist), sameDim, d.cooldownSec);
            tell(p, "§e离开活动载具超过 " + d.leashBlocks + " 格，载具已回收"
                    + (d.cooldownSec > 0 ? "；" + d.cooldownSec + " 秒后可在召唤区再召唤" : "；可在召唤区再召唤"));
            sendState(p, 0);
        }
    }

    // ------------------------------------------------------------------ 删实例

    /** 删实例全部船；任一删失败返回 false（登记保留，下次再试）。船已不存在算成功。 */
    static boolean deleteLive(MinecraftServer server, EventVehLive l) {
        if (server == null || l == null) return false;
        ServerLevel level = levelFor(server, l.dim);
        if (level == null) return false;
        boolean ok = true;
        for (Long id : l.ships) {
            Object s = id == null ? null : VsPhysics.shipById(level, id);
            if (s != null && !VS2ShipOps.deleteShipConfirmed(level, s, ShipLostReason.DELETED_BY_SHIPYARD)) {
                RadarAddonMod.LOGGER.warn("[EventVeh] delete instance ship #{} of {} failed", id, l.playerName);
                ok = false;
            }
        }
        return ok;
    }

    // ------------------------------------------------------------------ 维护

    /** 每 10 s：删掉船已全部不存在的实例登记（VS 船表确认 ABSENT 才删，查不清不动）；清超时的异步请求。 */
    public static void sweep(MinecraftServer server) {
        if (server == null) return;
        long now = System.currentTimeMillis();
        PENDING.entrySet().removeIf(en -> now - en.getValue() > EventVehRules.PENDING_TIMEOUT_MS || now < en.getValue());
        EventVehSavedData d = EventVehSavedData.get(server);
        for (EventVehLive l : new ArrayList<>(d.live.values())) {
            boolean anyLeft = false;
            for (Long id : l.ships) {
                if (VS2ShipOps.shipPresence(server, id) != ShipPresence.ABSENT) { anyLeft = true; break; }
            }
            if (!anyLeft) {
                d.removeLive(l.player);
                RadarAddonMod.LOGGER.info("[EventVeh] swept stale instance of {}", l.playerName);
            }
        }
    }

    public static void onServerStopped() {
        EventVehIndex.clear();
        LAST_ACTION.clear();
        LAST_QUERY.clear();
        PENDING.clear();
    }

    public static void forget(UUID player) {
        if (player != null) {
            LAST_ACTION.remove(player);
            LAST_QUERY.remove(player);
        }
    }

    public static boolean pendingOperation() { return !PENDING.isEmpty(); }

    private static boolean pending(UUID who, long now) {
        Long t = PENDING.get(who);
        return t != null && now - t <= EventVehRules.PENDING_TIMEOUT_MS && now >= t;
    }

    // ------------------------------------------------------------------ 状态同步

    public static EventVehStateView buildState(ServerPlayer p, int open) {
        EventVehSavedData d = EventVehSavedData.get(p.server);
        boolean op = isOp(p);
        long now = System.currentTimeMillis();
        EventVehStateView s = new EventVehStateView();
        s.open = open;
        s.isOp = op;
        s.canUse = EventVehRules.canUse(d.enabled, d.nonOpAllowed, op) == null;
        s.enabled = d.enabled;
        s.nonOpAllowed = d.nonOpAllowed;
        s.captureMode = d.enabled && d.captureMode;
        s.cooldownSec = d.cooldownSec;
        s.leashBlocks = d.leashBlocks;
        String backend = BACKEND.unavailableReason();
        s.backend = backend == null ? "" : backend;
        for (int i = 0; i < EventVehRules.FIXED_ZONES; i++) {
            EventVehZone z = d.zones[i];
            s.zoneSet[i] = z.set;
            s.zoneText[i] = z.set ? ("区块 " + z.cx + "," + z.cz + " · " + shortDim(z.dim)) : "未设置";
        }
        s.anchorShipId = d.anchorShipId;
        s.anchorText = d.anchorShipId > 0L ? ("「" + d.anchorName + "」 #" + d.anchorShipId + " · " + shortDim(d.anchorDim)) : "未设置";
        String me = p.getGameProfile().getName().toLowerCase(Locale.ROOT);
        EventVehLive l = d.live.get(p.getUUID());
        for (EventVehEntry e : d.entries.values()) {
            boolean mine = e.isBound(me);
            if (!op && !mine) continue;
            EventVehEntryView v = new EventVehEntryView();
            v.id = e.id;
            v.name = e.name;
            v.ships = e.ships;
            v.sizeX = e.sizeX();
            v.sizeY = e.sizeY();
            v.sizeZ = e.sizeZ();
            v.mine = mine;
            v.live = l != null && e.id.equals(l.entryId);
            if (op) v.bound.addAll(e.bound);
            s.entries.add(v);
            if (s.entries.size() >= EventVehRules.MAX_ENTRIES) break;
        }
        s.cooldownLeftMs = d.cooldownLeftMs(p.getUUID(), now);
        s.liveShipId = l == null || l.ships.isEmpty() ? 0L : l.ships.get(0);
        s.liveEntry = l == null || l.entryId == null ? ZERO : l.entryId;
        String zone = zoneOf(p, d);
        s.inZone = zone != null;
        s.hint = zone == null ? "不在召唤区" : ("在" + zone);
        return s;
    }

    public static void sendState(ServerPlayer p, int open) {
        if (p == null) return;
        EventVehNetwork.sendTo(p, new EventVehStatePacket(buildState(p, open)));
    }

    public static void broadcastState(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) sendState(p, 0);
    }

    /** OP 改了库/区后，其他在线 OP 的管理界面同步刷新。 */
    private static void syncOps(MinecraftServer server, ServerPlayer except) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p != except && isOp(p)) sendState(p, 0);
        }
    }

    // ------------------------------------------------------------------ 工具

    static String dimKey(Level level) {
        return level.dimension().location().toString();
    }

    private static String shortDim(String dim) {
        if (dim == null) return "";
        return dim.startsWith("minecraft:") ? dim.substring("minecraft:".length()) : dim;
    }

    static ServerLevel levelFor(MinecraftServer server, String dim) {
        if (dim == null || dim.isEmpty()) return null;
        for (ServerLevel l : server.getAllLevels()) {
            if (dimKey(l).equals(dim)) return l;
        }
        return null;
    }

    private static String clip(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }

    private static void tell(ServerPlayer p, String msg) {
        if (p != null) p.displayClientMessage(Component.literal("[活动] " + msg), false);
    }
}
