package com.yourname.radaraddon.cannon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.cannon.AutocannonShellEntity;
import com.yourname.radaraddon.client.LightOnlyLayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

public final class CannonTracerRenderer extends EntityRenderer<AutocannonShellEntity> {
    public CannonTracerRenderer(EntityRendererProvider.Context context) { super(context); }
    @Override public ResourceLocation getTextureLocation(AutocannonShellEntity shell) { return TextureAtlas.LOCATION_BLOCKS; }

    @Override public void render(AutocannonShellEntity shell, float yaw, float partial, PoseStack stack,
                                 MultiBufferSource buffers, int light) {
        if (!shell.tracer()) return;
        Vec3 from = new Vec3(shell.xo, shell.yo, shell.zo), to = shell.position();
        if (to.distanceToSqr(from) < 1e-8) return;
        Vec3 origin = from.lerp(to, partial);
        var hit = shell.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shell));
        Vec3 head = hit.getType() == HitResult.Type.BLOCK && from.distanceToSqr(hit.getLocation()) < from.distanceToSqr(origin)
                ? hit.getLocation() : origin;
        Vec3 step = head.subtract(from);
        if (step.lengthSqr() < 1e-8) return;
        Vec3 side = step.cross(entityRenderDispatcher.camera.getPosition().subtract(head)).normalize();
        if (side.lengthSqr() < .1) side = new Vec3(0, .01, .99);
        Vec3 tip = head.subtract(origin);
        double speed = shell.getDeltaMovement().length();
        double length = Math.min(step.length(), Math.min(2.7, Math.max(1.8, speed * .26)));
        Vec3 tail = tip.subtract(step.normalize().scale(length));
        RenderSystem.enableDepthTest();
        VertexConsumer vc = LightOnlyLayer.buffer(buffers, RenderType.lightning());
        Matrix4f pose = stack.last().pose();
        double width = shell.large() ? 1.17 : 1;
        ribbon(vc, pose, tail, tip, side.scale(.021 * width), 196, 80);
        ribbon(vc, pose, tail.lerp(tip,.32), tip, side.scale(.009 * width), 230, 225);
    }

    private static void ribbon(VertexConsumer vc, Matrix4f m, Vec3 start, Vec3 end, Vec3 w, int green, int alpha) {
        Vec3 thin = w.scale(.21);
        vertex(vc, m, start, thin, 1, 112, 0);
        vertex(vc, m, start, thin, -1, 112, 0);
        vertex(vc, m, end, w, -1, green, alpha);
        vertex(vc, m, end, w, 1, green, alpha);
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, Vec3 v, Vec3 w, float scale, int green, int alpha) {
        vc.vertex(m, (float)(v.x + w.x * scale), (float)(v.y + w.y * scale), (float)(v.z + w.z * scale))
                .color(alpha == 0 ? 168 : 255, green, green == 230 ? 152 : 54, alpha).endVertex();
    }
}
