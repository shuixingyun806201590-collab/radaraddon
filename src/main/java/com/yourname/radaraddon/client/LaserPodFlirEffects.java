package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.display.DroneStationTgpKeys;
import com.yourname.radaraddon.client.display.WingmanEoFeedCapture;
import com.yourname.radaraddon.entity.PeriscopeCameraEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;

/**
 * 吊舱 FLIR（白热）：
 * <ul>
 *   <li>生物：品红自发光模型 → 后处理成白色剪影</li>
 *   <li>VS 舰船 / 地形：走原生网格，只做全屏亮度+局部对比后处理（不叠船体几何）</li>
 *   <li>PostChain 在 {@code AFTER_LEVEL}（世界之后、HUD 之前），HUD 保持彩色</li>
 * </ul>
 */
@OnlyIn(Dist.CLIENT)
public final class LaserPodFlirEffects {

    private static final Minecraft mc = Minecraft.getInstance();
    private static final ResourceLocation FLIR_POST =
            new ResourceLocation(RadarAddonMod.MOD_ID, "shaders/post/flir.json");
    private static final ResourceLocation FLIR_HOT =
            new ResourceLocation(RadarAddonMod.MOD_ID, "textures/misc/flir_hot.png");

    private static PostChain flirChain;
    private static int chainW = -1;
    private static int chainH = -1;
    private static boolean chainFailed;
    private static boolean loggedFail;
    private static boolean flirReentry;
    private static net.minecraft.client.multiplayer.ClientLevel heatLevel;
    private static long heatTick = Long.MIN_VALUE;
    private static Vec3 heatOrigin = Vec3.ZERO;
    private static final java.util.List<BlockPos> heatBlocks = new java.util.ArrayList<>();
    private static final java.util.List<Entity> heatEntities = new java.util.ArrayList<>();

    private LaserPodFlirEffects() {}

    public static boolean isFlirActive() {
        if (MissileChaseCamController.isActive()) return false;
        if (LaserPodClientController.isActive() && LaserPodClientController.isFlirMode()) return true;
        if (CannonScopeClientController.isModernThermal()) return true;
        if (com.yourname.radaraddon.client.display.RcwsFeedCapture.thermalActive()) return true;
        return WingmanEoFeedCapture.isCapturing() && DroneStationTgpKeys.flirWanted();
    }

    public static void onFlirChanged(boolean enabled) {
        if (!enabled) destroyChain();
    }

    public static void resetChainFailure() {
        chainFailed = false;
        loggedFail = false;
        destroyChain();
    }

    private static void destroyChain() {
        if (flirChain != null) {
            try {
                flirChain.close();
            } catch (Exception ignored) {
            }
        }
        flirChain = null;
        chainW = -1;
        chainH = -1;
        heatLevel = null;
        heatTick = Long.MIN_VALUE;
        heatBlocks.clear();
        heatEntities.clear();
    }

    private static void ensureChain() {
        if (flirChain != null || chainFailed) return;
        try {
            flirChain = new PostChain(
                    mc.getTextureManager(),
                    mc.getResourceManager(),
                    mc.getMainRenderTarget(),
                    FLIR_POST);
            chainW = mc.getWindow().getWidth();
            chainH = mc.getWindow().getHeight();
            flirChain.resize(chainW, chainH);
            RadarAddonMod.LOGGER.info("[LaserPod FLIR] PostChain loaded");
        } catch (Exception e) {
            chainFailed = true;
            flirChain = null;
            if (!loggedFail) {
                loggedFail = true;
                RadarAddonMod.LOGGER.warn("[LaserPod FLIR] PostChain failed: {}", e.toString());
            }
        }
    }

    private static void resizeIfNeeded() {
        if (flirChain == null) return;
        int w = mc.getWindow().getWidth();
        int h = mc.getWindow().getHeight();
        if (w != chainW || h != chainH) {
            chainW = w;
            chainH = h;
            try {
                flirChain.resize(w, h);
            } catch (Exception ignored) {
            }
        }
    }

    private static void restoreGuiGlState() {
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        // 回到主 FBO，避免 PostChain 留在 swap 上导致后续 GUI 画丢 / 半屏发白
        mc.getMainRenderTarget().bindWrite(true);
    }

