package com.yourname.radaraddon.client.worldmap;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.client.GuiShaderSafeMesh;
import com.yourname.radaraddon.client.display.PixelCanvas;
import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.client.screen.RadarWorkstationUi;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongPredicate;

/**
 * 世界图上的 VS 舰：实时叠加，不写入地形缓存。
 * 缩远画船坞 AABB 投影；靠近且船坞区块已加载时按柱顶着色。
 */
public final class WorldMapShips {

    public static String hoverSlug = "";
    public static long hoverId;

    private static final ThreadLocal<Boolean> QUIET = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final Map<Long, HullSnap> HULL = new HashMap<>();
    /** 机载 GPS 上本 tick 已经重采过一艘，其余继续用旧快照。 */
    private static long hullRefreshTick = Long.MIN_VALUE;

    private WorldMapShips() {}

    /** 电台 COP 期间藏 VS slug / FND 字，船体轮廓仍画。机载 GPS 不要调用。 */
    public static void beginQuiet() {
        QUIET.set(Boolean.TRUE);
    }

    public static void endQuiet() {
        QUIET.set(Boolean.FALSE);
    }

    public static boolean quiet() {
        return Boolean.TRUE.equals(QUIET.get());
    }

    public static void clear() {
        HULL.clear();
        WorldMapHullSheet.clear();
        hoverSlug = "";
        hoverId = 0;
    }

    public static void draw(GuiGraphics g, int x, int y, int w, int h, WorldMapView view, int mx, int my) {
        draw(g, x, y, w, h, view, mx, my, null);
    }

