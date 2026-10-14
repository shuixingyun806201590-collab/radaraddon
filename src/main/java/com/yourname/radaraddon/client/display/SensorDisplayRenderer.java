package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.block.SensorDisplayBlock;
import com.yourname.radaraddon.block.entity.SensorDisplayBlockEntity;
import com.yourname.radaraddon.display.SensorDisplayMode;
import com.yourname.radaraddon.display.SensorDisplayLayout;
import com.yourname.radaraddon.client.display.DesignatorFeedCapture;
import com.yourname.radaraddon.client.display.MissileChaseFeedCapture;
import com.yourname.radaraddon.client.display.OptClientSettings;
import com.yourname.radaraddon.client.display.PeriscopeFeedCapture;
import com.yourname.radaraddon.client.display.PpiModeButtons;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RequestSyncPacket;
import com.yourname.radaraddon.network.WatchSensorFeedPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 墙屏 BER：master 整面无缝绘制；视锥外不动画/不拉数。
 */
public class SensorDisplayRenderer implements BlockEntityRenderer<SensorDisplayBlockEntity> {

    private static final float BORDER = 0.5f / 16.0f;
    private static final float MARGIN = 0.25f / 16.0f;
    private static final int FULL_BRIGHT = 0x00F000F0;
    private static final double MAX_DIST_SQ = 96.0 * 96.0;
    /** 纯色底：勿用 HUD 动态贴图相乘，否则软键/文字会被乘成近黑 */
    private static final ResourceLocation SOLID_WHITE =
            new ResourceLocation("minecraft", "textures/misc/white.png");

    private static long lastWatchMs;
    private static BlockPos lastWatchPos;

