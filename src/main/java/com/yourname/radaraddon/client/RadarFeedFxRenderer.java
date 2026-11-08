package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.block.entity.RadarAntennaBlockEntity;
import com.yourname.radaraddon.block.entity.SearchRadarBlockEntity;
import com.yourname.radaraddon.block.entity.TrackingRadarBlockEntity;
import com.yourname.radaraddon.client.screen.RadarFeedScreen;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.radar.AntennaIndex;
import com.yourname.radaraddon.radar.RadarAperture;
import com.yourname.radaraddon.radar.RadarFeedFx;
import com.yourname.radaraddon.radar.RadarFeedOps;
import com.yourname.radaraddon.radar.RadarFeedOpenSnap;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.List;

/**
 * 馈源调谐预览 + 甲板开机锥。自有 ImmediateMeshGuard，不碰 FAR_MESH / 全局 Tesselator。
 * 顶层类，禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class RadarFeedFxRenderer {

    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("feed_fx", 32768);
    private static final float[] RGB = new float[3];
    private static long lastPrfGameTime;
    private static BlockPos lastPrfPos;

    private RadarFeedFxRenderer() {}

    public static void forgetAll() {
        lastPrfGameTime = 0L;
        lastPrfPos = null;
        RadarFeedScreen.clearLive();
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
        boolean feedGui = RadarFeedScreen.isOpen();
        if (ShaderPipelineCompat.packInUse() && mc.screen != null && !feedGui) return;
        if (!MESH.tryEnter()) return;

        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        try {
            pose.translate(-cam.x, -cam.y, -cam.z);
            Matrix4f mat = pose.last().pose();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            RenderSystem.depthMask(false);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.lineWidth(2.0f);
            BufferBuilder buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            int drawn = 0;
            BlockPos skip = null;
            if (feedGui) {
                skip = drawPreview(buf, mat, mc);
                if (skip != null) drawn++;
            }
            drawn += drawRadiating(buf, mat, mc, skip, RadarFeedFx.MAX_CONES - drawn);
            MESH.drawIfBuilding();
        } catch (Throwable t) {
            MESH.discardQuiet();
        } finally {
            try {
                RenderSystem.lineWidth(1.0f);
                RenderSystem.depthMask(true);
                RenderSystem.enableCull();
                RenderSystem.disableBlend();
                pose.popPose();
            } catch (Throwable ignored) {
            }
            MESH.exit();
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(mc.level)) return;
        Level level = mc.level;
        long gt = level.getGameTime();
        BlockPos eye = mc.player.blockPosition();
        List<AntennaIndex.Nearby> near;
        try {
            near = AntennaIndex.listNearbyWorld(level, eye);
        } catch (Throwable t) {
            return;
        }
        for (AntennaIndex.Nearby n : near) {
            if (n == null || n.ant() == null) continue;
            if (n.distM() > RadarFeedFx.AUDIO_NEAR) continue;
            RadarAntennaBlockEntity ant = n.ant();
            if (!consoleRadiating(level, ant)) continue;
            RadarBand band = RadarBand.fromGHz(ant.feedGhz());
            int period = RadarFeedFx.pulsePeriodTicks(band);
            if (gt - lastPrfGameTime < period) return;
            if (n.pos().equals(lastPrfPos) && gt - lastPrfGameTime < period) return;
            lastPrfGameTime = gt;
            lastPrfPos = n.pos().immutable();
            try {
                float pitch = band == RadarBand.L ? 0.72f
                        : band == RadarBand.S ? 0.88f
                        : band == RadarBand.C ? 1.05f
                        : band == RadarBand.KU ? 1.35f : 1.18f;
                mc.player.playNotifySound(ModSounds.RADIO_KEY.get(), SoundSource.BLOCKS, 0.08f, pitch);
            } catch (Throwable ignored) {
            }
            return;
        }
    }

    private static BlockPos drawPreview(BufferBuilder buf, Matrix4f mat, Minecraft mc) {
        RadarFeedOpenSnap snap = RadarFeedScreen.liveSnap();
        if (snap == null || mc.level == null) return null;
        RadarAntennaBlockEntity ant = AntennaIndex.getIfPresent(mc.level, snap.worldPos);
        if (ant == null) {
            ant = RadarFeedOps.nearestAntenna(mc.level, snap.worldPos);
        }
        if (ant == null) return null;
        Vec3 o = AntennaIndex.worldPos(mc.level, ant.getBlockPos());
        if (o.distanceToSqr(mc.player.position()) > RadarFeedFx.PREVIEW_NEAR * RadarFeedFx.PREVIEW_NEAR) {
            return ant.getBlockPos();
        }
        Vec3 bore = ant.viewVectorWorld();
        float ghz = RadarFeedScreen.liveGhz();
        float hpbw = RadarFeedScreen.liveHpbw();
        RadarBand band = RadarBand.fromGHz(ghz);
        RadarFeedFx.bandRgb(band, RGB);
        float inner = RadarFeedFx.hpbwHalf(hpbw);
        double dish = Math.sqrt(Math.max(1, snap.apBlocks));
        double req = RadarAperture.requiredIllumDeg(dish, snap.feedAlong);
        float outer = RadarFeedFx.dishHalf(req);
        boolean spill = RadarAperture.spillover(hpbw, req);
        long gt = mc.level.getGameTime();
        paintCone(buf, mat, o, bore, inner, outer, spill, true, gt, band);
        return ant.getBlockPos();
    }

    private static int drawRadiating(BufferBuilder buf, Matrix4f mat, Minecraft mc,
                                     BlockPos skip, int budget) {
        if (budget <= 0 || mc.level == null) return 0;
        int drawn = 0;
        List<AntennaIndex.Nearby> near;
        try {
            near = AntennaIndex.listNearbyWorld(mc.level, mc.player.blockPosition());
        } catch (Throwable t) {
            return 0;
        }
        for (AntennaIndex.Nearby n : near) {
            if (drawn >= budget) break;
            if (n == null || n.ant() == null) continue;
            if (skip != null && skip.equals(n.pos())) continue;
            if (n.distM() > RadarFeedFx.RADIATE_NEAR) continue;
            RadarAntennaBlockEntity ant = n.ant();
            int kind = consoleKind(mc.level, ant);
            if (kind == 0) continue;
            Vec3 o = AntennaIndex.worldPos(mc.level, n.pos());
            Vec3 bore = ant.viewVectorWorld();
            RadarBand band = RadarBand.fromGHz(ant.feedGhz());
            RadarFeedFx.bandRgb(band, RGB);
            float inner = RadarFeedFx.hpbwHalf(ant.feedHpbw());
            float search = ant.searchHalfDeg(band);
            float outer = kind == 2 ? Math.min(inner, Math.max(8f, inner * 0.55f)) : search;
            boolean spill = RadarAperture.spillover(ant.feedHpbw(),
                    RadarAperture.requiredIllumDeg(Math.sqrt(ant.apertureBlocks()), ant.feedAlong()));
            boolean previewish = kind == 2;
            paintCone(buf, mat, o, bore, inner, outer, spill, previewish, mc.level.getGameTime(), band);
            drawn++;
        }
        return drawn;
    }

    /** 0 off, 1 search, 2 fcr lock/pencil */
    private static int consoleKind(Level level, RadarAntennaBlockEntity ant) {
        if (ant == null) return 0;
        int kind = 0;
        try {
            for (BlockPos c : ant.linkConsoles()) {
                BlockEntity be = ExistingBlockEntities.get(level, c);
                if (be instanceof SearchRadarBlockEntity s
                        && s.isPowered() && !s.isWarmingUp() && !s.isCoolingDown()) {
                    kind = Math.max(kind, 1);
                } else if (be instanceof TrackingRadarBlockEntity t
                        && t.isPowered() && !t.isWarmingUp() && !t.isCoolingDown()) {
                    kind = t.getLockedShipId() != 0L ? 2 : Math.max(kind, 1);
                }
            }
        } catch (Throwable ignored) {
        }
        return kind;
    }

    private static boolean consoleRadiating(Level level, RadarAntennaBlockEntity ant) {
        return consoleKind(level, ant) != 0;
    }

    private static void paintCone(BufferBuilder buf, Matrix4f mat, Vec3 o, Vec3 bore,
                                  float inner, float outer, boolean spill, boolean fcrPencil,
                                  long gameTime, RadarBand band) {
        if (o == null || bore == null || bore.lengthSqr() < 1e-10) return;
        Vec3 origin = o.add(bore.normalize().scale(0.55));
        float pulse = 0.48f + 0.16f * (float) Math.sin(gameTime * 0.21);
        RadarFeedFx.drawCone(buf, mat, origin, bore, inner, RadarFeedFx.CONE_LEN, RadarFeedFx.SEGMENTS,
                RGB[0], RGB[1], RGB[2], pulse, false);
        if (!fcrPencil && outer > inner + 3f) {
            RadarFeedFx.drawCone(buf, mat, origin, bore, outer, RadarFeedFx.CONE_LEN * 0.92,
                    RadarFeedFx.SEGMENTS, RGB[0], RGB[1], RGB[2], pulse * 0.35f, true);
        }
        if (spill) {
            RadarFeedFx.drawCone(buf, mat, origin, bore, inner, RadarFeedFx.CONE_LEN * 1.08,
                    8, 1f, 0.38f, 0.22f, pulse * 0.4f, true);
        }
        RadarFeedFx.drawPulseRing(buf, mat, origin, bore, inner, RadarFeedFx.CONE_LEN,
                RadarFeedFx.pulsePhase(gameTime, band), RadarFeedFx.SEGMENTS,
                RGB[0], RGB[1], RGB[2], pulse * 0.9f);
    }
}
