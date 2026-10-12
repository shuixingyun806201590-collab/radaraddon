package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 飞机视觉实体渲染器——轻量客户端实体，纯用于渲染飞机模型+尾迹粒子
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/client/PlaneVisualRenderer.java
 *
 * 说明：这是客户端专用的视觉实体，不注册到服务端。
 * 实际中队位置由 SquadronSyncPacket 同步，在 RtsHudRenderer 中渲染三角UI。
 * 当需要高质量模型渲染时（近距离），才创建此实体。
 */
@OnlyIn(Dist.CLIENT)
public class PlaneVisualRenderer extends EntityRenderer<PlaneVisualRenderer.PlaneVisualEntity> {

    public static final ResourceLocation F4U_TEXTURE =
            new ResourceLocation("radaraddon", "textures/entity/f4u.png");

    public PlaneVisualRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(PlaneVisualEntity entity) {
        return F4U_TEXTURE;
    }

    @Override
    public void render(PlaneVisualEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();

        Vec3 pos = entity.getVisualPosition(partialTick);
        poseStack.translate(pos.x, pos.y, pos.z);

        float yaw = entity.getVisualYaw();
        float pitch = entity.getVisualPitch();
        float roll = entity.getVisualRoll();

        poseStack.mulPose(Axis.YP.rotationDegrees(-yaw + 90));
        poseStack.mulPose(Axis.XP.rotationDegrees(pitch));
        poseStack.mulPose(Axis.ZP.rotationDegrees(roll));

        float scale = 0.02f;
        poseStack.scale(scale, scale, scale);

        renderFallbackModel(poseStack, buffer, packedLight);

        poseStack.popPose();

        if (entity.isEngineOn() && entity.tickCount % 2 == 0) {
            spawnEngineParticles(entity.level(), pos, yaw, pitch);
        }
    }

    private void renderFallbackModel(PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        VertexConsumer builder = buffer.getBuffer(RenderType.entityCutout(F4U_TEXTURE));
        PoseStack.Pose pose = poseStack.last();

        float len = 20f, wing = 10f, h = 5f;
        int color = 0xFFFFFF;
        float r = ((color >> 16) & 0xFF) / 255f;
        float g = ((color >> 8) & 0xFF) / 255f;
        float b = (color & 0xFF) / 255f;

        vertex(builder, pose, 0, h, 0, r, g, b, packedLight);
        vertex(builder, pose, -len, 0, wing, r, g, b, packedLight);
        vertex(builder, pose, -len, 0, -wing, r, g, b, packedLight);

        vertex(builder, pose, 0, -h * 0.5f, 0, r * 0.7f, g * 0.7f, b * 0.7f, packedLight);
        vertex(builder, pose, -len, 0, -wing, r * 0.7f, g * 0.7f, b * 0.7f, packedLight);
        vertex(builder, pose, -len, 0, wing, r * 0.7f, g * 0.7f, b * 0.7f, packedLight);
    }

    private void vertex(VertexConsumer builder, PoseStack.Pose pose,
                        float x, float y, float z,
                        float r, float g, float b, int packedLight) {
        builder.vertex(pose.pose(), x, y, z)
                .color(r, g, b, 1.0f)
                .uv(0, 0)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(packedLight)
                .normal(pose.normal(), 0, 1, 0)
                .endVertex();
    }

    private void spawnEngineParticles(Level level, Vec3 pos, float yaw, float pitch) {
        if (level == null) return;
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        double cosY = Math.cos(yawRad);
        double sinY = Math.sin(yawRad);
        double cosP = Math.cos(pitchRad);

        for (int i = 0; i < 3; i++) {
            double offset = -2.0 - i * 0.5;
            double px = pos.x + cosY * cosP * offset + (Math.random() - 0.5) * 0.3;
            double py = pos.y - Math.sin(pitchRad) * offset + (Math.random() - 0.5) * 0.3;
            double pz = pos.z + sinY * cosP * offset + (Math.random() - 0.5) * 0.3;

            level.addParticle(net.minecraft.core.particles.ParticleTypes.SMOKE,
                    px, py, pz, -cosY * cosP * 0.3, Math.sin(pitchRad) * 0.1, -sinY * cosP * 0.3);
        }

        level.addParticle(net.minecraft.core.particles.ParticleTypes.FLAME,
                pos.x - cosY * cosP * 1.5, pos.y + Math.sin(pitchRad) * 1.5, pos.z - sinY * cosP * 1.5,
                0, 0, 0);
    }

    // ── 视觉实体 ──────────────────────────────────────────

    public static class PlaneVisualEntity extends Entity {
        private float visualYaw = 0;
        private float visualPitch = 0;
        private float visualRoll = 0;
        private boolean engineOn = false;
        private Vec3 renderPos = Vec3.ZERO;
        private Vec3 prevRenderPos = Vec3.ZERO;

        public PlaneVisualEntity(EntityType<?> type, Level level) {
            super(type, level);
            this.noPhysics = true;
            this.setNoGravity(true);
        }

        public void setVisualAngles(float yaw, float pitch, float roll) {
            this.visualYaw = yaw;
            this.visualPitch = pitch;
            this.visualRoll = roll;
        }

        public float getVisualYaw() { return visualYaw; }
        public float getVisualPitch() { return visualPitch; }
        public float getVisualRoll() { return visualRoll; }
        public boolean isEngineOn() { return engineOn; }
        public void setEngineOn(boolean on) { this.engineOn = on; }

        public void setRenderPos(Vec3 pos) {
            this.prevRenderPos = this.renderPos;
            this.renderPos = pos;
            this.setPos(pos.x, pos.y, pos.z);
        }

        /**
         * 获取插值位置（注意：不是覆盖父类的 getPosition，父类的是final）
         */
        public Vec3 getVisualPosition(float partialTick) {
            return new Vec3(
                    net.minecraft.util.Mth.lerp(partialTick, prevRenderPos.x, renderPos.x),
                    net.minecraft.util.Mth.lerp(partialTick, prevRenderPos.y, renderPos.y),
                    net.minecraft.util.Mth.lerp(partialTick, prevRenderPos.z, renderPos.z)
            );
        }

        @Override
        public void tick() {
            // 视觉实体不执行物理更新，位置由外部同步
        }

        @Override
        protected void defineSynchedData() {}

        @Override
        protected void readAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {}

        @Override
        protected void addAdditionalSaveData(net.minecraft.nbt.CompoundTag tag) {}
    }

    // ── 注册 ──────────────────────────────────────────────

    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, RadarAddonMod.MOD_ID);

    public static final RegistryObject<EntityType<PlaneVisualEntity>> PLANE_VISUAL =
            ENTITY_TYPES.register("plane_visual",
                    () -> EntityType.Builder.<PlaneVisualEntity>of(PlaneVisualEntity::new, MobCategory.MISC)
                            .sized(2.0f, 1.0f)
                            .clientTrackingRange(256)
                            .updateInterval(1)
                            .build("plane_visual"));

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(PLANE_VISUAL.get(), PlaneVisualRenderer::new);
    }
}
