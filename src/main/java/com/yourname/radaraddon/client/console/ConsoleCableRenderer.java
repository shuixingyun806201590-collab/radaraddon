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
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 核心 BER：一次画全台线缆（TK-007 §3.10，A3 修订）。<b>线走背面</b>：端子 → 穿过面板 → 背面 / 台下直角线槽 → 目标背面 → 穿出，
 * 正面不画插头 / 端子座（A3 r5：接线座在背面穿出处）；颜色按 {@link ConsoleSignal}（A+ 整根信号色，V 黑身 + 琥珀环），E 脉冲闪白 100 ms。
 * <b>接线示意</b>：手持线缆 / 剪线钳时另用半透明缓冲在正面画旧悬链（便于点选、剪线），平时不画。
 * 折线缓存按 {@code graph.version()} 重建；&gt; 48 格不画线缆，&gt; 96 格整台不画；近（&lt; 24 格）方管 4 面，远 2 面。
 * 船上：全部用方块局部坐标画在核心 BER 的 PoseStack 里（不变量 10）；距离判断用 {@link SensorDisplayRenderer#blockWorldCenter}。
 */
public final class ConsoleCableRenderer implements BlockEntityRenderer<ConsoleCoreBlockEntity> {

    private static final double MAX_DIST_SQ = 96.0 * 96.0;
    private static final double CABLE_DIST_SQ = 48.0 * 48.0;
    private static final double LOD_DIST_SQ = 24.0 * 24.0;
    private static final int RETRY_TICKS = 20;
    private static final long FLASH_MS = 100L;
    private static final int GHOST_ALPHA = 110;
    private static final int GHOST_ALPHA_HOT = 200;
    /** 渲染线程独占 */
    private static final ConsoleMeshVertices OUT = new ConsoleMeshVertices();
    private static final ConsoleMeshVertices GHOST = new ConsoleMeshVertices();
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
        /** 正面接线示意（旧悬链），与 {@link #paths} 同序 */
        final List<double[]> ghosts = new ArrayList<>();
        /** 两端 {端口点, 法线}，画插头用 */
        final List<double[][]> plugs = new ArrayList<>();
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
        ConsoleMeshVertices.refreshSprites();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TextureAtlas.LOCATION_BLOCKS));
        ConsoleMesh mesh = new ConsoleMesh(OUT.begin(vc, pose.last(), light, overlay));
        long now = System.currentTimeMillis();
        boolean near = distSq < LOD_DIST_SQ;
        ConsoleCable hoverCable = ConsoleClientCable.hoverCable(pos);
        boolean wiring = ConsoleClientCable.wiringMode();
        if (distSq <= CABLE_DIST_SQ) {
            for (int i = 0; i < c.cables.size(); i++) {
                ConsoleCable cable = c.cables.get(i);
                int colour = cable.type().body;
                if (cable.type() == ConsoleSignal.E && flashing(mc.level, core, c, cable, now)) colour = C_FLASH;
                if (cable == hoverCable) colour = C_HILITE;
                ConsoleCableMesh.route(mesh, c.paths.get(i), cable.type(), colour, near);
                if (near) {
                    // A3 r5：接线座在背面穿出处，正面不画插头
                    ConsoleCableMesh.backPlug(mesh, c.paths.get(i), true, cable.type());
                    ConsoleCableMesh.backPlug(mesh, c.paths.get(i), false, cable.type());
                }
            }
            if (wiring && !c.cables.isEmpty()) {
                // 接线示意：半透明缓冲（只在手持线缆 / 剪线钳时多这一批）
                VertexConsumer tv = buffers.getBuffer(RenderType.entityTranslucent(TextureAtlas.LOCATION_BLOCKS));
                ConsoleMesh gm = new ConsoleMesh(GHOST.begin(tv, pose.last(), light, overlay));
                for (int i = 0; i < c.cables.size(); i++) {
                    ConsoleCable cable = c.cables.get(i);
                    boolean hot = cable == hoverCable;
                    GHOST.alpha(hot ? GHOST_ALPHA_HOT : GHOST_ALPHA);
                    ConsoleCableMesh.ghost(gm, c.ghosts.get(i), cable.type(), hot ? C_HILITE : ghostColour(cable.type()));
                }
            }
        }
        ConsoleCableEnd pend = ConsoleClientCable.pendingEnd(pos);
        if (pend != null) drawMarker(mc.level, core, mesh, pend, C_PENDING, pulse(now));
        ConsoleCableEnd hov = ConsoleClientCable.hoverEnd(pos);
        if (hov != null && !hov.equals(pend)) drawMarker(mc.level, core, mesh, hov, C_HILITE, 0.06f);
    }

    /** 示意线颜色：信号色提亮（V 用琥珀环色，黑色半透明看不清）。 */
    static int ghostColour(ConsoleSignal t) {
        return t.ring != 0 ? t.ring : ConsoleClientCable.colour(t);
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
        c.ghosts.clear();
        c.plugs.clear();
        List<double[]> fronts = ConsoleCableGeometry.fronts(level, core);
        List<int[]> solids = ConsoleCableGeometry.solids(core);
        for (ConsoleCable cable : core.graph().cables()) {
            double[] pts = ConsoleCableGeometry.points(level, core, cable, fronts, solids);
            double[] ghost = ConsoleCableGeometry.ghostPoints(level, core, cable);
            double[] a = ConsoleCableGeometry.endpoint(level, core, cable.out());
            double[] b = ConsoleCableGeometry.endpoint(level, core, cable.in());
            if (pts == null || ghost == null || a == null || b == null) {
                c.incomplete = true;
                continue;
            }
            c.cables.add(cable);
            c.paths.add(pts);
            c.ghosts.add(ghost);
            c.plugs.add(new double[][]{a, b});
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

    private static void drawMarker(Level level, ConsoleCoreBlockEntity core, ConsoleMesh mesh, ConsoleCableEnd end, int colour, float size) {
        double[] p = ConsoleCableGeometry.portPoint(level, core, end);
        if (p != null) ConsoleCableMesh.marker(mesh, p, colour, size);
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
