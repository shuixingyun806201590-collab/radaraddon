package com.yourname.radaraddon.campaign.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * One pivot of a vehicle mesh (tools/ai/import_gltf_vehicle.py). Vertices are model space (blocks, front +Z, up +Y);
 * the node only rotates about its pivot p (rigged art also moves: VehiclePose(names, moves)). Triangles are emitted as quads with the last vertex repeated.
 * Top-level class: drawn every frame by the block-entity renderer.
 */
public final class VehicleNode {
    /** int16 xyz / 1024, uint16 uv / 65535, int8 normal / 127, 13 bytes per vertex. */
    private static final int STRIDE = 13;
    private static final float POS = 1f / 1024f, UV = 1f / 65535f, NORMAL = 1f / 127f;

    final String name;
    private final float px, py, pz;
    /** x y z u v nx ny nz per vertex, three vertices per triangle. */
    private final float[] verts;
    private final List<VehicleNode> children = new ArrayList<>();

    VehicleNode(JsonObject j) {
        name = j.get("name").getAsString();
        JsonArray p = j.getAsJsonArray("p");
        px = p.get(0).getAsFloat();
        py = p.get(1).getAsFloat();
        pz = p.get(2).getAsFloat();
        ByteBuffer b = ByteBuffer.wrap(Base64.getDecoder().decode(j.get("t").getAsString())).order(ByteOrder.LITTLE_ENDIAN);
        int n = b.remaining() / STRIDE;
        verts = new float[n * 8];
        for (int i = 0; i < n; i++) {
            int o = i * 8;
            verts[o] = b.getShort() * POS;
            verts[o + 1] = b.getShort() * POS;
            verts[o + 2] = b.getShort() * POS;
            verts[o + 3] = (b.getShort() & 0xFFFF) * UV;
            verts[o + 4] = (b.getShort() & 0xFFFF) * UV;
            verts[o + 5] = b.get() * NORMAL;
            verts[o + 6] = b.get() * NORMAL;
            verts[o + 7] = b.get() * NORMAL;
        }
        for (JsonElement c : j.getAsJsonArray("children")) children.add(new VehicleNode(c.getAsJsonObject()));
    }

    void draw(PoseStack p, VertexConsumer out, int light, int overlay, VehiclePose pose) {
        if (pose.hidden(name)) return;
        if (out instanceof GroundPaint ground) ground.part(name, px, pz);
        float yaw = pose.yaw(name), pitch = pose.pitch(name), recoil = pose.recoil(name);
        int rig = pose.move(name);
        boolean moved = yaw != 0 || pitch != 0 || recoil != 0 || rig >= 0;
        if (moved) {
            p.pushPose();
            if (rig >= 0) p.translate(pose.moves[4 * rig], pose.moves[4 * rig + 1], pose.moves[4 * rig + 2]);
            p.translate(px, py, pz);
            if (rig >= 0 && pose.moves[4 * rig + 3] != 0) p.mulPose(Axis.ZP.rotationDegrees(pose.moves[4 * rig + 3]));
            if (yaw != 0) p.mulPose(Axis.YP.rotationDegrees(yaw));
            if (pitch != 0) p.mulPose(Axis.XP.rotationDegrees(-pitch));
            if (recoil != 0) p.translate(0, 0, -recoil); // along the bore (model front is +Z)
            p.translate(-px, -py, -pz);
        }
        var last = p.last();
        for (int t = 0; t < verts.length; t += 24) {
            for (int k = 0; k < 4; k++) {
                int o = t + Math.min(k, 2) * 8;
                out.vertex(last.pose(), verts[o], verts[o + 1], verts[o + 2]).color(1f, 1f, 1f, 1f).uv(verts[o + 3], verts[o + 4])
                        .overlayCoords(overlay).uv2(light).normal(last.normal(), verts[o + 5], verts[o + 6], verts[o + 7]).endVertex();
            }
        }
        for (VehicleNode c : children) c.draw(p, out, light, overlay, pose);
        if (moved) p.popPose();
    }
}
