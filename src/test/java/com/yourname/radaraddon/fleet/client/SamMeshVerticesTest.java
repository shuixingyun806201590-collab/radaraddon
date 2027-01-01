package com.yourname.radaraddon.fleet.client;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import com.mojang.math.Axis;
import java.util.List;
import java.util.Random;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.Test;
import static org.junit.Assert.*;

public class SamMeshVerticesTest {
    private static final int LIGHT = 0x00f00060, OVERLAY = 0x00030007;

    private static List<float[]> faces() {
        Random rng = new Random(97);
        float[] flat = new float[32], smooth = new float[32];
        for (int i = 0; i < 32; i++) {
            flat[i] = rng.nextFloat() * 2 - 1;
            smooth[i] = rng.nextFloat() * 2 - 1;
        }
        flat[5] = -0f;
        for (int i = 8; i < 32; i += 8) System.arraycopy(flat, 5, flat, i + 5, 3);
        return List.of(flat, smooth);
    }

    @Test public void directAndWrappedConsumersReceiveIdenticalFlatAndSmoothVertices() {
        var faces = faces();
        var flat = SamMeshVertices.precomputeFlat(faces);
        assertArrayEquals(new boolean[]{true, false}, flat);
        PoseStack stack = new PoseStack();
        for (int i = 0; i < 3; i++) {
            if (i == 1) {
                stack.translate(2234.75, -18.125, -0.063);
                stack.mulPose(Axis.ZP.rotationDegrees(33.1f));
                stack.scale(-1.3f, .63f, 2.7f);
            }
            if (i == 2) stack.last().pose().perspective(1.3f, 1.7f, .05f, 512);
            var a = new Expected(faces, stack.last());
            var b = new Expected(faces, stack.last());
            SamMeshVertices.draw(faces, flat, stack.last(), VertexMultiConsumer.create(a, b), LIGHT, OVERLAY);
            assertEquals(8, a.count);
            assertEquals(8, b.count);
            var direct = new Expected(faces, stack.last());
            SamMeshVertices.draw(faces, stack.last(), direct, LIGHT, OVERLAY);
            assertEquals(8, direct.count);
        }
    }

    @Test public void rigAndAttachmentMatchAxisRotationDegreesBitForBit() {
        var faces = faces();
        var json = JsonParser.parseString("""
                {"name":"head","cell":-1,"p":[0.25,1.5,-0.125],"r":[0,0,0],"children":[],
                 "ready":{"p":[],"r":[],"s":[]},"launch":{"p":[],"r":[],"s":[]}}
                """).getAsJsonObject();
        json.add("q", new Gson().toJsonTree(faces));
        SamNode node = new SamNode(json);
        node.indexSoldier(0);
        Random rng = new Random(193);
        for (int i = 0; i < 128; i++) {
            float[] frame = {.1f, .2f, -.3f, 0, 0, 0, 1.3f, .9f, .8f};
            for (int j = 0; j < 3; j++) if ((i & (1 << j)) != 0) frame[j+3] = rng.nextFloat() * 720 - 360;
            PoseStack stack = new PoseStack(), expected = new PoseStack();
            expected.translate(.25f + frame[0], 1.5f + frame[1], -.125f + frame[2]);
            if (frame[5] != 0) expected.mulPose(Axis.ZP.rotationDegrees(frame[5]));
            if (frame[4] != 0) expected.mulPose(Axis.YP.rotationDegrees(frame[4]));
            if (frame[3] != 0) expected.mulPose(Axis.XP.rotationDegrees(frame[3]));
            expected.scale(frame[6], frame[7], frame[8]);
            expected.translate(-.25f, -1.5f, .125f);
            var sink = new Expected(faces, expected.last());
            node.drawSoldierArray(stack, sink, LIGHT, OVERLAY, 0, frame);
            assertEquals(8, sink.count);
            assertTrue(stack.clear());
            assertTrue(node.attachSoldier(0, frame, stack));
            assertEquals(expected.last().pose(), stack.last().pose());
            assertEquals(expected.last().normal(), stack.last().normal());
        }
    }

    private static final class Expected implements VertexConsumer {
        private final List<float[]> faces;
        private final PoseStack.Pose pose;
        private int count;
        Expected(List<float[]> faces, PoseStack.Pose pose) { this.faces = faces; this.pose = pose; }
        private static void bits(float expected, float actual) {
            assertEquals(Float.floatToRawIntBits(expected), Float.floatToRawIntBits(actual));
        }
        @Override public void vertex(float x, float y, float z, float r, float g, float b, float a, float u,
                                     float v, int overlay, int light, float nx, float ny, float nz) {
            float[] q = faces.get(count / 4);
            int i = count++ % 4 * 8;
            var p = new Vector4f(q[i], q[i+1], q[i+2], 1).mul(pose.pose());
            var n = new Vector3f(q[i+5], q[i+6], q[i+7]).mul(pose.normal());
            bits(p.x, x); bits(p.y, y); bits(p.z, z);
            bits(n.x, nx); bits(n.y, ny); bits(n.z, nz);
            bits(1, r); bits(1, g); bits(1, b); bits(1, a);
            bits(q[i+3], u); bits(q[i+4], v);
            assertEquals(LIGHT, light); assertEquals(OVERLAY, overlay);
        }
        @Override public VertexConsumer vertex(double x, double y, double z) { throw new AssertionError(); }
        @Override public VertexConsumer color(int r,int g,int b,int a) { throw new AssertionError(); }
        @Override public VertexConsumer uv(float u,float v) { throw new AssertionError(); }
        @Override public VertexConsumer overlayCoords(int u,int v) { throw new AssertionError(); }
        @Override public VertexConsumer uv2(int u,int v) { throw new AssertionError(); }
        @Override public VertexConsumer normal(float x,float y,float z) { throw new AssertionError(); }
        @Override public void endVertex() { fail(); }
        @Override public void defaultColor(int r,int g,int b,int a) { fail(); }
        @Override public void unsetDefaultColor() { fail(); }
    }
}
