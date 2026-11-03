package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.blueprint.AircraftBlueprint;
import com.yourname.radaraddon.blueprint.BlueprintControlCraft;
import com.yourname.radaraddon.blueprint.BlueprintIO;
import com.yourname.radaraddon.combat.ShipLostReason;
import com.yourname.radaraddon.eventveh.net.EventVehActionPacket;
import com.yourname.radaraddon.eventveh.net.EventVehEntryView;
import com.yourname.radaraddon.eventveh.net.EventVehNetwork;
import com.yourname.radaraddon.eventveh.net.EventVehStatePacket;
import com.yourname.radaraddon.eventveh.net.EventVehStateView;
import com.yourname.radaraddon.shipyard.AiDiscardDropCleanup;
import com.yourname.radaraddon.shipyard.BlueprintImportScan;
import com.yourname.radaraddon.shipyard.FullShipIO;
import com.yourname.radaraddon.shipyard.ShipYardCaptureGuard;
import com.yourname.radaraddon.vs2.ShipPresence;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * PL-010 活动载具服务端操作：采集、库/绑定、召唤区、召唤、阵亡删实例 + 冷却、清理、状态同步。
 * 只在服务端主线程调用；每个请求都复核权限、开关、绑定、区域、冷却与速率。
 * 查船/坐标变换只走 {@link VsPhysics}；删船走 {@link VS2ShipOps#deleteShipConfirmed}（含 EW-06 保险钩子）。
 */
public final class EventVehOps {

    private static final Map<UUID, Long> LAST_ACTION = new HashMap<>();
    /** 状态查询/开面板的轻量限速（界面每 2 s 自动刷新一次，人点按钮不受影响）。 */
    private static final Map<UUID, Long> LAST_QUERY = new HashMap<>();
    private static final long QUERY_MS = 200L;
    private static final UUID ZERO = new UUID(0, 0);

    private EventVehOps() {}

    // ------------------------------------------------------------------ 入口

    public static void handle(ServerPlayer p, EventVehActionPacket pkt) {
        if (p == null || pkt == null || pkt.action == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(p.serverLevel())) return;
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
            case REQUEST_STATE -> open = pkt.arg == 1 && op ? 1 : 0;
            case OPEN_PANEL -> {
                String why = EventVehRules.canUse(d.enabled, d.nonOpAllowed, op);
                if (why != null && !op) msg = "§c" + why;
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
            case SET_ENABLED -> { d.enabled = pkt.arg != 0; d.setDirty(); broadcast = true; msg = "§a活动" + (d.enabled ? "已开启" : "已关闭"); }
            case SET_NON_OP -> { d.nonOpAllowed = pkt.arg != 0; d.setDirty(); broadcast = true; msg = "§a非 OP " + (d.nonOpAllowed ? "可用" : "不可用"); }
            case SET_CAPTURE_MODE -> { d.captureMode = pkt.arg != 0; d.setDirty(); broadcast = true; msg = "§a采集模式" + (d.captureMode ? "开" : "关"); }
            case SET_PVP_ONLY -> { d.pvpOnly = pkt.arg != 0; d.setDirty(); msg = "§a阵亡计数：" + (d.pvpOnly ? "只算被玩家击杀" : "任何死亡"); }
            case SET_KEEP_ITEMS -> { d.keepItems = pkt.arg != 0; d.setDirty(); msg = d.keepItems ? "§e刷出将保留容器/弹药（注意：等于免费发放）" : "§a刷出剥空容器/弹药"; }
            case SET_COOLDOWN -> { d.cooldownSec = EventVehRules.clampCooldown(pkt.arg); d.setDirty(); msg = "§a复活冷却 " + d.cooldownSec + " 秒"; }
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

    // ------------------------------------------------------------------ 采集

    static String capture(ServerPlayer p, EventVehSavedData d, long shipId, String rawName, long now) {
        String why = EventVehRules.canCapture(d.captureMode, isOp(p));
        if (why != null) return "§c" + why;
        if (d.entries.size() >= EventVehRules.MAX_ENTRIES) return "§c活动库已满（" + EventVehRules.MAX_ENTRIES + "）";
        ServerLevel level = p.serverLevel();
        Object ship = verifyAimedShip(p, level, shipId);
        if (ship == null) return "§c准星没有对准该船（或距离超过 " + (int) EventVehRules.CAPTURE_RANGE + " 格）";
        if (EventVehIndex.isEventShip(shipId)) return "§c这是活动实例，不能再次采集";
        String name = EventVehRules.sanitizeName(rawName);
        if (name == null) name = EventVehRules.sanitizeName(VsPhysics.shipName(ship));
        if (name == null) name = "活动载具#" + shipId;
        AircraftBlueprint bp = FullShipIO.snapshotKeepItems(level, ship, name);
        if (bp == null || bp.blocks.isEmpty()) return "§c采集失败（空船/战役单位/活动实例），详见日志 [FullShipIO]";
        UUID id = UUID.randomUUID();
        String err = EventVehLibrary.write(p.server, id, bp);
        if (err != null) return "§c" + err;
        EventVehEntry e = new EventVehEntry();
        e.id = id;
        e.name = name;
        e.blocks = Math.max(bp.blocks.size(), Math.max(0, bp.blockCount));
        e.sizeX = bp.sizeX;
        e.sizeY = bp.sizeY;
        e.sizeZ = bp.sizeZ;
        e.createdBy = p.getGameProfile().getName();
        e.createdAt = now;
        d.entries.put(id, e);
        d.setDirty();
        RadarAddonMod.LOGGER.info("[EventVeh] captured ship #{} as '{}' ({} blocks) by {}", shipId, name, e.blocks, e.createdBy);
        return "§a已保存活动载具「" + name + "」 " + e.blocks + " 方块 " + e.sizeX + "×" + e.sizeY + "×" + e.sizeZ;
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
        return "§a已删除「" + e.name + "」（在场实例照旧，阵亡/收回时清除）";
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
        if (EventVehIndex.isEventShip(shipId)) return "§c活动实例不能做锚定船";
        d.anchorShipId = shipId;
        d.anchorDim = dimKey(level);
        String n = VsPhysics.shipName(ship);
        d.anchorName = n == null || n.isBlank() ? ("#" + shipId) : clip(n, 32);
        d.setDirty();
        return "§a锚定船 = 「" + d.anchorName + "」 #" + shipId + "：以它为中心 5×5 区块及其上方可召唤";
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
        EventVehEntry e = d.entries.get(entryId);
        if (e == null) return "§c找不到该载具";
        String me = p.getGameProfile().getName().toLowerCase(java.util.Locale.ROOT);
        if (!op && !e.isBound(me)) return "§c该载具没有绑定给你";
        long left = d.cooldownLeftMs(p.getUUID(), now);
        if (!op && left > 0L) return "§c冷却中，还剩 " + ((left + 999L) / 1000L) + " 秒";
        String zone = zoneOf(p, d);
        if (zone == null) return "§c不在召唤区内（固定区 5×5 区块或锚定船周围）";
        AircraftBlueprint stored = EventVehLibrary.read(p.server, e.id);
        if (stored == null || stored.blocks.isEmpty()) return "§c蓝图文件缺失或损坏";
        AircraftBlueprint bp = d.keepItems ? AircraftBlueprint.load(stored.save()) : BlueprintImportScan.sanitize(stored);
        if (bp == null) return "§c蓝图准备失败";

        ServerLevel level = p.serverLevel();
        Direction facing = p.getDirection();
        Rotation rot = BlueprintIO.rotationBetween(FullShipIO.noseOf(bp), facing);
        int sx = Math.max(1, bp.sizeX), sz = Math.max(1, bp.sizeZ);
        int rsx = BlueprintIO.sizeXAfter(sx, sz, rot), rsz = BlueprintIO.sizeZAfter(sx, sz, rot);
        Vec3 look = p.getViewVector(1.0f);
        int[] corner = EventVehRules.summonCorner(p.getX(), p.getZ(), look.x, look.z, rsx, rsz);
        int y = (int) Math.floor(p.getY()) + 1;
        y = Math.max(level.getMinBuildHeight(), Math.min(y, level.getMaxBuildHeight() - 1 - Math.max(1, bp.sizeY)));
        BlockPos origin = new BlockPos(corner[0], y, corner[1]);

        EventVehLive old = d.live.get(p.getUUID());
        Set<Long> exclude = new java.util.HashSet<>();
        if (old != null) exclude.addAll(old.allIds());
        String blocked = checkSpace(level, p, bp, origin, rot, sx, sz, exclude);
        if (blocked != null) return "§c召唤位置不够：" + blocked;

        if (old != null) {
            // 删不掉就不放新车：旧车留在索引里，防一人两辆、防旧车脱离防复制索引
            if (!deleteLive(p.server, old)) return "§c旧活动载具删除失败，暂不能召唤新车";
            d.removeLive(p.getUUID());
        }
        Object ship = FullShipIO.deployKeepItems(level, bp, origin, rot);
        if (ship == null) return "§c放出失败（组装失败），详见日志 [FullShipIO]";
        long newId = VsPhysics.shipId(ship);
        if (newId <= 0L) return "§c放出后船 id 无效";
        VS2ShipOps.renameShip(ship, e.name);
        EventVehLive l = new EventVehLive();
        l.player = p.getUUID();
        l.playerName = p.getGameProfile().getName();
        l.entryId = e.id;
        l.shipId = newId;
        l.dim = dimKey(level);
        ServerLevel yard = VS2ReflectionHelper.resolveShipyardLevel(ship, level);
        AABB yardBox = VsPhysics.localBounds(ship);
        if (yard != null && yardBox != null) {
            for (Long c : BlueprintControlCraft.discoverCompanionShipIds(yard, yardBox, newId, ship)) {
                if (c != null && c > 0L && c != newId) l.companions.add(c);
            }
        }
        d.putLive(l);
        d.cooldownUntil.put(p.getUUID(), EventVehRules.extendCooldown(
                d.cooldownUntil.getOrDefault(p.getUUID(), 0L), now, d.cooldownSec));
        d.setDirty();
        RadarAddonMod.LOGGER.info("[EventVeh] {} summoned '{}' as ship #{} at {} ({})", l.playerName, e.name, newId, origin, zone);
        return "§a已召唤「" + e.name + "」 #" + newId + "（" + zone + "）";
    }

    /**
     * 空位检查：每个方块位置须已加载且为空气/可替换/流体；不能压到其他船的实体方块（按船本地体素查）；
     * 载具盒内不能有玩家。exclude = 将被替换的旧实例。
     */
    static String checkSpace(ServerLevel level, ServerPlayer self, AircraftBlueprint bp, BlockPos origin, Rotation rot,
                             int sx, int sz, Set<Long> exclude) {
        List<BlockPos> cells = new ArrayList<>(bp.blocks.size());
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (AircraftBlueprint.BlockEntry be : bp.blocks) {
            BlockPos q = origin.offset(BlueprintIO.rotateLocal(be.x(), be.y(), be.z(), sx, sz, rot));
            cells.add(q);
            minX = Math.min(minX, q.getX()); minY = Math.min(minY, q.getY()); minZ = Math.min(minZ, q.getZ());
            maxX = Math.max(maxX, q.getX()); maxY = Math.max(maxY, q.getY()); maxZ = Math.max(maxZ, q.getZ());
        }
        if (cells.isEmpty()) return "蓝图为空";
        if (minY < level.getMinBuildHeight() || maxY >= level.getMaxBuildHeight()) return "超出建筑高度";
        for (BlockPos q : cells) {
            if (!level.isLoaded(q)) return "区块未加载 " + q.toShortString();
            BlockState st = level.getBlockState(q);
            if (!(st.isAir() || st.canBeReplaced() || !st.getFluidState().isEmpty())) {
                return "被方块挡住 " + q.toShortString() + "（" + st.getBlock().getName().getString() + "）";
            }
        }
        AABB box = new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1);
        for (ServerPlayer other : level.players()) {
            if (other.getBoundingBox().intersects(box)) {
                return other == self ? "你站在出生位置里，请后退" : ("有玩家 " + other.getGameProfile().getName() + " 在出生位置");
            }
        }
        for (Object other : VsPhysics.allShips(level)) {
            long oid = VsPhysics.shipId(other);
            if (oid <= 0L || exclude.contains(oid)) continue;
            AABB ob = VsPhysics.worldBounds(other);
            if (ob == null || !ob.intersects(box)) continue;
            Level shipLevel = VsPhysics.shipLevel(level, other);
            for (BlockPos q : cells) {
                Vec3 local = VsPhysics.pointToLocal(other, Vec3.atCenterOf(q), false);
                if (local == null) continue;
                BlockPos lp = BlockPos.containing(local);
                if (!shipLevel.isLoaded(lp)) continue;
                if (!shipLevel.getBlockState(lp).isAir()) {
                    String n = VsPhysics.shipName(other);
                    return "与船「" + (n == null || n.isBlank() ? "#" + oid : n) + "」重叠";
                }
            }
        }
        return null;
    }

    static String recall(ServerPlayer p, EventVehSavedData d) {
        EventVehLive l = d.live.get(p.getUUID());
        if (l == null) return "§e你没有在场的活动载具";
        if (!deleteLive(p.server, l)) return "§c收回失败（船未加载或删除失败），稍后再试";
        d.removeLive(p.getUUID());
        return "§a已收回活动载具（冷却照旧）";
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

    // ------------------------------------------------------------------ 阵亡

    /** LivingDeathEvent（服务端）：延后 1 tick 删车，让阵亡掉落先进世界、不被掉落清理误删。 */
    public static void onPlayerDeath(ServerPlayer victim, DamageSource src) {
        if (victim == null || victim.server == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(victim.serverLevel())) return;
        EventVehSavedData d = EventVehSavedData.get(victim.server);
        if (!d.enabled) return;
        Entity killer = src == null ? null : src.getEntity();
        boolean byPlayer = killer instanceof ServerPlayer kp && kp != victim;
        if (!EventVehRules.deathCounts(d.pvpOnly, byPlayer)) return;
        UUID who = victim.getUUID();
        long now = System.currentTimeMillis();
        d.cooldownUntil.put(who, EventVehRules.extendCooldown(d.cooldownUntil.getOrDefault(who, 0L), now, d.cooldownSec));
        d.setDirty();
        MinecraftServer server = victim.server;
        if (d.live.containsKey(who)) {
            server.tell(new net.minecraft.server.TickTask(server.getTickCount() + 1, () -> {
                EventVehSavedData dd = EventVehSavedData.get(server);
                EventVehLive l = dd.live.get(who);
                if (l == null) return;
                if (deleteLive(server, l)) dd.removeLive(who);
            }));
        }
        tell(victim, "§e活动载具：" + (d.cooldownSec > 0 ? d.cooldownSec + " 秒后可在召唤区再召唤" : "可在召唤区再召唤"));
    }

    // ------------------------------------------------------------------ 删实例（不掉落）

    /** 删主船与附属船；删除期间拦截掉落，删后多轮清新掉落（只限船盒外扩 4 格）。 */
    static boolean deleteLive(MinecraftServer server, EventVehLive l) {
        if (server == null || l == null) return false;
        ServerLevel level = levelFor(server, l.dim);
        if (level == null) return false;
        Object ship = VsPhysics.shipById(level, l.shipId);
        AABB world = ship == null ? null : VsPhysics.worldBounds(ship);
        AABB yard = ship == null ? null : VsPhysics.localBounds(ship);
        AABB worldBox = world == null ? null : world.inflate(4.0);
        AABB yardBox = yard == null ? null : yard.inflate(4.0);
        Set<UUID> keepWorld = AiDiscardDropCleanup.snapshotItems(level, worldBox);
        Set<UUID> keepYard = AiDiscardDropCleanup.snapshotItems(level, yardBox);
        ShipYardCaptureGuard.begin();
        try {
            for (Long cid : l.companions) {
                Object c = cid == null ? null : VsPhysics.shipById(level, cid);
                if (c != null) VS2ShipOps.deleteShipConfirmed(level, c, ShipLostReason.DELETED_BY_SHIPYARD);
            }
            if (ship != null && !VS2ShipOps.deleteShipConfirmed(level, ship, ShipLostReason.DELETED_BY_SHIPYARD)) {
                RadarAddonMod.LOGGER.warn("[EventVeh] delete instance #{} of {} failed; stays in index until gone", l.shipId, l.playerName);
                return false;
            }
        } finally {
            ShipYardCaptureGuard.end();
        }
        if (worldBox != null) {
            AiDiscardDropCleanup.removeNewItems(level, worldBox, keepWorld);
            AiDiscardDropCleanup.scheduleDelayed(level, worldBox, keepWorld, yardBox, keepYard);
        }
        return true;
    }

    // ------------------------------------------------------------------ 维护

    /** 每 10 s：删掉已不存在的实例登记（VS 船表确认 ABSENT 才删，查不清不动）。 */
    public static void sweep(MinecraftServer server) {
        if (server == null) return;
        EventVehSavedData d = EventVehSavedData.get(server);
        boolean changed = false;
        for (EventVehLive l : new ArrayList<>(d.live.values())) {
            if (VS2ShipOps.shipPresence(server, l.shipId) == ShipPresence.ABSENT) {
                d.removeLive(l.player);
                changed = true;
            }
        }
        if (changed) RadarAddonMod.LOGGER.info("[EventVeh] swept stale instances; live={}", d.live.size());
    }

    public static void onServerStopped() {
        EventVehIndex.clear();
        EventVehLibrary.clearCache();
        LAST_ACTION.clear();
        LAST_QUERY.clear();
    }

    public static void forget(UUID player) {
        if (player != null) {
            LAST_ACTION.remove(player);
            LAST_QUERY.remove(player);
        }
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
        s.captureMode = d.captureMode;
        s.pvpOnly = d.pvpOnly;
        s.keepItems = d.keepItems;
        s.cooldownSec = d.cooldownSec;
        for (int i = 0; i < EventVehRules.FIXED_ZONES; i++) {
            EventVehZone z = d.zones[i];
            s.zoneSet[i] = z.set;
            s.zoneText[i] = z.set ? ("区块 " + z.cx + "," + z.cz + " · " + shortDim(z.dim)) : "未设置";
        }
        s.anchorShipId = d.anchorShipId;
        s.anchorText = d.anchorShipId > 0L ? ("「" + d.anchorName + "」 #" + d.anchorShipId + " · " + shortDim(d.anchorDim)) : "未设置";
        String me = p.getGameProfile().getName().toLowerCase(java.util.Locale.ROOT);
        EventVehLive l = d.live.get(p.getUUID());
        for (EventVehEntry e : d.entries.values()) {
            boolean mine = e.isBound(me);
            if (!op && !mine) continue;
            EventVehEntryView v = new EventVehEntryView();
            v.id = e.id;
            v.name = e.name;
            v.blocks = e.blocks;
            v.sizeX = e.sizeX;
            v.sizeY = e.sizeY;
            v.sizeZ = e.sizeZ;
            v.mine = mine;
            v.live = l != null && e.id.equals(l.entryId);
            if (op) v.bound.addAll(e.bound);
            s.entries.add(v);
            if (s.entries.size() >= EventVehRules.MAX_ENTRIES) break;
        }
        s.cooldownLeftMs = d.cooldownLeftMs(p.getUUID(), now);
        s.liveShipId = l == null ? 0L : l.shipId;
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
        int i = dim.indexOf(':');
        return i >= 0 && dim.startsWith("minecraft:") ? dim.substring(i + 1) : dim;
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
        p.displayClientMessage(Component.literal("[活动] " + msg), false);
    }
}