    public SensorDisplayRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(SensorDisplayBlockEntity be, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int packedLight, int packedOverlay) {
        if (!be.isMaster()) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        BlockPos pos = be.getBlockPos();
        Vec3 center = blockWorldCenter(mc.level, pos);
        Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
        double distSq = camPos.distanceToSqr(center);
        if (distSq > MAX_DIST_SQ) return;

        boolean inView = isFacingDisplay(mc, center, be);
        if (!inView && distSq > 16 * 16) {
            // 背后且较远：完全不画、不更新
            return;
        }

        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof SensorDisplayBlock)) return;
        boolean hudGlass = SensorDisplayBlock.isHudGlass(state);

        BlockPos source = be.getSourcePos();
        BlockPos secondary = be.getSecondarySourcePos();
        BlockPos peri = be.getPeriscopePos();
        SensorDisplayMode mode = be.resolveEffectiveMode(mc.level);
        long gen = feedGeneration(source, mode, secondary, pos);
        if (mode == SensorDisplayMode.PERISCOPE && peri != null) {
            gen ^= peri.asLong() * 31L;
            var periBe = ExistingBlockEntities.get(mc.level, peri);
            if (periBe instanceof com.yourname.radaraddon.block.entity.PeriscopeBlockEntity pbe) {
                gen ^= Float.floatToIntBits(pbe.getLensYaw());
                gen ^= Float.floatToIntBits(pbe.getLensPitch());
                gen ^= Float.floatToIntBits(pbe.getMastHeight());
            }
            if (com.yourname.radaraddon.client.PeriscopeClientController.isActive
                    && peri.equals(com.yourname.radaraddon.client.PeriscopeClientController.activePeriscopePos)) {
                gen ^= Float.floatToIntBits(com.yourname.radaraddon.client.PeriscopeClientController.getYawOffset());
                gen ^= Float.floatToIntBits(com.yourname.radaraddon.client.PeriscopeClientController.getPitchOffset());
            }
            // 船移动时 tip 变化也要重绘（否则只靠 frameId，间隔内画面钉死）
            net.minecraft.world.phys.Vec3 tip = PeriscopePoseHelper.computeTip(
                    mc.level, peri,
                    periBe instanceof com.yourname.radaraddon.block.entity.PeriscopeBlockEntity pb
                            ? pb.getMastHeight() : 0f);
            if (tip != null) {
                gen ^= Double.hashCode(Math.rint(tip.x * 2.0));
                gen ^= Double.hashCode(Math.rint(tip.y * 2.0)) * 31L;
                gen ^= Double.hashCode(Math.rint(tip.z * 2.0)) * 17L;
            }
            // 新 FBO 帧到来时强制重绘墙贴图
            gen ^= PeriscopeFeedCapture.frameId(peri) * 17L;
            // 本墙冻结则不 request，其它墙仍可刷新同一潜望 feed
            if (inView && !OptClientSettings.frozen(pos)) {
                PeriscopeFeedCapture.request(peri);
            }
            gen ^= OptClientSettings.frozen(pos) ? 13L : 0L;
        }
        if (mode == SensorDisplayMode.LASER_POD) {
            BlockPos pod = peri;
            if (pod == null || !(ExistingBlockEntities.blockState(mc.level, pod).getBlock()
                    instanceof com.yourname.radaraddon.block.LaserTargetingPodBlock)) {
                pod = source;
            }
            if (pod != null) {
            gen ^= pod.asLong() * 37L;
            if (ExistingBlockEntities.get(mc.level, pod)
                    instanceof com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity lbe) {
                gen ^= Float.floatToIntBits(lbe.getYawOffset());
                gen ^= Float.floatToIntBits(lbe.getPitchOffset());
                gen ^= lbe.getLockedShipId();
                gen ^= lbe.isLasing() ? 1 : 0;
            }
            if (com.yourname.radaraddon.client.LaserPodClientController.isActive()
                    && pod.equals(com.yourname.radaraddon.client.LaserPodClientController.getActivePos())) {
                gen ^= Float.floatToIntBits(com.yourname.radaraddon.client.LaserPodClientController.getYawOffset());
                gen ^= Float.floatToIntBits(com.yourname.radaraddon.client.LaserPodClientController.getPitchOffset());
            }
            net.minecraft.world.phys.Vec3 tip = PeriscopePoseHelper.computeLaserPodTip(mc.level, pod);
            if (tip != null) {
                gen ^= Double.hashCode(Math.rint(tip.x * 2.0));
                gen ^= Double.hashCode(Math.rint(tip.y * 2.0)) * 31L;
                gen ^= Double.hashCode(Math.rint(tip.z * 2.0)) * 17L;
            }
            gen ^= PeriscopeFeedCapture.frameId(pod) * 17L;
            if (inView && !OptClientSettings.frozen(pos)) {
                PeriscopeFeedCapture.request(pod);
            }
            gen ^= OptClientSettings.frozen(pos) ? 19L : 0L;
            }
        }
        if (hudGlass) {
            TacShipInstruments.Attitude att = TacShipInstruments.resolve(source != null ? source : pos);
            gen ^= Math.round(att.pitch * 8) * 17L;
            gen ^= Math.round(att.roll * 8) * 31L;
            gen ^= Math.round(att.speedHoriz * 4) * 13L;
            gen ^= Math.round(att.pos.y * 2) * 7L;
        }

        int asmW = Math.max(1, be.getWidth());
        int asmH = Math.max(1, be.getHeight());
        int texSize = DisplayTexturePool.sizeForAssembly(asmW, asmH);
        PpiDetail lod = PpiDetail.fromDistSq(distSq);
        texSize = lod.clampTexSize(texSize);

        boolean allowAnim = inView && !OptClientSettings.frozen(pos);
        if (inView && (source != null || mode == SensorDisplayMode.THREAT
                || mode == SensorDisplayMode.HELM || peri != null)) {
            if (source != null) {
                maybeRequestSync(source, mode == SensorDisplayMode.THREAT
                        ? SensorDisplayMode.SEARCH : mode, gen);
                if (mode != SensorDisplayMode.THREAT) maybeWatch(source);
            }
            if (secondary != null) {
                if (mode != SensorDisplayMode.THREAT) maybeWatch(secondary);
                maybeRequestSync(secondary, mode == SensorDisplayMode.SPLIT
                                || mode == SensorDisplayMode.THREAT
                        ? SensorDisplayMode.SONAR : mode, 0);
            }
            // 战术电脑桌面只拉状态，不把全船雷达登记成「正在使用」
            if (mode == SensorDisplayMode.THREAT && mc.level != null) {
                var ship = com.yourname.radaraddon.display.ShipSensorScan.scan(mc.level, pos);
                if (ship.search != null && !ship.search.equals(source) && !ship.search.equals(secondary)) {
                    maybeRequestSync(ship.search, SensorDisplayMode.SEARCH, 0);
                }
                if (ship.sonar != null && !ship.sonar.equals(source) && !ship.sonar.equals(secondary)) {
                    maybeRequestSync(ship.sonar, SensorDisplayMode.SONAR, 0);
                }
                if (ship.tracking != null && !ship.tracking.equals(source) && !ship.tracking.equals(secondary)) {
                    maybeRequestSync(ship.tracking, SensorDisplayMode.TRACKING, 0);
                }
                if (ship.airborne != null && !ship.airborne.equals(source) && !ship.airborne.equals(secondary)) {
                    maybeRequestSync(ship.airborne, SensorDisplayMode.AIRBORNE, 0);
                }
                if (ThreatDesktop.mslBodyRectPx(pos) != null) {
                    MissileChaseFeedCapture.requestWall(pos);
                }
            }
            if (source != null) {
                PpiReplayBuffer.tickCapture(source, mode);
            }
        }

        SensorDisplayPainters.displayOverride = pos;
        SensorDisplayPainters.hudGlass = hudGlass;
        ResourceLocation tex;
        try {
            tex = DisplayTexturePool.getTextureLocation(
                    source, mode, Math.max(0L, gen), texSize, allowAnim, lod, secondary, peri);
        } finally {
            SensorDisplayPainters.displayOverride = null;
            SensorDisplayPainters.hudGlass = false;
        }

        float inset = hudGlass ? 0.25f / 16.0f : BORDER + MARGIN;
        float contentW = asmW - 2.0f * inset;
        float contentH = asmH - 2.0f * inset;
        if (contentW <= 0.01f || contentH <= 0.01f) return;

        float side = Math.min(contentW, contentH);
        float ox = (contentW - side) * 0.5f;
        float oy = (contentH - side) * 0.5f;

        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        applyScreenBasis(pose, state);
        pose.translate(-0.5 + inset, asmH - 0.5 - inset, 0.51f - SensorDisplayBlock.insetPx(state) / 16.0f);
        pose.scale(1.0f, -1.0f, 1.0f);

        Matrix4f mat = pose.last().pose();

        // Letterbox chrome
        if (!hudGlass && (side < contentW - 0.01f || side < contentH - 0.01f)) {
            VertexConsumer chrome = buffers.getBuffer(RenderType.text(SOLID_WHITE));
            quad(chrome, mat, 0, 0, contentW, contentH, -0.003f,
                    0xFF010806, 0f, 0f, 1f, 1f, FULL_BRIGHT);
            quad(chrome, mat, 0, 0, contentW, contentH, -0.002f,
                    0xFF06140E, 0f, 0f, 1f, 1f, FULL_BRIGHT);
            if (ox > 0.02f) {
                quad(chrome, mat, 0, 0, ox * 0.15f, contentH, -0.0015f,
                        0xAA1A4A32, 0f, 0f, 1f, 1f, FULL_BRIGHT);
                quad(chrome, mat, contentW - ox * 0.15f, 0, contentW, contentH, -0.0015f,
                        0xAA1A4A32, 0f, 0f, 1f, 1f, FULL_BRIGHT);
            }
            if (oy > 0.02f) {
                quad(chrome, mat, 0, 0, contentW, oy * 0.15f, -0.0015f,
                        0xAA1A4A32, 0f, 0f, 1f, 1f, FULL_BRIGHT);
                quad(chrome, mat, 0, contentH - oy * 0.15f, contentW, contentH, -0.0015f,
                        0xAA1A4A32, 0f, 0f, 1f, 1f, FULL_BRIGHT);
            }
        }

        // OPT / 垂发卫星 / 导弹跟飞 / 激光吊舱：GPU 实景 + HUD 叠层
        if (mode == SensorDisplayMode.PERISCOPE
                || mode == SensorDisplayMode.DESIGNATOR_SAT
                || mode == SensorDisplayMode.MISSILE_CHASE
                || mode == SensorDisplayMode.LASER_POD) {
            ResourceLocation feed = null;
            if (mode == SensorDisplayMode.PERISCOPE) {
                feed = peri != null ? PeriscopeFeedCapture.textureLocationOrNull(peri) : null;
            } else if (mode == SensorDisplayMode.LASER_POD) {
                BlockPos pod = peri;
                if (pod == null || !(mc.level != null
                        && ExistingBlockEntities.blockState(mc.level, pod).getBlock()
                        instanceof com.yourname.radaraddon.block.LaserTargetingPodBlock)) {
                    pod = source;
                }
                feed = pod != null ? PeriscopeFeedCapture.textureLocationOrNull(pod) : null;
            } else if (mode == SensorDisplayMode.DESIGNATOR_SAT) {
                feed = DesignatorFeedCapture.hasFrame() ? DesignatorFeedCapture.textureLocation() : null;
            } else {
                feed = MissileChaseFeedCapture.hasFrame() ? MissileChaseFeedCapture.textureLocation() : null;
            }
            float strip = PpiModeButtons.STRIP_U0;
            float feedW = side * strip;
            VertexConsumer solid = buffers.getBuffer(RenderType.text(SOLID_WHITE));
            quad(solid, mat, ox, oy, ox + side, oy + side, 0.0002f,
                    0xFF020608, 0f, 0f, 1f, 1f, FULL_BRIGHT);
            if (feed != null && OptClientSettings.quality() != OptClientSettings.Quality.OFF) {
                VertexConsumer fv = buffers.getBuffer(RenderType.text(feed));
                quad(fv, mat, ox, oy, ox + feedW, oy + side, 0.0008f,
                        0xFFFFFFFF, 0f, 1f, 1f, 0f, FULL_BRIGHT);
            }
            VertexConsumer hv = buffers.getBuffer(RenderType.textSeeThrough(tex));
            quad(hv, mat, ox, oy, ox + feedW, oy + side, 0.0016f,
                    0xFFFFFFFF, 0f, 0f, strip, 1f, FULL_BRIGHT);
            VertexConsumer keys = buffers.getBuffer(RenderType.text(tex));
            quad(keys, mat, ox + feedW, oy, ox + side, oy + side, 0.0018f,
                    0xFFFFFFFF, strip, 0f, 1f, 1f, FULL_BRIGHT);
        } else {
            VertexConsumer vc = buffers.getBuffer(hudGlass
                    ? RenderType.textSeeThrough(tex) : RenderType.text(tex));
            int tint = hudGlass ? 0xFFFFFFFF : 0xFFFFFFFF;
            quad(vc, mat, ox, oy, ox + side, oy + side, 0.001f,
                    tint, 0f, 0f, 1f, 1f, FULL_BRIGHT);
            if (hudGlass) {
                quad(vc, mat, ox + side, oy, ox, oy + side, -0.001f,
                        0xB4FFFFFF, 1f, 0f, 0f, 1f, FULL_BRIGHT);
            }
            // TAC 桌面 MSL 窗口：叠弹尾 GPU 实景
            if (mode == SensorDisplayMode.THREAT
                    && MissileChaseFeedCapture.hasFrame()
                    && OptClientSettings.quality() != OptClientSettings.Quality.OFF) {
                int[] r = ThreatDesktop.mslBodyRectPx(pos);
                if (r != null && texSize > 0) {
                    float u0 = r[0] / (float) texSize;
                    float v0 = r[1] / (float) texSize;
                    float u1 = r[2] / (float) texSize;
                    float v1 = r[3] / (float) texSize;
                    float x0 = ox + u0 * side;
                    float y0 = oy + v0 * side;
                    float x1 = ox + u1 * side;
                    float y1 = oy + v1 * side;
                    VertexConsumer fv = buffers.getBuffer(
                            RenderType.text(MissileChaseFeedCapture.textureLocation()));
                    // FBO V 翻转
                    quad(fv, mat, x0, y0, x1, y1, 0.0014f,
                            0xFFFFFFFF, 0f, 1f, 1f, 0f, FULL_BRIGHT);
                    // HUD（十字/状态）再叠回窗口区
                    VertexConsumer hv = buffers.getBuffer(RenderType.textSeeThrough(tex));
                    quad(hv, mat, x0, y0, x1, y1, 0.0017f,
                            0xFFFFFFFF, u0, v0, u1, v1, FULL_BRIGHT);
                }
            }
        }
        pose.popPose();
    }

    /**
     * 把局部 +X/+Y/+Z 对齐到屏幕的 right / up / facing，
     * 使后续在 XY 平面画的内容贴在屏面上。
     */
    private static void applyScreenBasis(PoseStack pose, BlockState state) {
        SensorDisplayLayout.Axes ax = SensorDisplayLayout.axes(state);
        Direction facing = SensorDisplayLayout.facingOf(state);
        Direction right = ax.right();
        Direction up = ax.up();
        // JOML 列主序：列0=right, 列1=up, 列2=facing
        org.joml.Matrix3f basis = new org.joml.Matrix3f(
                right.getStepX(), right.getStepY(), right.getStepZ(),
                up.getStepX(), up.getStepY(), up.getStepZ(),
                facing.getStepX(), facing.getStepY(), facing.getStepZ());
        Quaternionf q = new Quaternionf().setFromNormalized(basis);
        pose.mulPose(q);
    }

    /** 相机大致朝向屏幕（或很近）才算可见。 */
    private static boolean isFacingDisplay(Minecraft mc, Vec3 blockCenter, SensorDisplayBlockEntity be) {
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        Vector3f look = mc.gameRenderer.getMainCamera().getLookVector();
        Vec3 to = blockCenter.subtract(cam);
        double len = to.length();
        if (len < 4.0) return true;
        to = to.scale(1.0 / len);
        double dot = to.x * look.x() + to.y * look.y() + to.z * look.z();
        // 约 75° 锥内
        return dot > 0.25;
    }

    private static void maybeWatch(BlockPos source) {
        long now = System.currentTimeMillis();
        if (source.equals(lastWatchPos) && now - lastWatchMs < 2000) return;
        lastWatchPos = source.immutable();
        lastWatchMs = now;
        RadarAddonNetwork.sendToServer(new WatchSensorFeedPacket(source));
    }

    private static void quad(VertexConsumer c, Matrix4f mat,
                             float x1, float y1, float x2, float y2, float z,
                             int argb, float u1, float v1, float u2, float v2, int light) {
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        c.vertex(mat, x1, y1, z).color(r, g, b, a).uv(u1, v1).uv2(light).endVertex();
        c.vertex(mat, x1, y2, z).color(r, g, b, a).uv(u1, v2).uv2(light).endVertex();
        c.vertex(mat, x2, y2, z).color(r, g, b, a).uv(u2, v2).uv2(light).endVertex();
        c.vertex(mat, x2, y1, z).color(r, g, b, a).uv(u2, v1).uv2(light).endVertex();
    }

    public static Vec3 blockWorldCenter(Level level, BlockPos pos) {
        if (level != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
            if (ship != null) {
                Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(
                        ship, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                if (w != null) return w;
            }
        }
        return Vec3.atCenterOf(pos);
    }

    private static long feedGeneration(BlockPos source, SensorDisplayMode mode, BlockPos secondary,
                                       BlockPos display) {
        if (mode == SensorDisplayMode.SPLIT) {
            long a = feedGeneration(source, SensorDisplayMode.SEARCH, null, display);
            long b = feedGeneration(secondary != null ? secondary : source, SensorDisplayMode.SONAR, null, display);
            return a * 31L + b;
        }
        if (mode == SensorDisplayMode.THREAT) {
            long a = source != null ? feedGeneration(source, SensorDisplayMode.SEARCH, null, display) : 0;
            long b = secondary != null ? feedGeneration(secondary, SensorDisplayMode.SONAR, null, display) : 0;
            long c = source != null ? feedGeneration(source, SensorDisplayMode.TRACKING, null, display) : 0;
            long d = secondary != null ? feedGeneration(secondary, SensorDisplayMode.TRACKING, null, display) : 0;
            return a * 31L + b * 17L + c * 13L + d * 7L
                    + (PeriscopeCueOverlay.find(secondary, source) != null ? 99L : 0L)
                    + ThreatDesktop.uiSerial(display) * 31L
                    + MissileChaseFeedCapture.frameId() * 19L;
        }
        if (source == null) return 0;
        return switch (mode) {
            case SONAR -> {
                var f = SensorFeedCache.getSonar(source);
                yield f == null ? 0 : f.generation;
            }
            case TRACKING -> {
                var f = SensorFeedCache.getTracking(source);
                yield f == null ? 0 : f.generation;
            }
            case AIRBORNE -> {
                var f = SensorFeedCache.getAirborne(source);
                yield f == null ? 0 : f.generation;
            }
            default -> {
                var f = SensorFeedCache.getSearch(source);
                yield f == null ? 0 : f.generation;
            }
        };
    }

    private static long lastSyncReqMs;
    private static BlockPos lastSyncPos;

    private static void maybeRequestSync(BlockPos source, SensorDisplayMode mode, long gen) {
        long now = System.currentTimeMillis();
        boolean stale = gen <= 0;
        if (!stale) {
            long age = switch (mode) {
                case SONAR -> {
                    var f = SensorFeedCache.getSonar(source);
                    yield f == null ? Long.MAX_VALUE : SensorFeedCache.ageMs(f.updatedAtMs);
                }
                case TRACKING -> {
                    var f = SensorFeedCache.getTracking(source);
                    yield f == null ? Long.MAX_VALUE : SensorFeedCache.ageMs(f.updatedAtMs);
                }
                case AIRBORNE -> {
                    var f = SensorFeedCache.getAirborne(source);
                    yield f == null ? Long.MAX_VALUE : SensorFeedCache.ageMs(f.updatedAtMs);
                }
                default -> {
                    var f = SensorFeedCache.getSearch(source);
                    yield f == null ? Long.MAX_VALUE : SensorFeedCache.ageMs(f.updatedAtMs);
                }
            };
            stale = age > 3500;
        }
        if (!stale) return;
        if (source.equals(lastSyncPos) && now - lastSyncReqMs < 1500) return;
        lastSyncPos = source.immutable();
        lastSyncReqMs = now;
        RadarAddonNetwork.sendToServer(new RequestSyncPacket(source));
    }

    @Override
    public boolean shouldRenderOffScreen(SensorDisplayBlockEntity be) {
        return be.isMaster();
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
