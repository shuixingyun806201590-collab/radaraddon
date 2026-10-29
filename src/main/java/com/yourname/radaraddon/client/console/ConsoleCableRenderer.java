package com.yourname.radaraddon.client.console;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.client.display.SensorDisplayRenderer;
import com.yourname.radaraddon.console.ConsoleCable;
import com.yourname.radaraddon.console.ConsoleCableEnd;
import com.yourname.radaraddon.console.ConsoleCableGeometry;
import com.yourname.radaraddon.console.ConsoleCoreBlockEntity;
import com.yourname.radaraddon.console.ConsolePanelBlockEntity;
import com.yourname.radaraddon.console.ConsolePart;
import com.yourname.radaraddon.console.ConsoleSignal;
import com.yourname.radaraddon.console.ConsoleWorld;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * 核心 BER：一次画全台线缆（TK-007 §3.10）。颜色按 {@link ConsoleSignal}（A1 方案 A+）；同面板两端贴面直线，
 * 跨面板/到核心悬链线；E 类型脉冲 tick 闪白 2 tick（客户端按源按钮的同步状态判上升沿，不求值）；V 黑身 + 琥珀环。
 * 顶点缓存：图变化（{@code graph.version()}）时重建折线，平时只变换矩阵；> 48 格不画线缆，> 96 格整台不画。
 * 船上：全部用方块局部坐标画在核心 BER 的 PoseStack 里（不变量 10）；距离判断用 {@link SensorDisplayRenderer#blockWorldCenter}。
 */
public final class ConsoleCableRenderer implements BlockEntityRenderer<ConsoleCoreBlockEntity> {

    private static final double MAX_DIST_SQ = 96.0 * 96.0;
    private static final double CABLE_DIST_SQ = 48.0 * 48.0;
    private static final double LOD_DIST_SQ = 24.0 * 24.0;
    private static final int RETRY_TICKS = 20;
    private static final long FLASH_MS = 100L;
    private static final ResourceLocation WHITE = new ResourceLocation("minecraft", "block/white_concrete");
    private static final int C_FLASH = 0xFFFFFFFF;
    private static final int C_HILITE = 0xFFFFE2A8;
    private static final int C_PENDING = 0xFFFFAA30;

    /** 一台的折线缓存 */
    static final class Cached {
        int version = -1;
        long builtTick;
        boolean incomplete;
        final List<ConsoleCable> cables = new ArrayList<>();
        final List<double[]> paths = new ArrayList<>();
        /** E 源上次看到的电平 {level}（上升沿闪白用） */
        final Map<ConsoleCableEnd, float[]> level = new HashMap<>();
        final Map<ConsoleCableEnd, Long> flashUntil = new HashMap<>();
    }

    private static final Map<BlockPos, Cached> CACHE = new HashMap<>();

    public ConsoleCableRenderer(BlockEntityRendererProvider.Context ctx) {}

    public static void clearCache() {
        CACHE.clear();
    }

    @Nullable
    static Cached cached(BlockPos core) {
        return CACHE.get(core);
    }

    @Override
    public void render(ConsoleCoreBlockEntity core, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        BlockPos pos = core.getBlockPos();
        Vec3 center = SensorDisplayRenderer.blockWorldCenter(mc.level, pos);
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        double distSq = cam.distanceToSqr(center);
        if (distSq > MAX_DIST_SQ) return;
        if (core.graph().isEmpty() && ConsoleClientCable.hoverEnd(pos) == null && ConsoleClientCable.pendingEnd(pos) == null) {
            CACHE.remove(pos);
            return;
        }
        Cached c = rebuild(mc.level, core);
        TextureAtlasSprite sprite = mc.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(WHITE);
        float u = sprite.getU(8), v = sprite.getV(8);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
        long now = System.currentTimeMillis();
        boolean near = distSq < LOD_DIST_SQ;
        ConsoleCable hoverCable = ConsoleClientCable.hoverCable(pos);
        if (distSq <= CABLE_DIST_SQ) {
            for (int i = 0; i < c.cables.size(); i++) {
                ConsoleCable cable = c.cables.get(i);
                int colour = cable.type().body;
                if (cable.type() == ConsoleSignal.E && flashing(mc.level, core, c, cable, now)) colour = C_FLASH;
                if (cable == hoverCable) colour = C_HILITE;
                drawPolyline(pose, vc, u, v, light, overlay, c.paths.get(i), cable.type(), colour, near);
            }
        }
        ConsoleCableEnd pend = ConsoleClientCable.pendingEnd(pos);
        if (pend != null) drawMarker(mc.level, core, pose, vc, u, v, light, overlay, pend, C_PENDING, pulse(now));
        ConsoleCableEnd hov = ConsoleClientCable.hoverEnd(pos);
        if (hov != null && !hov.equals(pend)) drawMarker(mc.level, core, pose, vc, u, v, light, overlay, hov, C_HILITE, 0.06f);
    }

    private static float pulse(long now) {
        return 0.05f + 0.02f * (float) Math.sin(now / 150.0);
    }

    /** 图变化或上次有端点没解析到（区块/面板包还没到）每 20 tick 重试。 */
    private static Cached rebuild(Level level, ConsoleCoreBlockEntity core) {
        BlockPos pos = core.getBlockPos();
        Cached c = CACHE.computeIfAbsent(pos, k -> new Cached());
        long tick = level.getGameTime();
        if (c.version == core.graph().version() && !(c.incomplete && tick - c.builtTick >= RETRY_TICKS)) return c;
        c.version = core.graph().version();
        c.builtTick = tick;
        c.incomplete = false;
        c.cables.clear();
        c.paths.clear();
        for (ConsoleCable cable : core.graph().cables()) {
            double[] pts = ConsoleCableGeometry.points(level, core, cable);
            if (pts == null) {
                c.incomplete = true;
                continue;
            }
            c.cables.add(cable);
            c.paths.add(pts);
        }
        return c;
    }

    /** E 线闪白：源按钮的同步状态 Down 由 0 → 1 的那一刻起 100 ms。 */
    private static boolean flashing(Level level, ConsoleCoreBlockEntity core, Cached c, ConsoleCable cable, long now) {
        ConsoleCableEnd src = cable.out();
        float raw = 0f;
        if (!src.core()) {
            ConsolePanelBlockEntity panel = ConsoleWorld.panel(level, src.pos(core.getBlockPos()));
            ConsolePart part = panel == null ? null : panel.parts().anchored(src.code());
            if (part != null) raw = part.type.read(part.state, src.port());
        }
        float[] st = c.level.computeIfAbsent(src, k -> new float[]{0f});
        if (raw != 0f && st[0] == 0f) c.flashUntil.put(src, now + FLASH_MS);
        st[0] = raw;
        Long until = c.flashUntil.get(src);
        return until != null && until > now;
    }

    // ------------------------------------------------------------------ 几何

    private static void drawPolyline(PoseStack pose, VertexConsumer vc, float u, float v, int light, int overlay,
                                     double[] pts, ConsoleSignal type, int colour, boolean near) {
        float w = type.width;
        int n = pts.length / 3;
        if (n < 2) return;
        // 远处 LOD：只取首、中、尾三点
        int step = near || n <= 3 ? 1 : Math.max(1, (n - 1) / 2);
        int prev = 0;
        for (int i = step; i < n; i += step) {
            segment(pose, vc, u, v, light, overlay, pts, prev, i, w, colour);
            if (type.ring != 0 && (i % 2 == 0) && i < n - 1 && near) ring(pose, vc, u, v, light, overlay, pts, i, w * 1.6f, type.ring);
            prev = i;
        }
        if (prev != n - 1) segment(pose, vc, u, v, light, overlay, pts, prev, n - 1, w, colour);
    }

    /** 两片十字交叉的带子（管状感），各一个四边形。 */
    private static void segment(PoseStack pose, VertexConsumer vc, float u, float v, int light, int overlay,
                                double[] p, int a, int b, float w, int colour) {
        float ax = (float) p[a * 3], ay = (float) p[a * 3 + 1], az = (float) p[a * 3 + 2];
        float bx = (float) p[b * 3], by = (float) p[b * 3 + 1], bz = (float) p[b * 3 + 2];
        float dx = bx - ax, dy = by - ay, dz = bz - az;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-5f) return;
        dx /= len;
        dy /= len;
        dz /= len;
        float ux, uy, uz;
        if (Math.abs(dy) < 0.9f) {
            ux = dz; uy = 0; uz = -dx; // d × (0,1,0)
        } else {
            ux = 1; uy = 0; uz = 0;
        }
        float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux /= ul; uy /= ul; uz /= ul;
        float vx = dy * uz - dz * uy, vy = dz * ux - dx * uz, vz = dx * uy - dy * ux;
        float hw = w * 0.5f;
        Matrix4f m = pose.last().pose();
        Matrix3f nm = pose.last().normal();
        int r = (colour >> 16) & 255, g = (colour >> 8) & 255, bl = colour & 255;
        quad(vc, m, nm, u, v, light, overlay, r, g, bl, vx, vy, vz,
                ax - ux * hw, ay - uy * hw, az - uz * hw, bx - ux * hw, by - uy * hw, bz - uz * hw,
                bx + ux * hw, by + uy * hw, bz + uz * hw, ax + ux * hw, ay + uy * hw, az + uz * hw);
        quad(vc, m, nm, u, v, light, overlay, r, g, bl, ux, uy, uz,
                ax - vx * hw, ay - vy * hw, az - vz * hw, bx - vx * hw, by - vy * hw, bz - vz * hw,
                bx + vx * hw, by + vy * hw, bz + vz * hw, ax + vx * hw, ay + vy * hw, az + vz * hw);
    }

    private static void ring(PoseStack pose, VertexConsumer vc, float u, float v, int light, int overlay,
                             double[] p, int i, float size, int colour) {
        pose.pushPose();
        pose.translate(p[i * 3], p[i * 3 + 1], p[i * 3 + 2]);
        ConsolePartModels.box(pose, vc, u, v, light, overlay, -size / 2, -size / 2, -size / 2, size, size, size, colour, 1f);
        pose.popPose();
    }

    private static void drawMarker(Level level, ConsoleCoreBlockEntity core, PoseStack pose, VertexConsumer vc, float u, float v,
                                   int light, int overlay, ConsoleCableEnd end, int colour, float size) {
        double[] p = ConsoleCableGeometry.portPoint(level, core, end);
        if (p == null) return;
        pose.pushPose();
        pose.translate(p[0], p[1], p[2]);
        ConsolePartModels.box(pose, vc, u, v, light, overlay, -size / 2, -size / 2, -size / 2, size, size, size, colour, 1f);
        pose.popPose();
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, float u, float v, int light, int overlay,
                             int r, int g, int b, float nx, float ny, float nz,
                             float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz) {
        vc.vertex(m, ax, ay, az).color(r, g, b, 255).uv(u, v).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
        vc.vertex(m, bx, by, bz).color(r, g, b, 255).uv(u, v).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
        vc.vertex(m, cx, cy, cz).color(r, g, b, 255).uv(u, v).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
        vc.vertex(m, dx, dy, dz).color(r, g, b, 255).uv(u, v).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
    }

    /** 相对核心的折线 → 世界坐标（船上经 VS 换算；只给射线高亮用，渲染本身不换算）。 */
    @Nullable
    static double[] toWorld(Level level, BlockPos core, double[] local) {
        double[] out = new double[local.length];
        Object ship = VS2ReflectionHelper.isVS2Present() ? VS2ReflectionHelper.getShipManagingPos(level, core) : null;
        for (int i = 0; i < local.length; i += 3) {
            double x = core.getX() + local[i], y = core.getY() + local[i + 1], z = core.getZ() + local[i + 2];
            if (ship != null) {
                Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship, x, y, z);
                if (w == null) return null;
                x = w.x;
                y = w.y;
                z = w.z;
            }
            out[i] = x;
            out[i + 1] = y;
            out[i + 2] = z;
        }
        return out;
    }

    @Override
    public boolean shouldRenderOffScreen(ConsoleCoreBlockEntity core) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
