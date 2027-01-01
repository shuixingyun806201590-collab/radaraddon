package com.yourname.radaraddon.client;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.Test;
import static org.junit.Assert.*;

public class GiantTrackProjectionTest implements VertexConsumer {
    private final PoseStack.Pose pose = new PoseStack().last();
    private final Matrix4f projection = new Matrix4f().perspective(1.25f, 1.7f, .05f, 512);
    private GiantMesh mesh;
    private int vertices;
    private boolean complete;

    @Test public void zoomScaleAndLongBeltKeepTheNearEndDetailed() {
        var view = new Matrix4f().translation(0,0,-90).scale(1f/16);
        assertTrue(GiantTrackRenderer.distant(view, projection, 48, 128));
        assertFalse(GiantTrackRenderer.distant(view, projection, 48, 560));
        assertFalse(GiantTrackRenderer.distant(view, new Matrix4f().perspective(.4f, 1.7f, .05f, 512), 48, 128));
        assertFalse(GiantTrackRenderer.distant(view.scale(2), projection, 48, 128));
    }

    @Test public void transparentOrShadowPassKeepsEveryCornerAndNormal() throws IOException {
        pose.pose().rotateXYZ(.33f,.92f,-.4f).scale(.0625f,.0625f,.122f);
        pose.pose().normal(pose.normal());
        for (String name : new String[]{"road","idler","sprocket","pad","susp","susp_rod"}) {
            var path = Path.of("src/main/resources/assets/radaraddon/giant_track",name+".json");
            mesh = GiantMesh.parse(JsonParser.parseString(Files.readString(path)).getAsJsonObject());
            GiantBoxMesh boxes = GiantBoxMesh.of(mesh);
            assertNotNull(boxes);
            vertices = 0;
            complete = true;
            mesh.drawPart(pose, this, 490, 68, 183, false);
            assertEquals(4 * mesh.quads, vertices);
            vertices = 0;
            complete = false;
            var view = new Matrix4f().translation(0,0,-16);
            assertFalse(boxes.draw(pose.pose(), pose.normal(), view, new Matrix4f().ortho(-10,10,-10,10,.05f,512), this,490,68,183));
            assertTrue(boxes.draw(pose.pose(), pose.normal(), view.translate(150,0,0), projection, this,490,68,183));
            assertEquals(0, vertices);
            assertTrue(boxes.draw(pose.pose(), pose.normal(), view.translation(0,0,-16), projection, this,490,68,183));
            assertTrue(vertices > 0 && vertices < 4*mesh.quads && vertices % 4 == 0);
        }
    }

    @Override public VertexConsumer vertex(double x,double y,double z) {
        if (complete) {
            int p = vertices * 3;
            Vector3f v = pose.pose().transformPosition(mesh.pos[p],mesh.pos[p+1],mesh.pos[p+2],new Vector3f());
            assertEquals(v.x,x,1e-5); assertEquals(v.y,y,1e-5); assertEquals(v.z,z,1e-5);
        }
        return this;
    }
    @Override public VertexConsumer normal(float x,float y,float z) {
        if (complete) {
            int n = vertices / 4 * 3;
            Vector3f v = pose.normal().transform(mesh.nrm[n],mesh.nrm[n+1],mesh.nrm[n+2],new Vector3f());
            assertEquals(v.x,x,1e-5); assertEquals(v.y,y,1e-5); assertEquals(v.z,z,1e-5);
        }
        return this;
    }
    @Override public VertexConsumer uv(float u, float v) {
        if (complete) {
            assertEquals(mesh.uv[vertices*2],u,0); assertEquals(mesh.uv[vertices*2+1],v,0);
        }
        return this;
    }
    @Override public VertexConsumer color(int r,int g,int b,int a) {
        assertTrue(r==183 && g==183 && b==183 && a==255); return this;
    }
    @Override public VertexConsumer overlayCoords(int u,int v) { assertEquals(68,u | v<<16); return this; }
    @Override public VertexConsumer uv2(int u,int v) { assertEquals(490,u | v<<16); return this; }
    @Override public void endVertex() { vertices++; }
    @Override public void defaultColor(int r,int g,int b,int a) { fail(); }
    @Override public void unsetDefaultColor() { fail(); }
}