    /** 世界（含实体/舰影）画完后做后处理；此时尚未画 GUI，HUD 不会消失/变灰。 */
    @SubscribeEvent
    public static void onAfterLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (!isFlirActive()) {
            if (flirChain != null) destroyChain();
            return;
        }
        if (ShaderPipelineCompat.packInUse()) {
            if (flirChain != null) destroyChain();
            return;
        }
        if (mc.level == null || mc.player == null) return;
        ensureChain();
        if (flirChain == null) return;
        resizeIfNeeded();
        try {
            flirChain.process(event.getPartialTick());
        } catch (Exception e) {
            destroyChain();
            chainFailed = true;
            if (!loggedFail) {
                loggedFail = true;
                RadarAddonMod.LOGGER.warn("[LaserPod FLIR] process failed: {}", e.toString());
            }
        } finally {
            restoreGuiGlState();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        if (!isFlirActive()) return;
        event.setRed(0.16f);
        event.setGreen(0.16f);
        event.setBlue(0.17f);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onFog(ViewportEvent.RenderFog event) {
        if (!isFlirActive()) return;
        event.setNearPlaneDistance(80f);
        event.setFarPlaneDistance(flirChain != null ? 960f : 80f);
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingPre(RenderLivingEvent.Pre<?, ?> event) {
        if (!isFlirActive()) return;
        if (ShaderPipelineCompat.packInUse()) return;
        if (flirReentry) return;

        LivingEntity entity = event.getEntity();
        if (entity == mc.player) return;
        String rn = event.getRenderer().getClass().getName().toLowerCase();
        if (rn.contains("geo") || rn.contains("gecko") || rn.contains("azurelib")
                || rn.contains("smartbone") || rn.contains("geckolib")) {
            return;
        }

        event.setCanceled(true);
        float pt = event.getPartialTick();
        float yaw = Mth.rotLerp(pt, entity.yRotO, entity.getYRot());

        MultiBufferSource src = event.getMultiBufferSource();
        MultiBufferSource hotBuf = type -> src.getBuffer(RenderType.entityTranslucentEmissive(FLIR_HOT));

        flirReentry = true;
        try {
            @SuppressWarnings({"unchecked", "rawtypes"})
            LivingEntityRenderer renderer = (LivingEntityRenderer) event.getRenderer();
            renderer.render(entity, yaw, pt, event.getPoseStack(), hotBuf, 0xF000F0);
        } catch (Exception e) {
            if (!loggedFail) {
                RadarAddonMod.LOGGER.warn("[LaserPod FLIR] entity redraw failed: {}", e.toString());
            }
        } finally {
            flirReentry = false;
        }
    }

    /** 在实体之后、后处理之前：火/岩浆热源 + 实体热盒。船体走原生网格 + FLIR 后处理。 */
    @SubscribeEvent
    public static void onLevelAfterEntities(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) return;
        if (!isFlirActive() || mc.level == null || mc.player == null) return;
        if (ShaderPipelineCompat.packInUse()) return;

        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.polygonOffset(-3.2f, -8.0f);
        RenderSystem.enablePolygonOffset();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);

        Vec3 tip = LaserPodClientController.getTipPos();
        Vec3 origin = (tip != null && tip.lengthSqr() > 1.0) ? tip : cam;
        double maxRangeSq = 1024.0 * 1024.0;

        BufferBuilder buf = EoRenderMesh.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        try {
            Matrix4f worldMat = pose.last().pose();
            refreshHeat(origin);
            drawWorldHeat(buf, worldMat, origin);
            for (Entity e : heatEntities) {
                if (e.isRemoved()) continue;
                if (!shouldHighlightEntity(e, origin, maxRangeSq)) continue;
                emitSolidBox(buf, worldMat, e.getBoundingBox().inflate(0.04), 1f, 0f, 1f, 0.95f);
            }
            EoRenderMesh.draw();
        } catch (Throwable ignored) {
        } finally {
            EoRenderMesh.discardIfBuilding();
        }

        RenderSystem.disablePolygonOffset();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        pose.popPose();
    }

    private static void drawWorldHeat(BufferBuilder buf, Matrix4f mat, Vec3 origin) {
        for (BlockPos pos : heatBlocks) emitCube(buf, mat, pos.getX(), pos.getY(), pos.getZ(),
                pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1, 1f, 0f, 1f, 1f);
    }

