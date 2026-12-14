package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yourname.radaraddon.block.entity.AesaArrayBlockEntity;
import com.yourname.radaraddon.client.bb.*;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.WeakHashMap;

/** Bake the two rigid batches once per resource reload. Keep custom resource packs renderable. */
final class RadarMesh {
    private final BBModel model;
    private final WeakHashMap<AesaArrayBlockEntity, RadarMotion> states = new WeakHashMap<>();
    private BBFace[] fixed, dish;
    private Vector3f pivot;
    private RenderType layer;

    RadarMesh(BBModel model) {
        this.model = model;
        if (!model.animations.isEmpty() || model.textures.size() != 1) return;
        var base = new ArrayList<BBFace>();
        var array = new ArrayList<BBFace>();
        for (var root : model.root) {
            if (!(root instanceof BBBone bone) || !bone.visibility || bone.rotation.lengthSquared() != 0) return;
            boolean moving = "antenna".equals(bone.name);
            if (moving) pivot = bone.origin;
            for (var child : bone.children) {
                if (!(child instanceof BBMesh mesh) || child.origin.lengthSquared() != 0
                        || child.rotation.lengthSquared() != 0 || mesh.enableCulling()) return;
                for (var face : mesh.faces) {
                    if (face.texture != model.textures.getFirst()) return;
                    (moving ? array : base).add(face);
                }
            }
        }
        if (pivot == null || array.isEmpty()) return;
        fixed = base.toArray(BBFace[]::new);
        dish = array.toArray(BBFace[]::new);
        layer = RenderType.entityCutoutNoCull(model.textures.getFirst().location);
    }

    void render(PoseStack pose, MultiBufferSource buffers, int light,
                AesaArrayBlockEntity be, Direction facing, float partial) {
        if (layer == null) {
            BBModelRenderer.renderModel(model, pose, buffers, light, 0, 1, 1, 1, 1);
            return;
        }
        RadarMotion state = null;
        if (be != null && be.getLevel() != null && VS2ReflectionHelper.isLiveMinecraftLevel(be.getLevel())) {
            state = states.computeIfAbsent(be, ignored -> new RadarMotion());
            state.update(be, facing, partial);
        }
        VertexConsumer out = buffers.getBuffer(layer);
        draw(fixed, pose.last(), out, light, null);
        pose.pushPose();
        if (state != null) {
            pose.translate(pivot.x, pivot.y, pivot.z);
            pose.mulPose(Axis.YP.rotationDegrees(state.yaw));
            pose.mulPose(Axis.XP.rotationDegrees(state.pitch));
            pose.translate(-pivot.x, -pivot.y, -pivot.z);
        }
        draw(dish, pose.last(), out, light, state);
        pose.popPose();
    }

    private static void draw(BBFace[] faces, PoseStack.Pose pose, VertexConsumer out, int light, RadarMotion state) {
        Vector4f p = new Vector4f();
        Vector3f n = new Vector3f();
        boolean glow = state != null && state.intensity > 0.01f;
        for (var face : faces) {
            for (var v : face.vertices) {
                p.set(v.x, v.y, v.z, 1).mul(pose.pose());
                n.set(v.nx, v.ny, v.nz).mul(pose.normal());
                float r = 1, g = 1, b = 1;
                int lit = light;
                if (glow && v.z < -0.59f) {
                    // Feather the highlight across the original plate and rim, with no overlay pass.
                    float dx = (v.x - 0.42f * state.band) * 3.6f;
                    float dy = (v.y - 0.54f - 0.30f * state.height) * 1.45f;
                    float weight = Math.max(0, 1 - dx*dx - dy*dy);
                    float pulse = weight * weight * (3 - 2 * weight) * state.intensity;
                    r -= 0.38f * pulse;
                    b -= 0.09f * pulse;
                    lit = (light & 0xffff0000) | Math.max(light & 0xffff, Math.round(15 * pulse) << 4);
                }
                out.vertex(p.x, p.y, p.z, r, g, b, 1, v.u, v.v, OverlayTexture.NO_OVERLAY, lit, n.x, n.y, n.z);
            }
        }
    }
}
