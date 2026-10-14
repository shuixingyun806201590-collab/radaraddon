package com.yourname.radaraddon.display;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.SensorDisplayBlockEntity;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.TacOsSyncPacket;
import com.yourname.radaraddon.radio.RadioCommsHub;
import com.yourname.radaraddon.radio.RadioSession;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

/**
 * 服务端 TAC-OS：桌面按窗合并、操作权、光标、小游戏。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class TacOsDesktopIndex {

    private static final int MAX_POINTERS = 8;
    private static final long POINTER_TTL_MS = 2500L;

    private static final ConcurrentHashMap<ResourceKey<Level>, ConcurrentHashMap<BlockPos, TacOsDesktopSnap>> DESKS =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<ResourceKey<Level>, ConcurrentHashMap<BlockPos, ConcurrentHashMap<UUID, TacOsPointerSnap>>> POINTERS =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<ResourceKey<Level>, ConcurrentHashMap<BlockPos, TacOsPlaySnap>> PLAYS =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<ResourceKey<Level>, ConcurrentHashMap<BlockPos, ConcurrentHashMap<Integer, TacOsGrabLock>>> GRABS =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, Long> LAST_POINTER_MS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, Long> LAST_GAME_MS = new ConcurrentHashMap<>();

    private TacOsDesktopIndex() {}

    /** 服务端停服（单机退档）：静态表跨存档残留，全部丢弃。见 {@link TacOsServerStopReset}。 */
    public static void clearAll() {
        DESKS.clear();
        POINTERS.clear();
        PLAYS.clear();
        GRABS.clear();
        LAST_POINTER_MS.clear();
        LAST_GAME_MS.clear();
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        dropPlayer(player);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        long now = System.currentTimeMillis();
        for (ServerLevel level : server.getAllLevels()) {
            tickPlays(level, now);
            expireGrabs(level, now);
        }
    }

    public static void hello(ServerPlayer player, ServerLevel level, BlockPos display) {
        if (!guard(player, level, display)) return;
        TacOsDesktopSnap desk = deskOf(level, display);
        List<TacOsPointerSnap> ptrs = pointerList(level, display, player.getUUID());
        TacOsPlaySnap play = playOf(level, display);
        RadarAddonNetwork.sendToClient(player, TacOsSyncPacket.all(display, desk, ptrs, play));
        TacOsStratIndex.hello(player, level, display);
    }

    public static void applyDesk(ServerPlayer player, ServerLevel level, BlockPos display, TacOsDesktopSnap snap) {
        if (!guard(player, level, display) || snap == null || !snap.hasWindows()) return;
        TacOsDesktopSnap cur = deskOf(level, display);
        if (cur == null || !cur.hasWindows()) {
            desks(level).put(display.immutable(), snap);
            broadcast(player, level, display, TacOsSyncPacket.desk(display, snap));
            return;
        }
        applyChromeUnlocked(cur, snap.iconPage, snap.dockCollapsed, snap.zTop, snap.missionStartMs);
        if (snap.wins != null) {
            for (TacOsWinSnap src : snap.wins) {
                if (src == null) continue;
                TacOsWinSnap dst = findWin(cur, src.app);
                if (dst == null) {
                    cur = appendWin(level, display, cur, src);
                    continue;
                }
                if (!dst.open && src.open) copyWin(dst, src);
            }
        }
        desks(level).put(display.immutable(), cur);
        broadcast(player, level, display, TacOsSyncPacket.desk(display, cur));
    }

    public static void applyWin(ServerPlayer player, ServerLevel level, BlockPos display, TacOsWinSnap src,
                                int iconPage, boolean dockCollapsed, int zTop, long missionStartMs) {
        if (!guard(player, level, display) || src == null) return;
        UUID id = player.getUUID();
        long now = System.currentTimeMillis();
        int slot = src.app;
        boolean geom = true;
        TacOsGrabLock lock = grabOf(level, display, slot);
        if (lock != null && lock.blockedFor(id, now)
                && (lock.kind == TacOsGrabLock.KIND_DRAG || lock.kind == TacOsGrabLock.KIND_RESIZE)) {
            geom = false;
            if (!src.open) {
                RadarAddonNetwork.sendToClient(player, TacOsSyncPacket.desk(display, ensureDesk(level, display)));
                return;
            }
        }
        TacOsDesktopSnap cur = ensureDesk(level, display);
        applyChromeUnlocked(cur, iconPage, dockCollapsed, zTop, missionStartMs);
        TacOsWinSnap dst = findWin(cur, src.app);
        if (dst == null) {
            cur = appendWin(level, display, cur, src);
        } else if (geom || (!dst.open && src.open)) {
            copyWin(dst, src);
        } else {
            dst.open = src.open || dst.open;
            dst.offlineStub = src.offlineStub;
            dst.z = Math.max(dst.z, src.z);
        }
        desks(level).put(display.immutable(), cur);
        broadcast(player, level, display, TacOsSyncPacket.desk(display, cur));
    }

    public static void applyChrome(ServerPlayer player, ServerLevel level, BlockPos display,
                                   int iconPage, boolean dockCollapsed, int zTop, long missionStartMs) {
        if (!guard(player, level, display)) return;
        TacOsDesktopSnap cur = ensureDesk(level, display);
        applyChromeUnlocked(cur, iconPage, dockCollapsed, zTop, missionStartMs);
        desks(level).put(display.immutable(), cur);
        broadcast(player, level, display, TacOsSyncPacket.desk(display, cur));
    }

    public static void applyGrab(ServerPlayer player, ServerLevel level, BlockPos display, int slot, byte kind) {
        if (!guard(player, level, display)) return;
        if (slot == TacOsGrabLock.SLOT_NONE || kind == TacOsGrabLock.KIND_NONE) {
            releasePlayerGrabs(level, display, player.getUUID());
            broadcast(null, level, display, TacOsSyncPacket.pointers(display, pointerList(level, display, null)));
            return;
        }
        boolean steal = slot == TacOsGrabLock.SLOT_MINE;
        if (!tryGrab(player, level, display, slot, kind, steal)) {
            RadarAddonNetwork.sendToClient(player,
                    TacOsSyncPacket.pointers(display, pointerList(level, display, null)));
            return;
        }
        broadcast(null, level, display, TacOsSyncPacket.pointers(display, pointerList(level, display, null)));
    }

    public static void applyPointer(ServerPlayer player, ServerLevel level, BlockPos display, float u, float v) {
        if (!guard(player, level, display)) return;
        long now = System.currentTimeMillis();
        Long prev = LAST_POINTER_MS.get(player.getUUID());
        if (prev != null && now - prev < 40L) return;
        LAST_POINTER_MS.put(player.getUUID(), now);

        refreshGrabs(level, display, player.getUUID(), now);
        ConcurrentHashMap<UUID, TacOsPointerSnap> map = pointersOf(level, display);
        String name = player.getGameProfile().getName();
        TacOsGrabLock g = grabHeldBy(level, display, player.getUUID(), now);
        byte gk = g != null ? g.kind : TacOsGrabLock.KIND_NONE;
        int gs = g != null ? g.slot : TacOsGrabLock.SLOT_NONE;
        map.put(player.getUUID(), new TacOsPointerSnap(player.getUUID(), name, u, v, now, gk, gs));
        prunePointers(map, now);
        broadcast(player, level, display, TacOsSyncPacket.pointers(display, pointerList(level, display, null)));
    }

    public static void applyGame(ServerPlayer player, ServerLevel level, BlockPos display,
                                 byte kind, int lx, int ly, int bw, int bh, int extra) {
        if (!guard(player, level, display)) return;
        if (kind < TacOsPlaySnap.KIND_REACT || kind > TacOsPlaySnap.KIND_SNAKE) return;
        long now = System.currentTimeMillis();
        Long prev = LAST_GAME_MS.get(player.getUUID());
        if (prev != null && now - prev < 40L) return;
        LAST_GAME_MS.put(player.getUUID(), now);
        int slot = TacOsGrabLock.playSlot(kind);
        boolean steal = kind == TacOsPlaySnap.KIND_MINE;
        if (slot != TacOsGrabLock.SLOT_NONE
                && !tryGrab(player, level, display, slot, TacOsGrabLock.KIND_PLAY, steal)) {
            return;
        }
        TacOsPlaySnap play = plays(level).computeIfAbsent(display.immutable(), k -> new TacOsPlaySnap());
        if (!play.click(kind, lx, ly, bw, bh, now, extra)) return;
        broadcast(null, level, display, TacOsSyncPacket.play(display, play));
        broadcast(null, level, display, TacOsSyncPacket.pointers(display, pointerList(level, display, null)));
    }

    public static void applyCrt(ServerPlayer player, ServerLevel level, BlockPos display, boolean open) {
        if (!guard(player, level, display)) return;
        TacOsPlaySnap play = plays(level).computeIfAbsent(display.immutable(), k -> new TacOsPlaySnap());
        String name = player.getGameProfile().getName();
        if (name != null && name.length() > 16) name = name.substring(0, 16);
        if (open) {
            tryGrab(player, level, display, TacOsGrabLock.SLOT_CRT, TacOsGrabLock.KIND_CRT, true);
        } else {
            releaseSlotIfHolder(level, display, TacOsGrabLock.SLOT_CRT, player.getUUID());
            name = otherCrtName(level, display, player.getUUID());
            open = name != null && !name.isEmpty();
        }
        if (!play.setCrt(open, open ? name : "")) return;
        broadcast(null, level, display, TacOsSyncPacket.play(display, play));
        broadcast(null, level, display, TacOsSyncPacket.pointers(display, pointerList(level, display, null)));
    }

    public static void leave(ServerPlayer player, ServerLevel level, BlockPos display) {
        if (player == null || level == null || display == null) return;
        releasePlayerGrabs(level, display, player.getUUID());
        ConcurrentHashMap<BlockPos, ConcurrentHashMap<UUID, TacOsPointerSnap>> dim = POINTERS.get(level.dimension());
        if (dim == null) return;
        ConcurrentHashMap<UUID, TacOsPointerSnap> map = dim.get(display);
        if (map == null) return;
        if (map.remove(player.getUUID()) != null) {
            broadcast(player, level, display, TacOsSyncPacket.pointers(display, pointerList(level, display, null)));
        }
    }

    public static void dropPlayer(ServerPlayer player) {
        if (player == null) return;
        UUID id = player.getUUID();
        LAST_POINTER_MS.remove(id);
        LAST_GAME_MS.remove(id);
        Level level = player.level();
        if (!(level instanceof ServerLevel sl)) return;
        ConcurrentHashMap<BlockPos, ConcurrentHashMap<Integer, TacOsGrabLock>> gdim = GRABS.get(sl.dimension());
        if (gdim != null) {
            for (BlockPos pos : gdim.keySet()) {
                releasePlayerGrabs(sl, pos, id);
            }
        }
        ConcurrentHashMap<BlockPos, ConcurrentHashMap<UUID, TacOsPointerSnap>> dim = POINTERS.get(sl.dimension());
        if (dim == null) return;
        for (Map.Entry<BlockPos, ConcurrentHashMap<UUID, TacOsPointerSnap>> e : dim.entrySet()) {
            if (e.getValue().remove(id) != null) {
                broadcast(player, sl, e.getKey(), TacOsSyncPacket.pointers(e.getKey(), pointerList(sl, e.getKey(), null)));
            }
        }
    }

    private static void tickPlays(ServerLevel level, long now) {
        for (RadioSession sess : RadioCommsHub.sessions()) {
            if (sess == null || sess.displayPos == null || !sess.listening()) continue;
            plays(level).computeIfAbsent(sess.displayPos.immutable(), k -> new TacOsPlaySnap());
        }
        ConcurrentHashMap<BlockPos, TacOsPlaySnap> map = PLAYS.get(level.dimension());
        if (map == null || map.isEmpty()) return;
        for (Map.Entry<BlockPos, TacOsPlaySnap> e : map.entrySet()) {
            TacOsPlaySnap play = e.getValue();
            if (play == null) continue;
            boolean dirty = play.tick(now);
            dirty |= syncRadioOverlay(level, e.getKey(), play);
            if (dirty) {
                broadcast(null, level, e.getKey(), TacOsSyncPacket.play(e.getKey(), play));
            }
        }
    }

    private static boolean syncRadioOverlay(ServerLevel level, BlockPos display, TacOsPlaySnap play) {
        boolean crt = false;
        String name = "";
        int freq = play.radioFreq;
        for (RadioSession sess : RadioCommsHub.sessions()) {
            if (sess == null || sess.displayPos == null) continue;
            if (!sess.displayPos.equals(display)) continue;
            if (sess.freq > 0) freq = sess.freq;
            if (sess.crtOpen) {
                crt = true;
                ServerPlayer p = level.getServer().getPlayerList().getPlayer(sess.playerId);
                name = p != null ? RadioCommsHub.callsign(p) : "OP";
            }
        }
        return play.setRadio(crt, name, freq);
    }

    @Nullable
    private static String otherCrtName(ServerLevel level, BlockPos display, UUID except) {
        for (RadioSession sess : RadioCommsHub.sessions()) {
            if (sess == null || !sess.crtOpen || sess.displayPos == null) continue;
            if (!sess.displayPos.equals(display)) continue;
            if (except.equals(sess.playerId)) continue;
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(sess.playerId);
            return p != null ? RadioCommsHub.callsign(p) : "OP";
        }
        return "";
    }

    private static boolean tryGrab(ServerPlayer player, ServerLevel level, BlockPos display,
                                   int slot, byte kind, boolean steal) {
        if (player == null || slot == TacOsGrabLock.SLOT_NONE) return false;
        long now = System.currentTimeMillis();
        ConcurrentHashMap<Integer, TacOsGrabLock> map = grabsOf(level, display);
        TacOsGrabLock cur = map.get(slot);
        if (cur != null && cur.blockedFor(player.getUUID(), now) && !steal) return false;
        String name = player.getGameProfile().getName();
        if (name != null && name.length() > 16) name = name.substring(0, 16);
        map.put(slot, new TacOsGrabLock(player.getUUID(), name, slot, kind, now + TacOsGrabLock.ttlMs(slot, kind)));
        return true;
    }

    private static void refreshGrabs(ServerLevel level, BlockPos display, UUID id, long now) {
        ConcurrentHashMap<Integer, TacOsGrabLock> map = grabMap(level, display);
        if (map == null) return;
        for (TacOsGrabLock g : map.values()) {
            if (g == null || g.uuid == null || !g.uuid.equals(id)) continue;
            g.untilMs = now + TacOsGrabLock.ttlMs(g.slot, g.kind);
        }
    }

    private static void expireGrabs(ServerLevel level, long now) {
        ConcurrentHashMap<BlockPos, ConcurrentHashMap<Integer, TacOsGrabLock>> dim = GRABS.get(level.dimension());
        if (dim == null) return;
        for (Map.Entry<BlockPos, ConcurrentHashMap<Integer, TacOsGrabLock>> e : dim.entrySet()) {
            boolean dirty = false;
            Iterator<Map.Entry<Integer, TacOsGrabLock>> it = e.getValue().entrySet().iterator();
            while (it.hasNext()) {
                TacOsGrabLock g = it.next().getValue();
                if (g == null || now > g.untilMs) {
                    it.remove();
                    dirty = true;
                }
            }
            if (dirty) {
                broadcast(null, level, e.getKey(), TacOsSyncPacket.pointers(e.getKey(), pointerList(level, e.getKey(), null)));
            }
        }
    }

    private static void releasePlayerGrabs(ServerLevel level, BlockPos display, UUID id) {
        ConcurrentHashMap<Integer, TacOsGrabLock> map = grabMap(level, display);
        if (map == null) return;
        map.entrySet().removeIf(en -> en.getValue() != null && id.equals(en.getValue().uuid));
    }

    private static void releaseSlotIfHolder(ServerLevel level, BlockPos display, int slot, UUID id) {
        ConcurrentHashMap<Integer, TacOsGrabLock> map = grabMap(level, display);
        if (map == null) return;
        TacOsGrabLock g = map.get(slot);
        if (g != null && id.equals(g.uuid)) map.remove(slot);
    }

    @Nullable
    private static TacOsGrabLock grabOf(ServerLevel level, BlockPos display, int slot) {
        ConcurrentHashMap<Integer, TacOsGrabLock> map = grabMap(level, display);
        return map == null ? null : map.get(slot);
    }

    @Nullable
    private static TacOsGrabLock grabHeldBy(ServerLevel level, BlockPos display, UUID id, long now) {
        ConcurrentHashMap<Integer, TacOsGrabLock> map = grabMap(level, display);
        if (map == null) return null;
        TacOsGrabLock best = null;
        for (TacOsGrabLock g : map.values()) {
            if (g == null || !g.heldBy(id, now)) continue;
            if (best == null || g.kind > best.kind) best = g;
        }
        return best;
    }

    @Nullable
    private static ConcurrentHashMap<Integer, TacOsGrabLock> grabMap(ServerLevel level, BlockPos display) {
        ConcurrentHashMap<BlockPos, ConcurrentHashMap<Integer, TacOsGrabLock>> dim = GRABS.get(level.dimension());
        return dim == null ? null : dim.get(display);
    }

    private static ConcurrentHashMap<Integer, TacOsGrabLock> grabsOf(ServerLevel level, BlockPos display) {
        return GRABS.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>())
                .computeIfAbsent(display.immutable(), k -> new ConcurrentHashMap<>());
    }

    private static TacOsDesktopSnap ensureDesk(ServerLevel level, BlockPos display) {
        TacOsDesktopSnap cur = deskOf(level, display);
        if (cur != null) return cur;
        cur = new TacOsDesktopSnap();
        desks(level).put(display.immutable(), cur);
        return cur;
    }

    @Nullable
    private static TacOsWinSnap findWin(TacOsDesktopSnap desk, int app) {
        if (desk == null || desk.wins == null) return null;
        for (TacOsWinSnap w : desk.wins) {
            if (w != null && w.app == app) return w;
        }
        return null;
    }

    private static TacOsDesktopSnap appendWin(ServerLevel level, BlockPos display, TacOsDesktopSnap cur, TacOsWinSnap src) {
        int n = cur.wins == null ? 0 : cur.wins.length;
        TacOsWinSnap[] next = new TacOsWinSnap[n + 1];
        if (n > 0) System.arraycopy(cur.wins, 0, next, 0, n);
        next[n] = new TacOsWinSnap(src.app, src.open, src.offlineStub, src.x, src.y, src.w, src.h, src.z);
        cur.wins = next;
        desks(level).put(display.immutable(), cur);
        return cur;
    }

    private static void copyWin(TacOsWinSnap dst, TacOsWinSnap src) {
        dst.open = src.open;
        dst.offlineStub = src.offlineStub;
        dst.x = src.x;
        dst.y = src.y;
        dst.w = src.w;
        dst.h = src.h;
        dst.z = src.z;
    }

    private static void applyChromeUnlocked(TacOsDesktopSnap cur, int iconPage, boolean dockCollapsed,
                                            int zTop, long missionStartMs) {
        cur.iconPage = Mth.clamp(iconPage, 0, 15);
        cur.dockCollapsed = dockCollapsed;
        cur.zTop = Math.max(cur.zTop, Mth.clamp(zTop, 0, 4096));
        if (missionStartMs > 0L) cur.missionStartMs = missionStartMs;
    }

    @Nullable
    private static TacOsDesktopSnap deskOf(ServerLevel level, BlockPos display) {
        ConcurrentHashMap<BlockPos, TacOsDesktopSnap> map = DESKS.get(level.dimension());
        return map == null ? null : map.get(display);
    }

    @Nullable
    private static TacOsPlaySnap playOf(ServerLevel level, BlockPos display) {
        ConcurrentHashMap<BlockPos, TacOsPlaySnap> map = PLAYS.get(level.dimension());
        return map == null ? null : map.get(display);
    }

    private static ConcurrentHashMap<BlockPos, TacOsDesktopSnap> desks(ServerLevel level) {
        return DESKS.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
    }

    private static ConcurrentHashMap<BlockPos, TacOsPlaySnap> plays(ServerLevel level) {
        return PLAYS.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>());
    }

    private static ConcurrentHashMap<UUID, TacOsPointerSnap> pointersOf(ServerLevel level, BlockPos display) {
        return POINTERS
                .computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>())
                .computeIfAbsent(display.immutable(), k -> new ConcurrentHashMap<>());
    }

    private static List<TacOsPointerSnap> pointerList(ServerLevel level, BlockPos display, @Nullable UUID except) {
        ConcurrentHashMap<BlockPos, ConcurrentHashMap<UUID, TacOsPointerSnap>> dim = POINTERS.get(level.dimension());
        if (dim == null) return List.of();
        ConcurrentHashMap<UUID, TacOsPointerSnap> map = dim.get(display);
        if (map == null || map.isEmpty()) return List.of();
        long now = System.currentTimeMillis();
        prunePointers(map, now);
        List<TacOsPointerSnap> out = new ArrayList<>(Math.min(MAX_POINTERS, map.size()));
        for (TacOsPointerSnap p : map.values()) {
            if (p == null || p.uuid == null) continue;
            if (except != null && except.equals(p.uuid)) continue;
            TacOsGrabLock g = grabHeldBy(level, display, p.uuid, now);
            if (g != null) {
                p.grabKind = g.kind;
                p.grabSlot = g.slot;
            } else {
                p.grabKind = TacOsGrabLock.KIND_NONE;
                p.grabSlot = TacOsGrabLock.SLOT_NONE;
            }
            out.add(p);
            if (out.size() >= MAX_POINTERS) break;
        }
        return out;
    }

    private static void prunePointers(ConcurrentHashMap<UUID, TacOsPointerSnap> map, long now) {
        Iterator<Map.Entry<UUID, TacOsPointerSnap>> it = map.entrySet().iterator();
        while (it.hasNext()) {
            TacOsPointerSnap p = it.next().getValue();
            if (p == null || now - p.lastMs > POINTER_TTL_MS) it.remove();
        }
    }

    private static boolean guard(ServerPlayer player, ServerLevel level, BlockPos display) {
        if (player == null || level == null || display == null) return false;
        if (!NetworkGuards.requireNearBlock(player, display, NetworkGuards.SENSOR_WATCH_RANGE)) return false;
        if (!(level.getBlockEntity(display) instanceof SensorDisplayBlockEntity be)) return false;
        SensorDisplayBlockEntity master = be.resolveMaster();
        return master != null && master.getBlockPos().equals(display);
    }

    public static void tickStrat(ServerLevel level, long now) {
        ConcurrentHashMap<BlockPos, TacOsDesktopSnap> map = DESKS.get(level.dimension());
        if (map == null || map.isEmpty()) return;
        for (Map.Entry<BlockPos, TacOsDesktopSnap> e : map.entrySet()) {
            if (!hasOpenApp(e.getValue(), TacOsStratSnap.APP)) continue;
            TacOsStratIndex.sync(level, e.getKey(), now);
        }
    }

    @Nullable
    public static ConcurrentHashMap<BlockPos, TacOsDesktopSnap> desksOf(ServerLevel level) {
        return DESKS.get(level.dimension());
    }

    public static boolean hasOpenApp(@Nullable TacOsDesktopSnap desk, int app) {
        if (desk == null || desk.wins == null) return false;
        for (TacOsWinSnap w : desk.wins) {
            if (w != null && w.app == app && w.open) return true;
        }
        return false;
    }

    private static void broadcast(@Nullable ServerPlayer except, ServerLevel level, BlockPos display, TacOsSyncPacket pkt) {
        if (level == null || display == null || pkt == null) return;
        UUID skip = except != null ? except.getUUID() : null;
        for (ServerPlayer p : level.players()) {
            if (p == null) continue;
            if (skip != null && skip.equals(p.getUUID())) continue;
            if (!NetworkGuards.isPlayerNear(p, level, display, NetworkGuards.SENSOR_WATCH_RANGE)) continue;
            RadarAddonNetwork.sendToClient(p, pkt);
        }
    }
}
