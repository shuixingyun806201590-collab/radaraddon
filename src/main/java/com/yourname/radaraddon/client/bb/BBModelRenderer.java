package com.yourname.radaraddon.client.bb;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

public final class BBModelRenderer {

    private BBModelRenderer() {}

    public static void renderModel(
            BBModel model,
            PoseStack matrixStack,
            MultiBufferSource vertexConsumerProvider,
            int light,
            float time,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        model.root.forEach(object -> renderObject(
                model, object, matrixStack, vertexConsumerProvider, light, time, red, green, blue, alpha));
    }

    public static void renderObject(
            BBModel model,
            BBObject object,
            PoseStack matrixStack,
            MultiBufferSource vertexConsumerProvider,
            int light,
            float time,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        matrixStack.pushPose();
        matrixStack.translate(object.origin.x(), object.origin.y(), object.origin.z());
        if (!model.animations.isEmpty()) {
            BBAnimation animation = model.animations.get(0);
            if (animation.hasAnimator(object.uuid)) {
                Vector3f position = animation.sample(object.uuid, BBAnimator.Channel.POSITION, time);
                position.mul(0.0625F);
                matrixStack.translate(position.x(), position.y(), position.z());
                Vector3f rotation = animation.sample(object.uuid, BBAnimator.Channel.ROTATION, time);
                rotation.mul(0.017453294F);
                matrixStack.mulPose(Utils.fromXYZ(rotation));
                Vector3f scale = animation.sample(object.uuid, BBAnimator.Channel.SCALE, time);
                matrixStack.scale(scale.x(), scale.y(), scale.z());
            }
        }

        matrixStack.mulPose(Utils.fromXYZ(object.rotation));
        if (object instanceof BBBone) {
            matrixStack.translate(-object.origin.x(), -object.origin.y(), -object.origin.z());
        }

        renderObjectInner(model, object, matrixStack, vertexConsumerProvider, light, time, red, green, blue, alpha);
        matrixStack.popPose();
    }

    public static void renderObjectInner(
            BBModel model,
            BBObject object,
            PoseStack matrixStack,
            MultiBufferSource vertexConsumerProvider,
            int light,
            float time,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        if (object instanceof BBFaceContainer cube) {
            renderFaces(cube, matrixStack, vertexConsumerProvider, light, red, green, blue, alpha);
        } else if (object instanceof BBBone bone) {
            boolean shouldRender = bone.visibility;
            if (bone.name.equals("lod0")) {
                shouldRender = true;
            } else if (bone.name.equals("lod1")) {
                shouldRender = false;
            }

            if (shouldRender) {
                bone.children.forEach(child -> renderObject(
                        model, child, matrixStack, vertexConsumerProvider, light, time, red, green, blue, alpha));
            }
        }
    }

    public static void renderFaces(
            BBFaceContainer cube,
            PoseStack matrixStack,
            MultiBufferSource source,
            int light,
            float red,
            float green,
            float blue,
            float alpha
    ) {
        Pose last = matrixStack.last();
        Matrix4f positionMatrix = last.pose();
        Matrix3f normalMatrix = last.normal();
        // Match VertexConsumer's matrix overloads without allocating transform
        // scratch for every vertex. Keep the complete consumer path for shader wrappers.
        Vector4f position = new Vector4f();
        Vector3f normal = new Vector3f();

        for (BBFace face : cube.getFaces()) {
            if (face.texture == null) {
                continue;
            }
            RenderType renderType = cube.enableCulling()
                    ? RenderType.entityCutout(face.texture.location)
                    : RenderType.entityCutoutNoCull(face.texture.location);
            VertexConsumer vertexConsumer = source.getBuffer(renderType);

            for (int i = 0; i < 4; i++) {
                BBFace.BBVertex v = face.vertices[i];
                position.set(v.x, v.y, v.z, 1.0F).mul(positionMatrix);
                normal.set(v.nx, v.ny, v.nz).mul(normalMatrix);
                vertexConsumer.vertex(position.x(), position.y(), position.z(), red, green, blue, alpha,
                        v.u, v.v, OverlayTexture.NO_OVERLAY, light, normal.x(), normal.y(), normal.z());
            }
        }
    }
}
