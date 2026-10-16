package com.yourname.radaraddon.client;

import com.yourname.radaraddon.block.entity.AIESMBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.ESMBlockEntity;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.network.AirborneEsmPlotPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.yourname.radaraddon.network.AirborneEsmPlotSnap;

/**
 * 光电吊舱 / MITL：同一时间只显示一个识别/锁定绿框。已出膛导弹各自记住发射时的目标。
 */
public final class LaserPodTrackClient {

    public static final int MAX_TRACKS = 1;
    public static final int MAX_ID_MS = 3000;

    public static final class Track {
        public final long shipId;
        public boolean locked;
        public boolean primary;
        public long startMs;
        public int durationMs;
        public Vec3 localPoint;
        /** Consecutive identification samples that missed; a far, tiny hull under a moving box gets a few. */
        int misses;

        Track(long shipId) {
            this.shipId = shipId;
        }

        public float progress01() {
            if (locked) return 1f;
            long dt = System.currentTimeMillis() - startMs;
            return Mth.clamp(dt / (float) Math.max(1, durationMs), 0f, 1f);
        }
    }

    public static final class Emitter {
        public final Vec3 pos;
        public final byte kind;
        public final long shipId;
        public final double dist;
        public final float relDeg;
        public final String label;

        Emitter(Vec3 pos, byte kind, long shipId, double dist, float relDeg, String label) {
            this.pos = pos;
            this.kind = kind;
            this.shipId = shipId;
            this.dist = dist;
            this.relDeg = relDeg;
            this.label = label;
        }
    }

    private static final Minecraft mc = Minecraft.getInstance();
    private static final LinkedHashMap<Long, Track> TRACKS = new LinkedHashMap<>();
    private static final List<Emitter> EMITTERS = new ArrayList<>();
    private static boolean ownEsm;
    private static int tick;
    private static double lastFovDeg = 70.0;
    /** 换锁/识别期间忽略服务端回推的旧 lock。0 = 等待解锁确认 */
    private static long holdIntentId = 0L;
    private static long holdUntilMs = 0L;

    private LaserPodTrackClient() {}

    public static void noteFov(double deg) {
        if (deg > 1.0 && deg < 170.0) lastFovDeg = deg;
        HudWorldProjector.noteWorldFov(deg);
    }

    public static double fovDeg() {
        return lastFovDeg > 1.0 ? lastFovDeg : 70.0;
    }

    public static void clear() {
        TRACKS.clear();
        hold(0L, 1000);
    }

    /** 识别/刚提交的目标未与服务端对齐前，丢掉过期的旧锁同步。 */
    public static boolean acceptServerLock(long lock) {
        if (System.currentTimeMillis() > holdUntilMs) return true;
        if (holdIntentId == 0L) return lock == 0L;
        return lock == 0L || lock == holdIntentId;
    }

    private static void hold(long shipId, int extraMs) {
        holdIntentId = shipId;
        holdUntilMs = System.currentTimeMillis() + Math.max(0, extraMs);
    }

    public static Collection<Track> tracks() {
        return TRACKS.values();
    }

    public static List<Emitter> emitters() {
        return EMITTERS;
    }

    public static boolean hasOwnEsm() {
        return ownEsm;
    }

    public static long primaryId() {
        for (Track t : TRACKS.values()) {
            if (t.locked && t.primary) return t.shipId;
        }
        return 0L;
    }

    public static void noteServerLock(long shipId) {
        if (shipId == 0L) return;
        if (!acceptServerLock(shipId)) {
            AgentDebugLog.emit("EO", "LaserPodTrackClient.noteServerLock", "stale",
                    "{\"srv\":" + shipId + ",\"hold\":" + holdIntentId + "}", true);
            return;
        }
        for (Track cur : TRACKS.values()) {
            if (!cur.locked && cur.shipId != shipId) {
                AgentDebugLog.emit("EO", "LaserPodTrackClient.noteServerLock", "busy",
                        "{\"srv\":" + shipId + ",\"acq\":" + cur.shipId + "}", true);
                return;
            }
        }
        Track t = TRACKS.get(shipId);
        if (t == null) {
            if (TRACKS.size() >= MAX_TRACKS) evictOldest();
            t = new Track(shipId);
            t.startMs = System.currentTimeMillis();
            t.durationMs = 1;
            TRACKS.put(shipId, t);
        }
        t.locked = true;
        setPrimary(shipId, false);
    }