    /**
     * @param allow 非空时只画通过的舰；站台 GPS 用来限制成 AESA 接触。
     */
    public static void draw(GuiGraphics g, int x, int y, int w, int h, WorldMapView view, int mx, int my,
                            @Nullable LongPredicate allow) {
        hoverSlug = "";
        hoverId = 0;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !VS2ReflectionHelper.isVS2Present()) return;
        g.enableScissor(x, y, x + w, y + h);
        WorldMapHullSheet.beginPass();
        try {
            long own = ownShipId(mc);
            double left = view.camX - (w * 0.5) / view.pxPerBlock;
            double top = view.camZ - (h * 0.5) / view.pxPerBlock;
            double right = view.camX + (w * 0.5) / view.pxPerBlock;
            double bottom = view.camZ + (h * 0.5) / view.pxPerBlock;
            int drawn = 0;
            for (Object ship : VS2ReflectionHelper.getAllShips(mc.level)) {
                if (drawn >= 80) break;
                long id = VS2ReflectionHelper.getShipId(ship);
                if (id <= 0) continue;
                if (allow != null && !allow.test(id)) continue;
                Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
                if (pos == null || !Double.isFinite(pos.x) || !Double.isFinite(pos.z)) continue;
                AABB worldBox = VS2ReflectionHelper.getShipAABB(ship);
                if (worldBox != null) {
                    if (worldBox.maxX < left || worldBox.minX > right
                            || worldBox.maxZ < top || worldBox.minZ > bottom) continue;
                } else if (pos.x < left - 64 || pos.x > right + 64 || pos.z < top - 64 || pos.z > bottom + 64) {
                    continue;
                }
                boolean mine = id == own;
                boolean friend = !mine && WorldMapSaClient.isFriend(id);
                drawOne(g, mc.level, ship, pos, view, x, y, w, h, mx, my, mine, friend, mc.font);
                drawn++;
            }
        } finally {
            g.disableScissor();
        }
    }

    /**
     * GPS 同款平面船体画到像素画布（战略桌墙屏没有 GuiGraphics）。
     * 柱顶着色 + 船坞→世界投影，不是等轴测体素。
     */
    public static boolean paintPlanar(PixelCanvas c, int x, int y, int w, int h,
                                      WorldMapView view, Object ship, Vec3 pos,
                                      boolean mine, boolean selected) {
        if (c == null || view == null || ship == null || pos == null) return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return false;
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        HullSnap hull = yard == null ? null : hullOf(mc.level, ship, yard);
        double ox = 0, oz = 0;
        if (WorldMapEngine.INSTANCE.heightKnownAt(Mth.floor(pos.x), Mth.floor(pos.z))) {
            int gy = WorldMapEngine.INSTANCE.heightAt(Mth.floor(pos.x), Mth.floor(pos.z));
            double alt = Mth.clamp(pos.y - gy, 1.2, 36.0);
            double min = 2.2 / Math.max(view.pxPerBlock, 0.2);
            ox = Math.max(min * 0.35, alt * 0.16);
            oz = Math.max(min, alt * 0.42);
        }
        boolean solid = hull != null && hull.n >= 8;
        if (solid) {
            blitHull(c, ship, hull, view, x, y, w, h, ox, oz, selected);
        } else if (yard != null) {
            int fill = mine ? 0xE8243C34 : 0xE8182848;
            int edge = selected ? 0xFFFFFF66 : (mine ? RadarWorkstationUi.MIL_PHOS : HmdSymbology.FRIEND);
            blitFootprint(c, ship, yard, view, x, y, w, h, fill, edge, ox, oz);
        } else {
            return false;
        }
        int[] s = view.worldToScreen(pos.x, pos.z, x, y, w, h);
        Vec3 fwd = VS2ReflectionHelper.getShipForward(ship);
        float yaw = 0f;
        if (fwd != null && fwd.lengthSqr() > 1e-6) {
            yaw = (float) Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
        }
        double rad = Math.toRadians(yaw);
        int len = mine ? 9 : 7;
        int x2 = s[0] - (int) (Math.sin(rad) * len);
        int y2 = s[1] + (int) (Math.cos(rad) * len);
        int tick = selected ? 0xFFFFFF66 : (mine ? RadarWorkstationUi.MIL_PHOS : HmdSymbology.FRIEND);
        c.fill(s[0] - 1, s[1] - 1, s[0] + 2, s[1] + 2, tick);
        c.line(s[0], s[1], x2, y2, tick);
        return true;
    }

    public static long pick(WorldMapView view, int x, int y, int w, int h, double mx, double my) {
        return pick(view, x, y, w, h, mx, my, 8, 14);
    }

    /**
     * 点选 VS 船：点在船坞投影盒上才锁，禁止用世界物理 AABB / 大圆半径。
     * 膨胀盒会盖住整张 GPS 图，定点之后再点地面全变成锁同一艘船。
     */
    public static long pick(WorldMapView view, int x, int y, int w, int h, double mx, double my,
                            double minR, double maxR) {
        return pick(view, x, y, w, h, mx, my, minR, maxR, null);
    }

    public static long pick(WorldMapView view, int x, int y, int w, int h, double mx, double my,
                            double minR, double maxR, @Nullable LongPredicate allow) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || view == null || !VS2ReflectionHelper.isVS2Present()) return 0;
        long own = ownShipId(mc);
        long best = 0;
        double bestArea = Double.MAX_VALUE;
        double bestD = Double.MAX_VALUE;
        double pad = Mth.clamp(minR, 6.0, 12.0);
        double cap = Mth.clamp(maxR, pad, 18.0);
        for (Object ship : VS2ReflectionHelper.getAllShips(mc.level)) {
            long id = VS2ReflectionHelper.getShipId(ship);
            if (id <= 0 || id == own) continue;
            if (allow != null && !allow.test(id)) continue;
            Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
            if (pos == null) continue;
            int[] s = view.worldToScreen(pos.x, pos.z, x, y, w, h);
            double d = Math.hypot(s[0] - mx, s[1] - my);
            double area = hullScreenHit(view, ship, pos, x, y, w, h, mx, my, pad, cap);
            if (area < 0.0) continue;
            if (area < bestArea || (area == bestArea && d < bestD)) {
                bestArea = area;
                bestD = d;
                best = id;
            }
        }
        return best;
    }

    /** 命中则返回屏幕面积（小船优先），未命中返回 -1。 */
    private static double hullScreenHit(WorldMapView view, Object ship, Vec3 pos,
                                        int x, int y, int w, int h, double mx, double my,
                                        double pad, double cap) {
        int[] s = view.worldToScreen(pos.x, pos.z, x, y, w, h);
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        int x0 = s[0];
        int y0 = s[1];
        int x1 = s[0];
        int y1 = s[1];
        boolean box = false;
        if (yard != null) {
            double midY = 0.5 * (yard.minY + yard.maxY);
            double[] cx = {yard.minX, yard.maxX, yard.minX, yard.maxX};
            double[] cz = {yard.minZ, yard.minZ, yard.maxZ, yard.maxZ};
            int minSx = Integer.MAX_VALUE;
            int minSy = Integer.MAX_VALUE;
            int maxSx = Integer.MIN_VALUE;
            int maxSy = Integer.MIN_VALUE;
            for (int i = 0; i < 4; i++) {
                Vec3 wp = VS2ReflectionHelper.shipyardPosToWorld(ship, cx[i], midY, cz[i]);
                if (wp == null) continue;
                int[] p = view.worldToScreen(wp.x, wp.z, x, y, w, h);
                minSx = Math.min(minSx, p[0]);
                minSy = Math.min(minSy, p[1]);
                maxSx = Math.max(maxSx, p[0]);
                maxSy = Math.max(maxSy, p[1]);
                box = true;
            }
            if (box) {
                x0 = minSx;
                y0 = minSy;
                x1 = maxSx;
                y1 = maxSy;
            }
        }
        int bw = Math.max(0, x1 - x0);
        int bh = Math.max(0, y1 - y0);
        boolean huge = box && (bw > w * 0.85 || bh > h * 0.85);
        if (huge || !box) {
            double r = huge ? pad : cap;
            if (Math.hypot(s[0] - mx, s[1] - my) > r) return -1.0;
            return r * r;
        }
        if (mx < x0 - pad || mx > x1 + pad || my < y0 - pad || my > y1 + pad) return -1.0;
        return Math.max(64.0, (bw + pad * 2.0) * (bh + pad * 2.0));
    }

    /** 点在本舰投影上：GPS 不能把落点设成本体。 */
    public static boolean hitOwn(WorldMapView view, int x, int y, int w, int h, double mx, double my) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || view == null || !VS2ReflectionHelper.isVS2Present()) return false;
        long own = ownShipId(mc);
        if (own <= 0) return false;
        for (Object ship : VS2ReflectionHelper.getAllShips(mc.level)) {
            if (VS2ReflectionHelper.getShipId(ship) != own) continue;
            AABB world = VS2ReflectionHelper.getShipAABB(ship);
            if (world != null) {
                int[] a = view.worldToScreen(world.minX, world.minZ, x, y, w, h);
                int[] b = view.worldToScreen(world.maxX, world.maxZ, x, y, w, h);
                int x0 = Math.min(a[0], b[0]) - 6;
                int x1 = Math.max(a[0], b[0]) + 6;
                int y0 = Math.min(a[1], b[1]) - 6;
                int y1 = Math.max(a[1], b[1]) + 6;
                if (mx >= x0 && mx <= x1 && my >= y0 && my <= y1) return true;
            }
            Vec3 pos = VS2ReflectionHelper.getShipPos(ship);
            if (pos == null) return false;
            int[] s = view.worldToScreen(pos.x, pos.z, x, y, w, h);
            return Math.hypot(s[0] - mx, s[1] - my) < 22;
        }
        return false;
    }

    private static void drawOne(GuiGraphics g, ClientLevel level, Object ship, Vec3 pos,
                                WorldMapView view, int x, int y, int w, int h,
                                int mx, int my, boolean mine, boolean friend, Font font) {
        AABB yard = VS2ReflectionHelper.getShipyardAABB(ship);
        int fill = mine ? 0xE8243C34 : (friend ? 0xE8182848 : 0xE85A6570);
        int edge = mine ? RadarWorkstationUi.MIL_PHOS
                : (friend ? HmdSymbology.FRIEND : RadarWorkstationUi.MIL_AMBER);
        HullSnap hull = yard == null ? null : hullOf(level, ship, yard);
        boolean solid = hull != null && hull.n >= 8;
        double ox = 0, oz = 0;
        if (pos != null && WorldMapEngine.INSTANCE.heightKnownAt(Mth.floor(pos.x), Mth.floor(pos.z))) {
            int gy = WorldMapEngine.INSTANCE.heightAt(Mth.floor(pos.x), Mth.floor(pos.z));
            double alt = Mth.clamp(pos.y - gy, 1.2, 36.0);
            double min = 2.2 / Math.max(view.pxPerBlock, 0.2);
            ox = Math.max(min * 0.35, alt * 0.16);
            oz = Math.max(min, alt * 0.42);
        }
        if (solid) {
            // 界面地图和机载面板同走烤图；逐柱即时网格在界面里会丢，只作烤图失败的兜底。
            boolean baked = WorldMapHullSheet.draw(g, VS2ReflectionHelper.getShipId(ship), ship,
                    hull.sx, hull.sy, hull.sz, hull.rgb, hull.n, hull.step, hull.fp, hull.tick,
                    view, x, y, w, h, ox, oz);
            if (!baked) drawHull(g, ship, hull, view, x, y, w, h, ox, oz);
        } else if (yard != null) {
            drawFootprint(g, ship, yard, view, x, y, w, h, fill, edge, ox, oz);
        }
        int[] s = view.worldToScreen(pos.x, pos.z, x, y, w, h);
        Vec3 fwd = VS2ReflectionHelper.getShipForward(ship);
        float yaw = 0f;
        if (fwd != null && fwd.lengthSqr() > 1e-6) {
            yaw = (float) Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
        }
        double rad = Math.toRadians(yaw);
        int len = mine ? 9 : 7;
        int x2 = s[0] - (int) (Math.sin(rad) * len);
        int y2 = s[1] + (int) (Math.cos(rad) * len);
        g.fill(s[0] - 1, s[1] - 1, s[0] + 2, s[1] + 2, edge);
        line(g, s[0], s[1], x2, y2, edge);
        boolean hover = Math.hypot(s[0] - mx, s[1] - my) < 14;
        boolean show = !quiet() && (hover || mine || friend || view.pxPerBlock >= 0.35);
        String slug = hover || show ? VS2ReflectionHelper.getShipSlug(ship) : null;
        if (hover) {
            hoverSlug = slug;
            hoverId = VS2ReflectionHelper.getShipId(ship);
        }
        if (show && slug != null && !slug.isBlank()) {
            com.yourname.radaraddon.client.MapLabel.drawShip(g, font, slug, s[0] + 6, s[1] - 10, edge, x, y, w, h);
        }
        if (friend) {
            HmdSymbology.drawIffFriend(g, s[0], s[1], 5, HmdSymbology.FRIEND);
            if (!quiet()) {
                com.yourname.radaraddon.client.MapLabel.drawShip(g, font, "FND", s[0] + 6, s[1] + 1, HmdSymbology.FRIEND, x, y, w, h);
            }
        }
    }

    /**
     * 船坞块在超远 claim 坐标，{@code getChunkNow} 只看玩家附近，会漏船体。
     * 走 {@code Level.getBlockState}（VS mixin 能读到船坞块），结果按舰缓存。
     */
    private static HullSnap hullOf(ClientLevel level, Object ship, AABB yard) {
        long id = VS2ReflectionHelper.getShipId(ship);
        int fp = aabbFp(yard);
        long now = level.getGameTime();
        HullSnap old = HULL.get(id);
        boolean hud = WorldMapEngine.INSTANCE.hudPanel;
        int ttl = (old != null && old.n > 0) ? 40 : 8;
        if (old != null && old.fp == fp && now - old.tick < ttl) return old;
        if (hud) {
            if (hullRefreshTick == now) return old;
            hullRefreshTick = now;
        }
        HullSnap snap = sampleHull(level, yard, fp, now);
        if (snap.n < 8 && old != null && old.n >= 8 && old.fp == fp) {
            // 船坞盒没变却一根柱都没采到：多半是船坞区块这一刻读不到，留着上一份船体。
            old.tick = now;
            return old;
        }
        HULL.put(id, snap);
        return snap;
    }

    /** 一次扫完整艘船。柱数只受 6000 上限的步长约束，不再按 tick 拆开。 */
    private static HullSnap sampleHull(ClientLevel level, AABB yard, int fp, long now) {
        int minX = Mth.floor(yard.minX);
        int maxX = Mth.ceil(yard.maxX);
        int minZ = Mth.floor(yard.minZ);
        int maxZ = Mth.ceil(yard.maxZ);
        int minY = Mth.floor(yard.minY);
        int maxY = Mth.floor(yard.maxY);
        int spanX = Math.max(1, maxX - minX);
        int spanZ = Math.max(1, maxZ - minZ);
        int step = 1;
        while ((spanX / step) * (spanZ / step) > 6000) step++;
        int cap = ((spanX / step) + 2) * ((spanZ / step) + 2);
        HullSnap snap = new HullSnap();
        snap.fp = fp;
        snap.step = step;
        snap.sx = new int[cap];
        snap.sy = new int[cap];
        snap.sz = new int[cap];
        snap.rgb = new int[cap];
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        int n = 0;
        for (int sz = minZ; sz < maxZ && n < cap; sz += step) {
            for (int sx = minX; sx < maxX && n < cap; sx += step) {
                int top = columnTopY(level, sx, sz, minY, maxY, mp);
                if (top < minY) continue;
                mp.set(sx, top, sz);
                BlockState st = level.getBlockState(mp);
                int col = WorldMapAppearance.color(level, mp, st, false);
                if (col == 0) continue;
                snap.sx[n] = sx;
                snap.sy[n] = top;
                snap.sz[n] = sz;
                snap.rgb[n] = col;
                n++;
            }
        }
        snap.n = n;
        snap.tick = now;
        return snap;
    }

    private static int aabbFp(AABB y) {
        return Mth.floor(y.minX) * 31 + Mth.floor(y.minY) * 17 + Mth.floor(y.minZ)
                + Mth.ceil(y.maxX) * 13 + Mth.ceil(y.maxY) * 7 + Mth.ceil(y.maxZ);
    }

    private static int columnTopY(ClientLevel level, int sx, int sz, int minY, int maxY,
                                  BlockPos.MutableBlockPos mp) {
        int y1 = Math.min(maxY, level.getMaxBuildHeight() - 1);
        int y0 = Math.max(minY, level.getMinBuildHeight());
        for (int y = y1; y >= y0; y--) {
            mp.set(sx, y, sz);
            BlockState st = level.getBlockState(mp);
            if (!st.isAir() && !WorldMapAppearance.skippable(st)) return y;
        }
        return minY - 1;
    }

    private static void drawHull(GuiGraphics g, Object ship, HullSnap hull,
                                 WorldMapView view, int x, int y, int w, int h,
                                 double ox, double oz) {
        Xform xf = Xform.bind(ship);
        if (xf == null) return;
        HashMap<Long, Integer> grid = new HashMap<>(Math.max(16, hull.n * 2));
        double[] tmp = new double[3];
        for (int i = 0; i < hull.n; i++) {
            if (!xf.apply(hull.sx[i] + 0.5, hull.sy[i] + 0.5, hull.sz[i] + 0.5, tmp)) continue;
            long k = pack(Mth.floor(tmp[0]), Mth.floor(tmp[2]));
            int yy = Mth.floor(tmp[1]);
            Integer old = grid.get(k);
            if (old == null || yy > old) grid.put(k, yy);
        }
        double pad = hull.step * 0.08;
        double[] a = new double[3];
        double[] b = new double[3];
        double[] c = new double[3];
        double[] d = new double[3];
        float[] sa = new float[2];
        float[] sb = new float[2];
        float[] sc = new float[2];
        float[] sd = new float[2];
        float[] sxs = new float[hull.n * 4];
        float[] szs = new float[hull.n * 4];
        int sn = 0;
        for (int i = 0; i < hull.n; i++) {
            double yb = hull.sy[i] + 0.5;
            double x0 = hull.sx[i];
            double z0 = hull.sz[i];
            double x1 = hull.sx[i] + hull.step;
            double z1 = hull.sz[i] + hull.step;
            if (xf.apply(x0, yb, z0, a)) { sxs[sn] = (float) a[0]; szs[sn] = (float) a[2]; sn++; }
            if (xf.apply(x1, yb, z0, b)) { sxs[sn] = (float) b[0]; szs[sn] = (float) b[2]; sn++; }
            if (xf.apply(x1, yb, z1, c)) { sxs[sn] = (float) c[0]; szs[sn] = (float) c[2]; sn++; }
            if (xf.apply(x0, yb, z1, d)) { sxs[sn] = (float) d[0]; szs[sn] = (float) d[2]; sn++; }
        }
        fillConvexShadow(g, view, x, y, w, h, sxs, szs, sn, ox, oz);

        Matrix4f mat = g.pose().last().pose();
        VertexConsumer vc = GuiShaderSafeMesh.quads(g);
        for (int i = 0; i < hull.n; i++) {
            double yb = hull.sy[i] + 0.5;
            double x0 = hull.sx[i] - pad;
            double z0 = hull.sz[i] - pad;
            double x1 = hull.sx[i] + hull.step + pad;
            double z1 = hull.sz[i] + hull.step + pad;
            if (!xf.apply(x0, yb, z0, a)) continue;
            if (!xf.apply(x1, yb, z0, b)) continue;
            if (!xf.apply(x1, yb, z1, c)) continue;
            if (!xf.apply(x0, yb, z1, d)) continue;
            view.worldToScreenF(a[0], a[2], x, y, w, h, sa);
            view.worldToScreenF(b[0], b[2], x, y, w, h, sb);
            view.worldToScreenF(c[0], c[2], x, y, w, h, sc);
            view.worldToScreenF(d[0], d[2], x, y, w, h, sd);
            float m = 1f;
            if (xf.apply(hull.sx[i] + 0.5, hull.sy[i] + 0.5, hull.sz[i] + 0.5, tmp)) {
                int wx = Mth.floor(tmp[0]);
                int wz = Mth.floor(tmp[2]);
                int yy = Mth.floor(tmp[1]);
                int nH = grid.getOrDefault(pack(wx, wz - 1), yy);
                int wH = grid.getOrDefault(pack(wx - 1, wz), yy);
                float slope = (yy - nH) * 0.10f + (yy - wH) * 0.04f;
                float drop = 0f;
                int dn = nH - yy;
                if (dn >= 2) drop = Mth.clamp(dn * 0.05f, 0f, 0.32f);
                m = Mth.clamp(0.94f + slope - drop, 0.62f, 1.10f);
            }
            int col = hull.rgb[i];
            float cr = Mth.clamp(((col >>> 16) & 0xFF) / 255f * m, 0f, 1f);
            float cg = Mth.clamp(((col >>> 8) & 0xFF) / 255f * m, 0f, 1f);
            float cb = Mth.clamp((col & 0xFF) / 255f * m, 0f, 1f);
            GuiShaderSafeMesh.quad(vc, mat, sa[0], sa[1], sb[0], sb[1], sc[0], sc[1], sd[0], sd[1], cr, cg, cb, 1f);
        }
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    /** 整块剪影影子，避免逐格半透明叠成网格。 */
    static void fillConvexShadow(GuiGraphics g, WorldMapView view, int x, int y, int w, int h,
                                 float[] xs, float[] zs, int n, double ox, double oz) {
        if (n < 3) return;
        int[] hull = convexHull(xs, zs, n);
        if (hull == null || hull.length < 3) return;
        Matrix4f mat = g.pose().last().pose();
        VertexConsumer vc = GuiShaderSafeMesh.quads(g);
        float[] p0 = new float[2];
        float[] p1 = new float[2];
        float[] p2 = new float[2];
        view.worldToScreenF(xs[hull[0]] + ox, zs[hull[0]] + oz, x, y, w, h, p0);
        for (int i = 1; i < hull.length - 1; i++) {
            view.worldToScreenF(xs[hull[i]] + ox, zs[hull[i]] + oz, x, y, w, h, p1);
            view.worldToScreenF(xs[hull[i + 1]] + ox, zs[hull[i + 1]] + oz, x, y, w, h, p2);
            GuiShaderSafeMesh.tri(vc, mat, p0[0], p0[1], p1[0], p1[1], p2[0], p2[1], 0.02f, 0.03f, 0.02f, 0.38f);
        }
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    private static int[] convexHull(float[] xs, float[] zs, int n) {
        Integer[] idx = new Integer[n];
        for (int i = 0; i < n; i++) idx[i] = i;
        java.util.Arrays.sort(idx, (i, j) -> {
            int c = Float.compare(xs[i], xs[j]);
            return c != 0 ? c : Float.compare(zs[i], zs[j]);
        });
        int[] lower = new int[n];
        int ls = 0;
        for (int k = 0; k < n; k++) {
            int i = idx[k];
            while (ls >= 2 && cross(xs, zs, lower[ls - 2], lower[ls - 1], i) <= 0) ls--;
            lower[ls++] = i;
        }
        int[] upper = new int[n];
        int us = 0;
        for (int k = n - 1; k >= 0; k--) {
            int i = idx[k];
            while (us >= 2 && cross(xs, zs, upper[us - 2], upper[us - 1], i) <= 0) us--;
            upper[us++] = i;
        }
        int hn = ls + us - 2;
        if (hn < 3) return null;
        int[] hull = new int[hn];
        System.arraycopy(lower, 0, hull, 0, ls - 1);
        System.arraycopy(upper, 0, hull, ls - 1, us - 1);
        return hull;
    }

    private static float cross(float[] xs, float[] zs, int a, int b, int c) {
        return (xs[b] - xs[a]) * (zs[c] - zs[a]) - (zs[b] - zs[a]) * (xs[c] - xs[a]);
    }

    private static long pack(int x, int z) {
        return ((long) x << 32) ^ (z & 0xFFFFFFFFL);
    }

    private static void blitHull(PixelCanvas c, Object ship, HullSnap hull,
                                 WorldMapView view, int x, int y, int w, int h,
                                 double ox, double oz, boolean selected) {
        Xform xf = Xform.bind(ship);
        if (xf == null) return;
        HashMap<Long, Integer> grid = new HashMap<>(Math.max(16, hull.n * 2));
        double[] tmp = new double[3];
        for (int i = 0; i < hull.n; i++) {
            if (!xf.apply(hull.sx[i] + 0.5, hull.sy[i] + 0.5, hull.sz[i] + 0.5, tmp)) continue;
            long k = pack(Mth.floor(tmp[0]), Mth.floor(tmp[2]));
            int yy = Mth.floor(tmp[1]);
            Integer old = grid.get(k);
            if (old == null || yy > old) grid.put(k, yy);
        }
        double pad = hull.step * 0.08;
        double[] a = new double[3];
        double[] b = new double[3];
        double[] cc = new double[3];
        double[] d = new double[3];
        float[] sa = new float[2];
        float[] sb = new float[2];
        float[] sc = new float[2];
        float[] sd = new float[2];
        float[] sxs = new float[hull.n * 4];
        float[] szs = new float[hull.n * 4];
        int sn = 0;
        for (int i = 0; i < hull.n; i++) {
            double yb = hull.sy[i] + 0.5;
            double x0 = hull.sx[i];
            double z0 = hull.sz[i];
            double x1 = hull.sx[i] + hull.step;
            double z1 = hull.sz[i] + hull.step;
            if (xf.apply(x0, yb, z0, a)) { sxs[sn] = (float) a[0]; szs[sn] = (float) a[2]; sn++; }
            if (xf.apply(x1, yb, z0, b)) { sxs[sn] = (float) b[0]; szs[sn] = (float) b[2]; sn++; }
            if (xf.apply(x1, yb, z1, cc)) { sxs[sn] = (float) cc[0]; szs[sn] = (float) cc[2]; sn++; }
            if (xf.apply(x0, yb, z1, d)) { sxs[sn] = (float) d[0]; szs[sn] = (float) d[2]; sn++; }
        }
        blitConvexShadow(c, view, x, y, w, h, sxs, szs, sn, ox, oz);

        int clipX1 = x + w;
        int clipY1 = y + h;
        for (int i = 0; i < hull.n; i++) {
            double yb = hull.sy[i] + 0.5;
            double x0 = hull.sx[i] - pad;
            double z0 = hull.sz[i] - pad;
            double x1 = hull.sx[i] + hull.step + pad;
            double z1 = hull.sz[i] + hull.step + pad;
            if (!xf.apply(x0, yb, z0, a)) continue;
            if (!xf.apply(x1, yb, z0, b)) continue;
            if (!xf.apply(x1, yb, z1, cc)) continue;
            if (!xf.apply(x0, yb, z1, d)) continue;
            view.worldToScreenF(a[0], a[2], x, y, w, h, sa);
            view.worldToScreenF(b[0], b[2], x, y, w, h, sb);
            view.worldToScreenF(cc[0], cc[2], x, y, w, h, sc);
            view.worldToScreenF(d[0], d[2], x, y, w, h, sd);
            float m = 1f;
            if (xf.apply(hull.sx[i] + 0.5, hull.sy[i] + 0.5, hull.sz[i] + 0.5, tmp)) {
                int wx = Mth.floor(tmp[0]);
                int wz = Mth.floor(tmp[2]);
                int yy = Mth.floor(tmp[1]);
                int nH = grid.getOrDefault(pack(wx, wz - 1), yy);
                int wH = grid.getOrDefault(pack(wx - 1, wz), yy);
                float slope = (yy - nH) * 0.10f + (yy - wH) * 0.04f;
                float drop = 0f;
                int dn = nH - yy;
                if (dn >= 2) drop = Mth.clamp(dn * 0.05f, 0f, 0.32f);
                m = Mth.clamp(0.94f + slope - drop, 0.62f, 1.10f);
            }
            if (selected) m = Math.min(1.18f, m + 0.12f);
            int col = hull.rgb[i];
            int cr = Mth.clamp((int) (((col >>> 16) & 0xFF) * m), 0, 255);
            int cg = Mth.clamp((int) (((col >>> 8) & 0xFF) * m), 0, 255);
            int cb = Mth.clamp((int) ((col & 0xFF) * m), 0, 255);
            if (selected) {
                cr = Math.min(255, cr + 28);
                cg = Math.min(255, cg + 18);
            }
            int argb = 0xFF000000 | (cr << 16) | (cg << 8) | cb;
            fillQuadPx(c, sa, sb, sc, sd, x, y, clipX1, clipY1, argb);
        }
    }

    private static void blitConvexShadow(PixelCanvas c, WorldMapView view, int x, int y, int w, int h,
                                         float[] xs, float[] zs, int n, double ox, double oz) {
        if (n < 3) return;
        int[] hull = convexHull(xs, zs, n);
        if (hull == null || hull.length < 3) return;
        float[] p0 = new float[2];
        float[] p1 = new float[2];
        float[] p2 = new float[2];
        view.worldToScreenF(xs[hull[0]] + ox, zs[hull[0]] + oz, x, y, w, h, p0);
        int clipX1 = x + w;
        int clipY1 = y + h;
        for (int i = 1; i < hull.length - 1; i++) {
            view.worldToScreenF(xs[hull[i]] + ox, zs[hull[i]] + oz, x, y, w, h, p1);
            view.worldToScreenF(xs[hull[i + 1]] + ox, zs[hull[i + 1]] + oz, x, y, w, h, p2);
            fillTriPx(c, p0[0], p0[1], p1[0], p1[1], p2[0], p2[1], x, y, clipX1, clipY1, 0x61050808);
        }
    }

    private static void blitFootprint(PixelCanvas c, Object ship, AABB yard, WorldMapView view,
                                      int x, int y, int w, int h, int fill, int edge,
                                      double ox, double oz) {
        double midY = (yard.minY + yard.maxY) * 0.5;
        Vec3 c00 = VS2ReflectionHelper.shipyardPosToWorld(ship, yard.minX, midY, yard.minZ);
        Vec3 c10 = VS2ReflectionHelper.shipyardPosToWorld(ship, yard.maxX, midY, yard.minZ);
        Vec3 c11 = VS2ReflectionHelper.shipyardPosToWorld(ship, yard.maxX, midY, yard.maxZ);
        Vec3 c01 = VS2ReflectionHelper.shipyardPosToWorld(ship, yard.minX, midY, yard.maxZ);
        if (c00 == null || c10 == null || c11 == null || c01 == null) return;
        float[] a = new float[2], b = new float[2], cc = new float[2], d = new float[2];
        float[] as = new float[2], bs = new float[2], cs = new float[2], ds = new float[2];
        view.worldToScreenF(c00.x, c00.z, x, y, w, h, a);
        view.worldToScreenF(c10.x, c10.z, x, y, w, h, b);
        view.worldToScreenF(c11.x, c11.z, x, y, w, h, cc);
        view.worldToScreenF(c01.x, c01.z, x, y, w, h, d);
        view.worldToScreenF(c00.x + ox, c00.z + oz, x, y, w, h, as);
        view.worldToScreenF(c10.x + ox, c10.z + oz, x, y, w, h, bs);
        view.worldToScreenF(c11.x + ox, c11.z + oz, x, y, w, h, cs);
        view.worldToScreenF(c01.x + ox, c01.z + oz, x, y, w, h, ds);
        int x1 = x + w, y1 = y + h;
        fillQuadPx(c, as, bs, cs, ds, x, y, x1, y1, 0x5C000000);
        fillQuadPx(c, a, b, cc, d, x, y, x1, y1, fill);
        c.line(Math.round(a[0]), Math.round(a[1]), Math.round(b[0]), Math.round(b[1]), edge);
        c.line(Math.round(b[0]), Math.round(b[1]), Math.round(cc[0]), Math.round(cc[1]), edge);
        c.line(Math.round(cc[0]), Math.round(cc[1]), Math.round(d[0]), Math.round(d[1]), edge);
        c.line(Math.round(d[0]), Math.round(d[1]), Math.round(a[0]), Math.round(a[1]), edge);
    }

    private static void fillQuadPx(PixelCanvas c, float[] a, float[] b, float[] cc, float[] d,
                                   int clipX, int clipY, int clipX1, int clipY1, int argb) {
        fillTriPx(c, a[0], a[1], b[0], b[1], cc[0], cc[1], clipX, clipY, clipX1, clipY1, argb);
        fillTriPx(c, a[0], a[1], cc[0], cc[1], d[0], d[1], clipX, clipY, clipX1, clipY1, argb);
    }

    private static void fillTriPx(PixelCanvas c, float x0, float y0, float x1, float y1, float x2, float y2,
                                  int clipX, int clipY, int clipX1, int clipY1, int argb) {
        int minX = Math.max(clipX, (int) Math.floor(Math.min(x0, Math.min(x1, x2))));
        int maxX = Math.min(clipX1 - 1, (int) Math.ceil(Math.max(x0, Math.max(x1, x2))));
        int minY = Math.max(clipY, (int) Math.floor(Math.min(y0, Math.min(y1, y2))));
        int maxY = Math.min(clipY1 - 1, (int) Math.ceil(Math.max(y0, Math.max(y1, y2))));
        if (minX > maxX || minY > maxY) return;
        float area = edgePx(x0, y0, x1, y1, x2, y2);
        if (Math.abs(area) < 0.35f) {
            c.set(Math.round((x0 + x1 + x2) / 3f), Math.round((y0 + y1 + y2) / 3f), argb);
            return;
        }
        for (int py = minY; py <= maxY; py++) {
            float yy = py + 0.5f;
            for (int px = minX; px <= maxX; px++) {
                float xx = px + 0.5f;
                float w0 = edgePx(x1, y1, x2, y2, xx, yy);
                float w1 = edgePx(x2, y2, x0, y0, xx, yy);
                float w2 = edgePx(x0, y0, x1, y1, xx, yy);
                boolean hit = area > 0
                        ? (w0 >= 0f && w1 >= 0f && w2 >= 0f)
                        : (w0 <= 0f && w1 <= 0f && w2 <= 0f);
                if (hit) c.set(px, py, argb);
            }
        }
    }

    private static float edgePx(float ax, float ay, float bx, float by, float px, float py) {
        return (px - ax) * (by - ay) - (py - ay) * (bx - ax);
    }

    private static void drawFootprint(GuiGraphics g, Object ship, AABB yard, WorldMapView view,
                                      int x, int y, int w, int h, int fill, int edge,
                                      double ox, double oz) {
        double midY = (yard.minY + yard.maxY) * 0.5;
        Vec3 c00 = VS2ReflectionHelper.shipyardPosToWorld(ship, yard.minX, midY, yard.minZ);
        Vec3 c10 = VS2ReflectionHelper.shipyardPosToWorld(ship, yard.maxX, midY, yard.minZ);
        Vec3 c11 = VS2ReflectionHelper.shipyardPosToWorld(ship, yard.maxX, midY, yard.maxZ);
        Vec3 c01 = VS2ReflectionHelper.shipyardPosToWorld(ship, yard.minX, midY, yard.maxZ);
        if (c00 == null || c10 == null || c11 == null || c01 == null) return;
        int[] a = view.worldToScreen(c00.x, c00.z, x, y, w, h);
        int[] b = view.worldToScreen(c10.x, c10.z, x, y, w, h);
        int[] c = view.worldToScreen(c11.x, c11.z, x, y, w, h);
        int[] d = view.worldToScreen(c01.x, c01.z, x, y, w, h);
        int[] as = view.worldToScreen(c00.x + ox, c00.z + oz, x, y, w, h);
        int[] bs = view.worldToScreen(c10.x + ox, c10.z + oz, x, y, w, h);
        int[] cs = view.worldToScreen(c11.x + ox, c11.z + oz, x, y, w, h);
        int[] ds = view.worldToScreen(c01.x + ox, c01.z + oz, x, y, w, h);
        fillQuad(g, as, bs, cs, ds, 0x5C000000);
        fillQuad(g, a, b, c, d, fill);
        line(g, a[0], a[1], b[0], b[1], edge);
        line(g, b[0], b[1], c[0], c[1], edge);
        line(g, c[0], c[1], d[0], d[1], edge);
        line(g, d[0], d[1], a[0], a[1], edge);
    }

    private static void fillQuad(GuiGraphics g, int[] a, int[] b, int[] c, int[] d, int argb) {
        float r = ((argb >>> 16) & 0xFF) / 255f;
        float gg = ((argb >>> 8) & 0xFF) / 255f;
        float bl = (argb & 0xFF) / 255f;
        float al = ((argb >>> 24) & 0xFF) / 255f;
        Matrix4f mat = g.pose().last().pose();
        GuiShaderSafeMesh.quad(GuiShaderSafeMesh.quads(g), mat,
                a[0], a[1], b[0], b[1], c[0], c[1], d[0], d[1], r, gg, bl, al);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
    }

    private static final class HullSnap {
        int fp;
        int step;
        int n;
        int[] sx;
        int[] sy;
        int[] sz;
        int[] rgb;
        long tick;
    }

    public static long ownId() {
        return ownShipId(Minecraft.getInstance());
    }

    private static long ownShipId(Minecraft mc) {
        if (mc.player == null || mc.level == null) return 0;
        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, mc.player.blockPosition());
        return ship == null ? 0 : VS2ReflectionHelper.getShipId(ship);
    }

    private static void line(GuiGraphics g, int x0, int y0, int x1, int y1, int col) {
        int adx = Math.abs(x1 - x0), ady = Math.abs(y1 - y0);
        if (adx == 0 && ady == 0) {
            g.fill(x0, y0, x0 + 1, y0 + 1, col);
            return;
        }
        if (adx == 0) {
            g.fill(x0, Math.min(y0, y1), x0 + 1, Math.max(y0, y1) + 1, col);
            return;
        }
        if (ady == 0) {
            g.fill(Math.min(x0, x1), y0, Math.max(x0, x1) + 1, y0 + 1, col);
            return;
        }
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        float nx = -(y1 - y0) / len;
        float ny = (x1 - x0) / len;
        int[] a = {Math.round(x0 + nx), Math.round(y0 + ny)};
        int[] b = {Math.round(x1 + nx), Math.round(y1 + ny)};
        int[] c = {Math.round(x1 - nx), Math.round(y1 - ny)};
        int[] d = {Math.round(x0 - nx), Math.round(y0 - ny)};
        fillQuad(g, a, b, c, d, col);
    }

    /** 每艘船绑一次矩阵，避免逐格 Class.forName。 */
    static final class Xform {
        private final Object matrix;
        private final Object in;
        private final Object out;
        private final Method transform;
        private final Method set;
        private final Method gx, gy, gz;

        private Xform(Object matrix, Object in, Object out, Method transform, Method set,
                      Method gx, Method gy, Method gz) {
            this.matrix = matrix;
            this.in = in;
            this.out = out;
            this.transform = transform;
            this.set = set;
            this.gx = gx;
            this.gy = gy;
            this.gz = gz;
        }

        static Xform bind(Object ship) {
            try {
                Object tr = VS2ReflectionHelper.resolveShipTransform(ship);
                if (tr == null) return null;
                Object matrix = tr.getClass().getMethod("getShipToWorld").invoke(tr);
                Class<?> v3 = Class.forName("org.joml.Vector3d");
                Class<?> v3c = Class.forName("org.joml.Vector3dc");
                Object in = v3.getConstructor().newInstance();
                Object out = v3.getConstructor().newInstance();
                Method set = v3.getMethod("set", double.class, double.class, double.class);
                Method transform;
                try {
                    transform = matrix.getClass().getMethod("transformPosition", v3c, v3);
                } catch (NoSuchMethodException e) {
                    transform = matrix.getClass().getMethod("transform", v3, v3);
                }
                Method gx = v3.getMethod("x");
                Method gy = v3.getMethod("y");
                Method gz = v3.getMethod("z");
                return new Xform(matrix, in, out, transform, set, gx, gy, gz);
            } catch (Exception e) {
                return null;
            }
        }

        boolean apply(double sx, double sy, double sz, double[] xyz) {
            try {
                set.invoke(in, sx, sy, sz);
                transform.invoke(matrix, in, out);
                xyz[0] = ((Number) gx.invoke(out)).doubleValue();
                xyz[1] = ((Number) gy.invoke(out)).doubleValue();
                xyz[2] = ((Number) gz.invoke(out)).doubleValue();
                return Double.isFinite(xyz[0]) && Double.isFinite(xyz[2]);
            } catch (Exception e) {
                return false;
            }
        }
    }
}
