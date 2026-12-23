package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.client.perf.FrozenBlockGpu;
import com.yourname.radaraddon.client.perf.FrozenVertices;
import net.minecraft.client.Minecraft;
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

/** Bake the rigid batches once per resource reload. Keep custom resource packs renderable. */
final class RadarMesh {
    private final BBModel model;
    private final WeakHashMap<AesaArrayBlockEntity, RadarMotion> states = new WeakHashMap<>();
    private BBFace[] fixed, carriage, dish;
    private Vector3f pivot;
    private RenderType layer;
    private static final boolean GPU = !Boolean.getBoolean("radaraddon.disableRadarMeshGpu");
    private static BufferBuilder scratch;
    private final FrozenBlockGpu[] rigid = new FrozenBlockGpu[3];
    private final int[] counts = new int[3];
    private boolean failed;
    private long retryAt;

    RadarMesh(BBModel model) {
        this.model = model;
        if (!model.animations.isEmpty() || model.textures.size() != 1) return;
        var base = new ArrayList<BBFace>();
        var yoke = new ArrayList<BBFace>();
        var array = new ArrayList<BBFace>();
        for (var root : model.root) {
            if (!(root instanceof BBBone bone) || !bone.visibility || bone.rotation.lengthSquared() != 0) return;
            boolean moving = "antenna".equals(bone.name);
            if (moving) pivot = bone.origin;
            for (var child : bone.children) {
                if (!(child instanceof BBMesh mesh) || child.origin.lengthSquared() != 0
                        || child.rotation.lengthSquared() != 0 || mesh.enableCulling()) return;
                // The authored Zhuk face jumpers and backplate live outside the antenna bone.
                boolean moves = moving || (model.id.getPath().endsWith("/zhuk_me.bbmodel")
                        && (mesh.name.startsWith("face_return_") || mesh.name.equals("drive_backplate")));
                boolean onPedestal = model.id.getPath().endsWith("/n035_irbis.bbmodel")
                        && (mesh.name.equals("yaw_upper_rotor") || mesh.name.startsWith("fork_")
                        || mesh.name.startsWith("pitch_") || mesh.name.startsWith("actuator_")
                        || mesh.name.startsWith("crown_"));
                for (var face : mesh.faces) {
                    if (face.texture != model.getTexture(0)) return;
                    (moves ? array : onPedestal ? yoke : base).add(face);
                }
            }
        }
        if (pivot == null || array.isEmpty()) return;
        fixed = base.toArray(BBFace[]::new);
        carriage = yoke.toArray(BBFace[]::new);
        dish = array.toArray(BBFace[]::new);
        layer = RenderType.entityCutoutNoCull(model.getTexture(0).location);
        counts[0] = vertexCount(fixed);
        counts[1] = vertexCount(carriage);
        counts[2] = vertexCount(dish);
    }

    boolean staticIcon() { return layer != null; }

    void render(PoseStack pose, MultiBufferSource buffers, int light,
                AesaArrayBlockEntity be, Direction facing, float partial) {
        if (layer == null) {
            BBModelRenderer.renderModel(model, pose, buffers, light, 0, 1, 1, 1, 1);
            return;
        }
        RadarMotion state = null;
        if (be != null && RadarMotion.hasMovingParts(be.radarProfile())
                && be.getLevel() != null && VS2ReflectionHelper.isLiveMinecraftLevel(be.getLevel())) {
            state = states.computeIfAbsent(be, ignored -> new RadarMotion());
            state.update(be, facing, partial);
        }
        boolean direct = GPU && !failed && be != null && RenderSystem.isOnRenderThread()
                && buffers == Minecraft.getInstance().renderBuffers().bufferSource()
                && layer.format() == DefaultVertexFormat.NEW_ENTITY && layer.mode() == VertexFormat.Mode.QUADS
                && DefaultVertexFormat.NEW_ENTITY.getVertexSize() == FrozenVertices.STRIDE
                && !ShaderPipelineCompat.packInUse() && !ShaderPipelineCompat.shadowPass();
        part(0, fixed, pose.last(), buffers, light, direct);
        pose.pushPose();
        if (state != null) {
            pose.translate(pivot.x, pivot.y, pivot.z);
            pose.mulPose(Axis.YP.rotationDegrees(state.yaw));
            if (carriage.length > 0) {
                pose.translate(-pivot.x, -pivot.y, -pivot.z);
                part(1, carriage, pose.last(), buffers, light, direct);
                pose.translate(pivot.x, pivot.y, pivot.z);
            }
            if (state.pitch != 0) pose.mulPose(Axis.XP.rotationDegrees(state.pitch));
            if (state.roll != 0) {
                // Center of the circular Irbis plate is at y=8.3 model units.
                float dy = 8.3f / 16 - pivot.y;
                pose.translate(0, dy, 0);
                pose.mulPose(Axis.ZP.rotationDegrees(state.roll));
                pose.translate(0, -dy, 0);
            }
            pose.translate(-pivot.x, -pivot.y, -pivot.z);
        }
        if (state == null && carriage.length > 0) part(1, carriage, pose.last(), buffers, light, direct);
        part(2, dish, pose.last(), buffers, light, direct);
        pose.popPose();
    }

    private static int vertexCount(BBFace[] faces) {
        for (BBFace f : faces) if (f.vertices.length != 4) return 0;
        return faces.length <= 65535 ? faces.length * 4 : 0;
    }

    // Each rigid part retains its own local transform, including yaw-only
    // carriage and rolling dish. Reload drops the owner of all three VBOs.
    private void part(int slot, BBFace[] faces, PoseStack.Pose pose, MultiBufferSource source, int light, boolean direct) {
        if (faces.length == 0) return;
        if (direct && !failed && counts[slot] >= 256) {
            try {
                FrozenBlockGpu gpu = rigid[slot];
                if (gpu == null || !gpu.valid()) {
                    long now = System.nanoTime();
                    if (now >= retryAt && FrozenBlockGpu.available(counts[slot])) {
                        retryAt = now + 40_000_000L;
                        if (scratch == null) scratch = new BufferBuilder(131072);
                        scratch.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.NEW_ENTITY);
                        draw(faces, new PoseStack().last(), scratch, 0);
                        gpu = rigid[slot] = FrozenBlockGpu.uploadStatic(this, scratch.end());
                        com.yourname.radaraddon.RadarAddonMod.LOGGER.debug("[RadarMesh] {} part={} vertices={}", model.id, slot, counts[slot]);
                    }
                }
                if (gpu != null && gpu.draw(pose, source, light, layer)) return;
            } catch (RuntimeException failure) {
                failed = true;
                if (scratch != null && scratch.building()) {
                    var partial = scratch.endOrDiscardIfEmpty();
                    if (partial != null) partial.release();
                }
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("[RadarMesh] falling back to vertex batches", failure);
            }
        }
        draw(faces, pose, source.getBuffer(layer), light);
    }

    private static void draw(BBFace[] faces, PoseStack.Pose pose, VertexConsumer out, int light) {
        Vector4f p = new Vector4f();
        Vector3f n = new Vector3f();
        for (var face : faces) {
            for (var v : face.vertices) {
                p.set(v.x, v.y, v.z, 1).mul(pose.pose());
                n.set(v.nx, v.ny, v.nz).mul(pose.normal());
                out.vertex(p.x, p.y, p.z, 1, 1, 1, 1, v.u, v.v, OverlayTexture.NO_OVERLAY, light, n.x, n.y, n.z);
            }
        }
    }
}