    public static void onFPress(Vec3 from, Vec3 dir) {
        if (mc.level == null || from == null || dir == null || dir.lengthSqr() < 1.0e-8) return;
        long hit = pickVsShip(from, dir.normalize());
        if (hit == 0L) {
            if (LaserPodClientController.isActive() && !MissileChaseCamController.isMitlSteer()) {
                LaserPodClientController.onFeedback("§c准星内无目标");
            } else if (MissileChaseCamController.isMitlSteer() && mc.player != null) {
                mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("§c框内无可锁定的船（超出视距的船在此视角不可见）"), true);
            }
            return;
        }
        Track t = TRACKS.get(hit);
        if (t == null) {
            startAcquire(hit, from, dir);
            return;
        }
        if (!t.locked) {
            t.localPoint = surfaceLocal(hit, from, dir);
            return;
        }
        t.localPoint = surfaceLocal(hit, from, dir);
        setPrimary(hit, true);
    }

    public static void tick() {
        if (!LaserPodClientController.isActive() && !MissileChaseCamController.isMitlSteer()) {
            if (!TRACKS.isEmpty()) TRACKS.clear();
            EMITTERS.clear();
            ownEsm = false;
            return;
        }
        tick++;
        long now = System.currentTimeMillis();
        if (mc.level == null) return;

        List<Long> dead = new ArrayList<>();
        List<Long> completed = new ArrayList<>();
        for (Track t : TRACKS.values()) {
            Object ship = VS2ReflectionHelper.getShipById(mc.level, t.shipId);
            if (ship == null) {
                dead.add(t.shipId);
                continue;
            }
            if (!t.locked && (tick & 1) == 0) {
                Vec3 origin = mc.gameRenderer.getMainCamera().getPosition();
                Vec3 direction = MissileChaseCamController.isMitlSteer()
                        ? MissileChaseCamController.trackReticleDirection()
                        : Vec3.directionFromRotation(mc.gameRenderer.getMainCamera().getXRot(), mc.gameRenderer.getMainCamera().getYRot());
                if (pickVsShip(origin, direction) != t.shipId) { if (++t.misses >= 4) { dead.add(t.shipId); continue; } }
                else t.misses = 0;
            }
            if (!t.locked && now - t.startMs >= t.durationMs) {
                t.locked = true;
                completed.add(t.shipId);
            }
        }
        for (long id : dead) drop(id);
        for (long id : completed) {
            setPrimary(id, true);
            AgentDebugLog.emit("EO", "LaserPodTrackClient.tick", "lock",
                    "{\"id\":" + id + "}", true);
        }
        if (tick % 10 == 0) refreshEmitters();
    }

    public static void drawHudBoxes(GuiGraphics g) {
        if (TRACKS.isEmpty() || mc.level == null) return;
        int prev = HmdSymbology.pushPhos(HmdSymbology.DEF_PHOS);
        long now = System.currentTimeMillis();
        for (Track t : TRACKS.values()) {
            int[] rect = projectShip(t.shipId);
            if (rect == null) continue;
            int x0 = rect[0], y0 = rect[1], x1 = rect[2], y1 = rect[3];
            int w = Math.max(10, x1 - x0);
            int h = Math.max(10, y1 - y0);
            int cx = (x0 + x1) / 2;
            int cy = (y0 + y1) / 2;
            int col;
            if (!t.locked) {
                float pulse = 0.45f + 0.55f * (float) Math.sin(now / 120.0);
                int a = (int) (0x70 + pulse * 0x8F);
                col = HmdSymbology.withAlpha(HmdSymbology.PHOS, a / 255f);
                float grow = 0.82f + 0.22f * pulse;
                int bw = Math.max(12, Math.round(w * grow));
                int bh = Math.max(12, Math.round(h * grow));
                HmdSymbology.corners(g, cx - bw / 2, cy - bh / 2, bw, bh, Math.max(4, Math.min(bw, bh) / 3), col);
                int barW = 22;
                int filled = Math.round(barW * t.progress01());
                HmdSymbology.hLine(g, cx - barW / 2, cx - barW / 2 + filled, cy + bh / 2 + 4, col);
                HmdSymbology.textCentered(g, mc.font, "ID", cx, cy - bh / 2 - 10, col);
            } else {
                col = HmdSymbology.withAlpha(HmdSymbology.PHOS, t.primary ? 1f : 0.72f);
                int len = t.primary ? Math.max(6, Math.min(w, h) / 3) : Math.max(4, Math.min(w, h) / 4);
                HmdSymbology.corners(g, x0, y0, w, h, len, col);
                if (t.primary) {
                    HmdSymbology.drawBox(g, cx, cy, 3, col, false);
                }
                HmdSymbology.textCentered(g, mc.font, t.primary ? "LCK" : "TRK",
                        cx, y0 - 10, col);
            }
        }
        HmdSymbology.PHOS = prev;
    }

    @Nullable
    public static int[] projectShip(long shipId) {
        if (mc.level == null) return null;
        Object ship = VS2ReflectionHelper.getShipById(mc.level, shipId);
        Vec3[] corners = worldCorners(ship);
        if (corners == null) return null;
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE;
        int vis = 0;
        for (Vec3 c : corners) {
            int[] sp = worldToScreen(c);
            if (sp == null) continue;
            vis++;
            minX = Math.min(minX, sp[0]);
            minY = Math.min(minY, sp[1]);
            maxX = Math.max(maxX, sp[0]);
            maxY = Math.max(maxY, sp[1]);
        }
        if (vis < 2) return null;
        if (maxX - minX < 10) {
            int m = (minX + maxX) / 2;
            minX = m - 5;
            maxX = m + 5;
        }
        if (maxY - minY < 10) {
            int m = (minY + maxY) / 2;
            minY = m - 5;
            maxY = m + 5;
        }
        return new int[]{minX, minY, maxX, maxY};
    }

    @Nullable
    public static Vec3[] worldCorners(Object ship) {
        if (ship == null) return null;
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        if (yard != null) {
            double pad = 0.10;
            double minX = yard.minX - pad, minY = yard.minY - pad, minZ = yard.minZ - pad;
            double maxX = yard.maxX + pad, maxY = yard.maxY + pad, maxZ = yard.maxZ + pad;
            Vec3[] c = new Vec3[]{
                    w(ship, minX, minY, minZ), w(ship, maxX, minY, minZ),
                    w(ship, maxX, minY, maxZ), w(ship, minX, minY, maxZ),
                    w(ship, minX, maxY, minZ), w(ship, maxX, maxY, minZ),
                    w(ship, maxX, maxY, maxZ), w(ship, minX, maxY, maxZ)
            };
            for (Vec3 v : c) {
                if (v == null) {
                    c = null;
                    break;
                }
            }
            if (c != null) return c;
        }
        AABB box = VS2ReflectionHelper.getShipAABB(ship);
        if (box == null) return null;
        box = box.inflate(0.12);
        return new Vec3[]{
                new Vec3(box.minX, box.minY, box.minZ), new Vec3(box.maxX, box.minY, box.minZ),
                new Vec3(box.maxX, box.minY, box.maxZ), new Vec3(box.minX, box.minY, box.maxZ),
                new Vec3(box.minX, box.maxY, box.minZ), new Vec3(box.maxX, box.maxY, box.minZ),
                new Vec3(box.maxX, box.maxY, box.maxZ), new Vec3(box.minX, box.maxY, box.maxZ)
        };
    }

    @Nullable
    public static int[] worldToScreen(Vec3 world) {
        if (world == null || mc.getWindow() == null) return null;
        int sw = Math.max(1, mc.getWindow().getGuiScaledWidth());
        int sh = Math.max(1, mc.getWindow().getGuiScaledHeight());
        return HudWorldProjector.projectOnScreen(mc, world, sw, sh);
    }

    @Nullable
    public static SensorFeedCache.AirborneFeed airborneFeedNearPod() {
        if (mc.level == null) return null;
        long own = ownShipId();
        long now = System.currentTimeMillis();
        SensorFeedCache.AirborneFeed best = null;
        double bestD = Double.MAX_VALUE;
        Vec3 origin = LaserPodClientController.getTipPos();
        if (origin == null || origin.lengthSqr() < 1) origin = mc.gameRenderer.getMainCamera().getPosition();
        for (SensorFeedCache.AirborneFeed f : SensorFeedCache.airborneFeeds()) {
            if (f == null || now - f.updatedAtMs > 4000L) continue;
            Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, f.pos);
            long sid = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
            if (own != 0L && sid != 0L && sid != own) continue;
            double d = f.radarPos != null ? f.radarPos.distanceToSqr(origin) : 0;
            if (best == null || d < bestD) {
                best = f;
                bestD = d;
            }
        }
        return best;
    }

    private static void startAcquire(long shipId, Vec3 from, Vec3 direction) {
        Track existing = TRACKS.get(shipId);
        if (existing != null && !existing.locked) return;
        // A replacement candidate never removes the previously valid track before success.
        TRACKS.entrySet().removeIf(entry -> !entry.getValue().primary);
        Track t = new Track(shipId);
        t.startMs = System.currentTimeMillis();
        t.durationMs = identMs(shipId, from);
        t.locked = false;
        t.primary = false;
        t.localPoint = surfaceLocal(shipId, from, direction);
        TRACKS.put(shipId, t);
        hold(shipId, t.durationMs + 2500);
        AgentDebugLog.emit("EO", "LaserPodTrackClient.startAcquire", "id",
                "{\"id\":" + shipId + ",\"ms\":" + t.durationMs + "}", true);
    }

    private static Vec3 surfaceLocal(long shipId, Vec3 from, Vec3 direction) {
        var hit = com.yourname.radaraddon.vs2.WorldShipRayClip.clip(mc.level, from,
                from.add(direction.normalize().scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE)), ownShipId());
        if (hit == null || hit.miss() || hit.shipId() != shipId) return null;
        Object ship = com.yourname.radaraddon.vs2.VsPhysics.shipById(mc.level, shipId);
        return ship == null ? null : com.yourname.radaraddon.vs2.VsPhysics.pointToLocal(ship, hit.location(), true);
    }

    public static Vec3 localSurface(long shipId) {
        Track track = TRACKS.get(shipId);
        return track == null ? null : track.localPoint;
    }

    private static int identMs(long shipId, Vec3 from) {
        Object ship = VS2ReflectionHelper.getShipById(mc.level, shipId);
        Vec3 pos = ship != null ? VS2ReflectionHelper.getShipPos(ship) : null;
        AABB box = ship != null ? VS2ReflectionHelper.getShipAABB(ship) : null;
        double dist = (pos != null && from != null) ? from.distanceTo(pos) : 400.0;
        double span = 24.0;
        if (box != null) {
            span = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize()));
        }
        double t = 0.28 + (dist / 900.0) * 1.55 + (28.0 / Math.max(8.0, span)) * 0.65;
        int ms = (int) Math.round(Mth.clamp(t, 0.35, 3.0) * 1000.0);
        return Math.min(MAX_ID_MS, ms);
    }

    private static void setPrimary(long shipId, boolean commit) {
        for (Track t : TRACKS.values()) {
            t.primary = t.shipId == shipId && t.locked;
        }
        Track t = TRACKS.get(shipId);
        if (t != null && t.locked) {
            TRACKS.remove(shipId);
            TRACKS.put(shipId, t);
        }
        if (commit && t != null && t.locked) {
            TRACKS.entrySet().removeIf(entry -> entry.getKey() != shipId);
            hold(shipId, 2500);
            if (MissileChaseCamController.isMitlSteer()) {
                MissileChaseCamController.applyVsTrack(shipId);
            } else LaserPodClientController.commitLock(shipId);
        }
    }

    private static void drop(long shipId) {
        Track gone = TRACKS.remove(shipId);
        boolean wasPrimary = gone != null && gone.primary;
        if (!wasPrimary) return;
        long next = 0L;
        for (Track t : TRACKS.values()) {
            if (t.locked) next = t.shipId;
        }
        if (next != 0L) {
            setPrimary(next, true);
        } else {
            hold(0L, 1000);
            LaserPodClientController.commitUnlock();
            if (MissileChaseCamController.isMitlSteer()) {
                MissileChaseCamController.applyVsTrack(0L);
            }
        }
    }

    private static void evictOldest() {
        Long first = null;
        for (Map.Entry<Long, Track> e : TRACKS.entrySet()) {
            if (e.getValue().primary) continue;
            first = e.getKey();
            break;
        }
        if (first == null) {
            for (Long id : TRACKS.keySet()) {
                first = id;
                break;
            }
        }
        if (first != null) TRACKS.remove(first);
    }

    public static long pickUnderReticle(Vec3 from, Vec3 dir) {
        if (from == null || dir == null || dir.lengthSqr() < 1.0e-8) return 0L;
        return pickVsShip(from, dir.normalize());
    }

    private static long pickVsShip(Vec3 from, Vec3 dir) {
        Vec3 to = from.add(dir.scale(LaserTargetingPodBlockEntity.MAX_LASE_RANGE));
        long own = ownShipId();
        var hit = com.yourname.radaraddon.vs2.WorldShipRayClip.clip(mc.level, from, to, own);
        return hit != null && hit.kind() == com.yourname.radaraddon.vs2.WorldShipRayKind.SHIP ? hit.shipId() : 0L;
    }

    public static long ownShipId() {
        if (mc.level == null) return 0L;
        BlockPos pod = LaserPodClientController.getActivePos();
        Object own = null;
        if (pod != null) own = VS2ReflectionHelper.getShipManagingPos(mc.level, pod);
        if (own == null && mc.player != null) {
            own = VS2ReflectionHelper.getShipManagingPos(mc.level, mc.player.blockPosition());
        }
        return own != null ? VS2ReflectionHelper.getShipId(own) : 0L;
    }

    public static float ownHeadingMc() {
        if (mc.level == null) return 0f;
        BlockPos pod = LaserPodClientController.getActivePos();
        Object ship = pod != null ? VS2ReflectionHelper.getShipManagingPos(mc.level, pod) : null;
        if (ship != null) {
            Vec3 fwd = VS2ReflectionHelper.getShipForward(ship);
            if (fwd != null && fwd.lengthSqr() > 1.0e-8) {
                return (float) Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
            }
        }
        return LaserPodClientController.getLookYaw();
    }

    public static float relBearingDeg(Vec3 from, Vec3 to, float ownYawMc) {
        Vec3 d = to.subtract(from);
        if (d.horizontalDistanceSqr() < 1.0e-8) return 0f;
        float tgt = (float) Math.toDegrees(Math.atan2(-d.x, d.z));
        return Mth.wrapDegrees(tgt - ownYawMc);
    }

    private static void refreshEmitters() {
        EMITTERS.clear();
        ownEsm = false;
        if (mc.level == null) return;
        Vec3 origin = LaserPodClientController.getTipPos();
        if (origin == null || origin.lengthSqr() < 1) {
            origin = mc.gameRenderer.getMainCamera().getPosition();
        }
        float hdg = ownHeadingMc();
        long own = ownShipId();
        int nShips = 0;
        for (Object ship : VS2ReflectionHelper.getAllShips(mc.level)) {
            if (++nShips > 18) break;
            long id = VS2ReflectionHelper.getShipId(ship);
            AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
            AABB box = yard != null ? yard : VS2ReflectionHelper.getShipAABB(ship);
            if (box == null) continue;
            if (id == own) {
                scanOwnEsm(mc.level, box, id);
                continue;
            }
            Vec3 sp = VS2ReflectionHelper.getShipPos(ship);
            if (sp != null && origin.distanceToSqr(sp) > 8.0e6) continue;
            scanRadars(mc.level, box, id, origin, hdg);
            if (EMITTERS.size() >= 24) break;
        }
        SensorFeedCache.AirborneFeed feed = airborneFeedNearPod();
        if (feed != null && feed.hasEsm && feed.esmPlots != null) {
            for (AirborneEsmPlotSnap p : feed.esmPlots) {
                if (p == null) continue;
                if (own != 0L && p.shipId() == own) continue;
                boolean dup = false;
                for (Emitter e : EMITTERS) {
                    if (e.shipId == p.shipId() && e.kind == p.kind()) {
                        dup = true;
                        break;
                    }
                }
                if (dup) continue;
                Vec3 wp = new Vec3(p.x(), p.y(), p.z());
                double dist = origin.distanceTo(wp);
                EMITTERS.add(new Emitter(wp, p.kind(), p.shipId(), dist,
                        relBearingDeg(origin, wp, hdg), kindLabel(p.kind())));
                ownEsm = true;
            }
        }
    }

    private static void scanOwnEsm(Level level, AABB box, long shipId) {
        int minCx = ((int) Math.floor(box.minX) - 1) >> 4;
        int maxCx = ((int) Math.floor(box.maxX) + 1) >> 4;
        int minCz = ((int) Math.floor(box.minZ) - 1) >> 4;
        int maxCz = ((int) Math.floor(box.maxZ) + 1) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!sameShip(be, shipId)) continue;
                    if (be instanceof ESMBlockEntity e && e.isPowered()) ownEsm = true;
                    if (be instanceof AIESMBlockEntity a && a.isPowered()) ownEsm = true;
                    if (ownEsm) return;
                }
            }
        }
    }

    private static void scanRadars(Level level, AABB box, long shipId, Vec3 origin, float hdg) {
        int minCx = ((int) Math.floor(box.minX) - 1) >> 4;
        int maxCx = ((int) Math.floor(box.maxX) + 1) >> 4;
        int minCz = ((int) Math.floor(box.minZ) - 1) >> 4;
        int maxCz = ((int) Math.floor(box.maxZ) + 1) >> 4;
        for (int cx = minCx; cx <= maxCx; cx++) {
            for (int cz = minCz; cz <= maxCz; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!sameShip(be, shipId)) continue;
                    byte kind;
                    if (be instanceof SearchRadarBlockEntity s && s.isPowered()) kind = 0;
                    else if (be instanceof TrackingRadarBlockEntity t && t.isPowered()) kind = 1;
                    else if (be instanceof AirborneRadarBlockEntity a && a.isPowered()) kind = 2;
                    else continue;
                    Vec3 wp = worldBe(be);
                    if (wp == null) continue;
                    double dist = origin.distanceTo(wp);
                    if (dist < 12 || dist > 8000) continue;
                    EMITTERS.add(new Emitter(wp, kind, shipId, dist,
                            relBearingDeg(origin, wp, hdg), kindLabel(kind)));
                    if (EMITTERS.size() >= 24) return;
                }
            }
        }
    }

    private static boolean sameShip(BlockEntity be, long shipId) {
        if (be == null || be.getLevel() == null || shipId == 0L) return false;
        Object ship = VS2ReflectionHelper.getShipManagingPos(be.getLevel(), be.getBlockPos());
        return ship != null && VS2ReflectionHelper.getShipId(ship) == shipId;
    }

    @Nullable
    private static Vec3 worldBe(BlockEntity be) {
        BlockPos p = be.getBlockPos();
        if (be.getLevel() == null) return Vec3.atCenterOf(p);
        Object ship = VS2ReflectionHelper.getShipManagingPos(be.getLevel(), p);
        if (ship != null) {
            Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship, p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5);
            if (w != null) return w;
        }
        return Vec3.atCenterOf(p);
    }

    private static String kindLabel(byte kind) {
        return switch (kind) {
            case 1 -> "STT";
            case 2 -> "AEW";
            default -> "SRCH";
        };
    }

    private static Vec3 w(Object ship, double x, double y, double z) {
        return VS2ReflectionHelper.shipyardPosToWorld(ship, x, y, z);
    }
}
