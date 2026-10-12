package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.block.AirborneRadarBlock;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.client.display.DisplayTexturePool;
import com.yourname.radaraddon.client.display.PpiDetail;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.display.SensorDisplayMode;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RequestSyncPacket;
import com.yourname.radaraddon.network.WatchSensorFeedPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/**
 * 座舱 HUD 面投影机载 PPI（模型本体仍走 JSON）。
 */
public class AirborneRadarBlockEntityRenderer implements BlockEntityRenderer<AirborneRadarBlockEntity> {

    private static final int FULL_BRIGHT = 0x00F000F0;
    private static final double MAX_DIST_SQ = 48.0 * 48.0;
    private static BlockPos lastWatchPos;
    private static long lastWatchMs;
    private static BlockPos lastSyncPos;
    private static long lastSyncReqMs;

    public AirborneRadarBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public void render(AirborneRadarBlockEntity be, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int packedLight, int packedOverlay) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        BlockPos pos = be.getBlockPos();
        Vec3 center = Vec3.atCenterOf(pos);
        if (VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, pos);
            if (ship != null) {
                Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(
                        ship, pos.getX() + 0.5, pos.getY() + 0.85, pos.getZ() + 0.5);
                if (w != null) center = w;
            }
        }
        double distSq = mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(center);
        if (distSq > MAX_DIST_SQ) return;

        BlockState state = be.getBlockState();
        if (!(state.getBlock() instanceof AirborneRadarBlock)) return;
        Direction facing = state.getValue(AirborneRadarBlock.FACING);

        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(pos);
        long gen = feed == null ? 0L : feed.generation;
        maybeWatch(pos, be.isPowered());
        maybeRequestSync(pos, gen);

        ResourceLocation tex = DisplayTexturePool.getTextureLocation(
                pos, SensorDisplayMode.AIRBORNE, Math.max(0L, gen), 256, true, PpiDetail.HIGH, null);

        pose.pushPose();
        pose.translate(0.5, 0.0, 0.5);
        pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(switch (facing) {
            case EAST -> 90f;
            case SOUTH -> 180f;
            case WEST -> 270f;
            default -> 0f;
        }));
        pose.translate(-0.5, 0.0, -0.5);
        // HUD 玻璃北面（模型 from z=9）：朝座椅内侧
        float x0 = 4.0f / 16.0f;
        float x1 = 12.0f / 16.0f;
        float y0 = 11.0f / 16.0f;
        float y1 = 20.0f / 16.0f;
        float z = 9.05f / 16.0f;
        Matrix4f mat = pose.last().pose();
        VertexConsumer vc = buffers.getBuffer(RenderType.text(tex));
        quad(vc, mat, x0, y0, x1, y1, z, 0xFFFFFFFF, 0f, 1f, 1f, 0f, FULL_BRIGHT);
        pose.popPose();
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

    private static void maybeWatch(BlockPos source, boolean powered) {
        if (!powered) return;
        long now = System.currentTimeMillis();
        if (source.equals(lastWatchPos) && now - lastWatchMs < 2000) return;
        lastWatchPos = source.immutable();
        lastWatchMs = now;
        RadarAddonNetwork.sendToServer(new WatchSensorFeedPacket(source));
    }

    private static void maybeRequestSync(BlockPos source, long gen) {
        long now = System.currentTimeMillis();
        SensorFeedCache.AirborneFeed f = SensorFeedCache.getAirborne(source);
        boolean stale = f == null || gen <= 0 || SensorFeedCache.ageMs(f.updatedAtMs) > 3500;
        if (!stale) return;
        if (source.equals(lastSyncPos) && now - lastSyncReqMs < 1500) return;
        lastSyncPos = source.immutable();
        lastSyncReqMs = now;
        RadarAddonNetwork.sendToServer(new RequestSyncPacket(source));
    }

    @Override
    public boolean shouldRenderOffScreen(AirborneRadarBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 64;
    }
}
