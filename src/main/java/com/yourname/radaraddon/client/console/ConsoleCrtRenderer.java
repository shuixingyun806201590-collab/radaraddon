package com.yourname.radaraddon.client.console;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.client.ScreenGlow;
import com.yourname.radaraddon.client.display.AScopePainter;
import com.yourname.radaraddon.client.display.BScopePainter;
import com.yourname.radaraddon.client.display.CrtOverlay;
import com.yourname.radaraddon.client.display.CrtView;
import com.yourname.radaraddon.client.display.DisplayTexturePool;
import com.yourname.radaraddon.client.display.PpiDetail;
import com.yourname.radaraddon.client.display.PpiPalette;
import com.yourname.radaraddon.client.display.PpiText;
import com.yourname.radaraddon.client.display.SearchPpiPainter;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.console.ConsolePanelBlockEntity;
import com.yourname.radaraddon.console.ConsolePart;
import com.yourname.radaraddon.console.ConsolePartTypes;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.WatchSensorFeedPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/**
 * 操作台 CRT 屏幕（PL-008 D4，TK-007 §6）：在面板 BER 里、部件小模型画完后，给每个 CRT 部件贴一张动态画布。
 * <ul>
 *   <li>门控 {@link ConsoleCrtGate}（96 格 / 背面 / 视锥外 16 格 / LOD 三档），只在视锥内重画与登记观众</li>
 *   <li>视频句柄 {@link ConsoleVideoSource}（D2b 前是桩）；没接 → "无视频"</li>
 *   <li>PPI 走 {@link SearchPpiPainter}（琥珀调色板），A/B 显走 {@link AScopePainter}/{@link BScopePainter}，
 *       最后 {@code CrtPhosphor.finish} 成像；数据只读 {@link SensorFeedCache}（不变量 8）</li>
 *   <li>同核心、同种类、同显示参数、同尺寸的 CRT 共用一张贴图（{@link DisplayTexturePool#crtTexture}）</li>
 * </ul>
 * 船上：屏幕画在 BER 的 PoseStack 里（方块局部坐标，不变量 10）；距离/朝向用 PoseStack 变换后的相机相对坐标判断，
 * VS 对船上 BE 的变换已含在里面，不做世界坐标换算。
 */
public final class ConsoleCrtRenderer {

    /** 屏面在部件局部坐标的高度（A3 3D 模型：外框凸出 1.5 px，屏玻璃内凹到 0.5 px，见 {@link ConsolePartMesh#CRT_SCREEN_Z}） */
    static final float SCREEN_Z = ConsolePartMesh.CRT_SCREEN_Z;
    private static final int FULL_BRIGHT = 0x00F000F0;
    private static final long WATCH_EVERY_MS = 2000L;
    private static final Map<BlockPos, Long> LAST_WATCH = new HashMap<>();

    private ConsoleCrtRenderer() {}

    /**
     * @param pose  已乘面板面坐标系（原点左下角、x = right、y = up、z = 法线；单位 = 整面）的 PoseStack
     * @param cell  每格宽（面坐标）；{@code cellUp} 每格高
     */
    public static void renderPanel(ConsolePanelBlockEntity be, PoseStack pose, MultiBufferSource buffers,
                                   float cell, float cellUp) {
        if (!be.powered()) return; // 未通电：只有占位模型的暗屏
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vector3f look = mc.gameRenderer.getMainCamera().getLookVector();
        BlockPos panelPos = be.getBlockPos();
        ConsoleVideoSource.Resolver resolver = ConsoleVideoSource.resolver();
        for (ConsolePart part : be.parts().list()) {
            if (!part.type.isCrt()) continue;
            pose.pushPose();
            pose.translate(part.cx() * cell, part.cy() * cellUp, 0.002);
            pose.scale(cell, cellUp, cell);
            try {
                renderOne(mc, be, panelPos, part, resolver, pose, buffers, look);
            } finally {
                pose.popPose();
            }
        }
    }