    /** Environment collection is 2 Hz, never a block/world scan per rendered view. */
    private static void refreshHeat(Vec3 origin) {
        long tick = mc.level.getGameTime();
        if (heatLevel == mc.level && tick >= heatTick && tick - heatTick < 10 && heatOrigin.distanceToSqr(origin) < 64) return;
        heatLevel = mc.level; heatTick = tick; heatOrigin = origin;
        heatBlocks.clear(); heatEntities.clear();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (shouldHighlightEntity(e, origin, 1024 * 1024)) heatEntities.add(e);
        }
        int r = 12;
        int ox = Mth.floor(origin.x);
        int oy = Mth.floor(origin.y);
        int oz = Mth.floor(origin.z);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int cap = 280;
        int n = 0;
        for (int x = ox - r; x <= ox + r && n < cap; x++) {
            for (int y = oy - 6; y <= oy + 12 && n < cap; y++) {
                for (int z = oz - r; z <= oz + r && n < cap; z++) {
                    if ((x - ox) * (x - ox) + (z - oz) * (z - oz) > r * r) continue;
                    cursor.set(x, y, z);
                    if (!mc.level.isLoaded(cursor)) continue;
                    BlockState state = mc.level.getBlockState(cursor);
                    if (!isHeatBlock(state)) continue;
                    heatBlocks.add(cursor.immutable());
                    n++;
                }
            }
        }
    }

    private static boolean isHeatBlock(BlockState s) {
        if (s.isAir()) return false;
        var b = s.getBlock();
        if (b == Blocks.FIRE || b == Blocks.SOUL_FIRE || b == Blocks.LAVA
                || b == Blocks.MAGMA_BLOCK) {
            return true;
        }
        if (b instanceof CampfireBlock) {
            return s.hasProperty(CampfireBlock.LIT) && s.getValue(CampfireBlock.LIT);
        }
        if (b instanceof AbstractFurnaceBlock) {
            return s.hasProperty(AbstractFurnaceBlock.LIT) && s.getValue(AbstractFurnaceBlock.LIT);
        }
        return false;
    }

    private static boolean shouldHighlightEntity(Entity e, Vec3 origin, double maxRangeSq) {
        if (e == null || e == mc.player) return false;
        if (e instanceof PeriscopeCameraEntity) return false;
        if (e.distanceToSqr(origin.x, origin.y, origin.z) > maxRangeSq) return false;
        if (isVsPhysicsHull(e)) return false;
        if (e instanceof LivingEntity) return true;
        if (e instanceof Boat || e instanceof AbstractMinecart) return true;
        return e.isAttackable() && e.getBbHeight() >= 0.35f && !(e instanceof Projectile);
    }

    private static boolean isVsPhysicsHull(Entity e) {
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        if (key == null) return false;
        String ns = key.getNamespace();
        String path = key.getPath();
        if (e instanceof LivingEntity) return false;
        if (ns.contains("valkyrien") || ns.contains("vs_tournament") || ns.contains("eureka")
                || ns.contains("warium") || ns.contains("clockwork")) {
            return true;
        }
        return path.contains("ship") || path.contains("physics") || path.contains("contraption");
    }

    private static void emitSolidBox(BufferBuilder buf, Matrix4f mat, AABB box,
                                     float r, float g, float b, float a) {
        emitCube(buf, mat,
                (float) box.minX, (float) box.minY, (float) box.minZ,
                (float) box.maxX, (float) box.maxY, (float) box.maxZ,
                r, g, b, a);
    }

    private static void emitCube(BufferBuilder buf, Matrix4f mat,
                                 float minX, float minY, float minZ,
                                 float maxX, float maxY, float maxZ,
                                 float r, float g, float b, float a) {
        // +Y
        buf.vertex(mat, minX, maxY, minZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, maxX, maxY, minZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, maxX, maxY, maxZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, minX, maxY, maxZ).color(r, g, b, a).endVertex();
        // -Y
        buf.vertex(mat, minX, minY, maxZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, maxX, minY, maxZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, maxX, minY, minZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, minX, minY, minZ).color(r, g, b, a).endVertex();
        // +Z
        buf.vertex(mat, minX, minY, maxZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, minX, maxY, maxZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, maxX, maxY, maxZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, maxX, minY, maxZ).color(r, g, b, a).endVertex();
        // -Z
        buf.vertex(mat, maxX, minY, minZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, maxX, maxY, minZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, minX, maxY, minZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, minX, minY, minZ).color(r, g, b, a).endVertex();
        // +X
        buf.vertex(mat, maxX, minY, maxZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, maxX, maxY, maxZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, maxX, maxY, minZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, maxX, minY, minZ).color(r, g, b, a).endVertex();
        // -X
        buf.vertex(mat, minX, minY, minZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, minX, maxY, minZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, minX, maxY, maxZ).color(r, g, b, a).endVertex();
        buf.vertex(mat, minX, minY, maxZ).color(r, g, b, a).endVertex();
    }
}