    private static void renderOne(Minecraft mc, ConsolePanelBlockEntity be, BlockPos panelPos, ConsolePart part,
                                  ConsoleVideoSource.Resolver resolver, PoseStack pose, MultiBufferSource buffers,
                                  Vector3f look) {
        Matrix4f mat = pose.last().pose();
        Matrix3f nrm = pose.last().normal();
        Vector3f p = mat.transformPosition(new Vector3f(part.w * 0.5f, part.h * 0.5f, SCREEN_Z));
        Vector3f n = nrm.transform(new Vector3f(0f, 0f, 1f));
        double distSq = p.lengthSquared();
        boolean front = -(p.x * n.x + p.y * n.y + p.z * n.z) > 0f;
        float len = (float) Math.sqrt(distSq);
        float dot = len < 1e-3f ? 1f : (p.x * look.x() + p.y * look.y() + p.z * look.z()) / len;
        boolean inView = len < 4f || dot > 0.25f;
        ConsoleCrtGate gate = ConsoleCrtGate.decide(distSq, front, inView, dot >= ConsoleCrtGate.GAZE_DOT, part.w, part.h);
        if (!gate.draw()) return;

        ConsoleVideoRef ref = resolver.video(panelPos, part, be.corePos());
        BlockPos stateCore = ref != null ? ref.corePos() : be.corePos();
        long gameTime = mc.level.getGameTime();
        CrtView view = ConsoleCrtParams.resolve(part.state, port -> resolver.wired(panelPos, part, port),
                ConsoleCoreDisplayCache.get(stateCore), gameTime, PpiPalette.AMBER);
        PpiDetail lod = gate.lod();
        ResourceLocation tex;
        if (ref == null) {
            tex = DisplayTexturePool.crtTexture("nv_" + view.palette().id + "_" + lod.name(), gate.texW(), gate.texH(),
                    0L, gate.repaintMs() * 2, gate.animate(), c -> {
                        PpiDetail.set(lod);
                        CrtOverlay.noVideo(c, view.palette(), System.currentTimeMillis(), 0x5EED);
                        view.palette().phosphor.finish(c, view.level(), lod);
                    });
        } else {
            BlockPos core = ref.corePos();
            SensorFeedCache.SearchFeed feed = SensorFeedCache.getSearch(core);
            if (gate.animate()) maybeWatch(core);
            int vh = viewHash(view);
            ConsoleCoreDisplay cd = ConsoleCoreDisplayCache.get(core);
            long selected = cd == null ? 0L : cd.selected();
            long gen = (feed == null ? 0L : feed.generation) * 31L + vh + selected * 1_000_003L;
            // FC-2：火控画面读绑定火控的跟踪包（操作台订阅该火控）+ 包 7 火控席段
            ConsoleFcDisplayCache.FcDisplay fcd = ref.kind() == ConsoleVideoKind.FC ? ConsoleFcDisplayCache.get(core) : null;
            SensorFeedCache.TrackingFeed tfeed = fcd != null ? SensorFeedCache.getTracking(fcd.fcr()) : null;
            if (ref.kind() == ConsoleVideoKind.FC) {
                if (fcd != null && gate.animate()) maybeWatch(fcd.fcr());
                gen = (tfeed == null ? 0L : tfeed.generation) * 31L + vh + (feed == null ? 0L : feed.generation) * 7919L
                        + (fcd == null ? 0 : java.util.Objects.hash(fcd.az(), fcd.el(), fcd.gateM(), fcd.manual(), fcd.inGate())) * 131L;
            }
            // FC-3：火控视频接到 A 显框（2×1）= 距离屏，其余框 = 方位–仰角屏
            boolean fcRange = ref.kind() == ConsoleVideoKind.FC && part.type == ConsolePartTypes.CRT_A;
            String key = "v_" + core.getX() + "_" + core.getY() + "_" + core.getZ() + "_" + ref.kind().name() + (fcRange ? "R" : "")
                    + "_" + Integer.toHexString(vh) + "_" + lod.name() + (gate.zoom() > 1 ? "Z" : "");
            BlockPos animKey = ref.animKey();
            ConsoleVideoKind kind = ref.kind();
            tex = DisplayTexturePool.crtTexture(key, gate.texW(), gate.texH(), gen, gate.repaintMs(), gate.animate(), c -> {
                PpiDetail.set(lod);
                PpiText.setZoom(gate.zoom()); // FC-3 近看档：像素字随贴图 ×2
                try {
                    long now = System.currentTimeMillis();
                    switch (kind) {
                        case PPI -> {
                            SearchPpiPainter.paint(c, feed, animKey, view.ppiOpts());
                            CrtOverlay.ppiMarks(c, view);
                            CrtOverlay.ppiSelected(c, view, feed, selected, now);
                        }
                        case A -> AScopePainter.paint(c, feed, animKey, view, now);
                        case B -> BScopePainter.paint(c, feed, animKey, view, now);
                        case E -> com.yourname.radaraddon.client.display.EScopePainter.paint(c, feed, animKey, view, now);
                        case FC -> {
                            if (fcRange) com.yourname.radaraddon.client.display.FcScopePainter.paintRange(c, tfeed, feed, fcd, view, now);
                            else com.yourname.radaraddon.client.display.FcScopePainter.paint(c, tfeed, feed, fcd, view, now);
                        }
                    }
                    view.palette().phosphor.finish(c, view.level(), lod);
                } finally {
                    PpiText.setZoom(1);
                }
            });
        }
        float x0 = ConsoleCrtGate.SCREEN_INSET, y0 = ConsoleCrtGate.SCREEN_INSET;
        float x1 = part.w - ConsoleCrtGate.SCREEN_INSET, y1 = part.h - ConsoleCrtGate.SCREEN_INSET;
        VertexConsumer vc = ScreenGlow.buffer(buffers, tex, false);
        // 画布 y 向下、面坐标 y 向上：v = 1 在底边；逆时针（从 +z 看）
        vertex(vc, mat, x0, y0, 0f, 1f);
        vertex(vc, mat, x1, y0, 1f, 1f);
        vertex(vc, mat, x1, y1, 1f, 0f);
        vertex(vc, mat, x0, y1, 0f, 0f);
    }

    private static void vertex(VertexConsumer vc, Matrix4f mat, float x, float y, float u, float v) {
        vc.vertex(mat, x, y, SCREEN_Z).color(255, 255, 255, 255).uv(u, v).uv2(FULL_BRIGHT).endVertex();
    }

    /** 显示参数指纹（进贴图键与代号）：调色板、标线、MTI、IFF、亮度（量化）。 */
    static int viewHash(CrtView v) {
        int h = v.palette().id.hashCode();
        h = h * 31 + (v.hasAzMark() ? Math.round(v.azMark() * 2f) : -1);
        h = h * 31 + (v.hasRngMark() ? Math.round(v.rngMark() * 400f) : -1);
        h = h * 31 + (v.mti() ? 1 : 0);
        h = h * 31 + (v.iff() ? 1 : 0);
        h = h * 31 + Math.round(v.level() * 40f);
        return h;
    }

    /** 观众登记（TK-007 §3.8：核心坐标走现有 WatchSensorFeedPacket），每源 2 s 一次。 */
    private static void maybeWatch(BlockPos core) {
        long now = System.currentTimeMillis();
        Long last = LAST_WATCH.get(core);
        if (last != null && now - last < WATCH_EVERY_MS) return;
        if (LAST_WATCH.size() > 64) LAST_WATCH.clear();
        LAST_WATCH.put(core.immutable(), now);
        RadarAddonNetwork.sendToServer(new WatchSensorFeedPacket(core));
    }

    /** 断线 / 退档：清动画态与观众节流表（贴图由 DisplayTexturePool.clearAll 释放）。 */
    public static void reset() {
        LAST_WATCH.clear();
        AScopePainter.forgetAll();
    }
}
