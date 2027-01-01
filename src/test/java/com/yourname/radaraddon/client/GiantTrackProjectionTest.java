package com.yourname.radaraddon.client;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yourname.radaraddon.vehicle.wheel.GiantKind;
import com.yourname.radaraddon.vehicle.wheel.GiantLayout;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.junit.Test;
import static org.junit.Assert.*;

public class GiantTrackProjectionTest implements VertexConsumer {
    private final PoseStack.Pose pose = new PoseStack().last();
    private final Matrix4f projection = new Matrix4f().perspective(1.25f, 1.7f, .05f, 512);
    private GiantMesh mesh;
    private int vertices;
    private boolean complete;
    private int shade = 183;

    @Test public void localEyeMatchesTheFullAffineInverseBitForBit() {
        var actual = new Vector3f();
        for (int i = 0; i < 2048; i++) {
            var view = new Matrix4f().translation(7 - i*.05f, 3*i, -i-1)
                    .rotateYXZ(.1f*i, -.43f*i, .03f*i).scale(.0625f, .015f, .0625f + .097f*(i%3));
            GiantBoxMesh.localEye(view, view.determinant3x3(), actual);
            assertEquals(view.invertAffine().getTranslation(new Vector3f()), actual);
        }
    }

    @Test public void shipBoundsEncloseAllCornersAndMissingTransformCannotCull() {
        var cache = new GiantLoopCache();
        var min = new Vector3d();
        var max = new Vector3d();
        var camera = new Frustum(new Matrix4f(), projection);
        camera.prepare(0, 0, 0);
        for (Direction d : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
            var layout = new GiantLayout(d, 12345678, -9876543, 64,
                    new GiantKind[]{GiantKind.IDLER, GiantKind.SPROCKET},
                    new int[]{0, 35}, new int[]{0, 1}, new BlockPos[]{BlockPos.ZERO, BlockPos.ZERO});
            AABB box = cache.bounds(layout);
            assertSame(box, cache.bounds(layout));
            assertEquals(38 * 16, cache.lengthPx);
            assertEquals(4 * 16, cache.heightPx);
            assertNull(GiantTrackRenderer.shipBounds(box, null, min, max));
            assertNull(GiantTrackRenderer.shipBounds(box, new Matrix4d().scale(0), min, max));
            assertNull(GiantTrackRenderer.shipBounds(box, new Matrix4d().translation(Double.NaN,0,0), min, max));
            var origin = box.getCenter();
            var ship = new Matrix4d().translation(0,0,-45).rotateXYZ(.75,-.86,.123).scale(1.2,.8,1.4)
                    .translate(-origin.x, -origin.y, -origin.z);
            AABB world = GiantTrackRenderer.shipBounds(box, ship, min, max);
            assertTrue(camera.isVisible(world));
            for (int i=0; i<8; i++) {
                var corner = ship.transformPosition((i&1)==0 ? box.minX : box.maxX,
                        (i&2)==0 ? box.minY : box.maxY, (i&4)==0 ? box.minZ : box.maxZ, new Vector3d());
                assertTrue(world.inflate(1e-6).contains(corner.x,corner.y,corner.z));
            }
            assertFalse(camera.isVisible(GiantTrackRenderer.shipBounds(box, ship.translateLocal(0,0,100), min, max)));
        }
    }

    @Test public void openQuadAndSeparatedWheelBankKeepExactTransformsAndAllGrayLevels() {
        mesh = GiantMesh.parse(JsonParser.parseString("""
                {"quads":[
                    2.123,17.2,-3.34,.25,.1,  4.45,17.2,-3.34,.6,.1,
                    4.45,17.2,-8.6,.6,.35,    2.123,17.2,-8.6,.25,.35,  .21,.85,-.3
                ]}
                """).getAsJsonObject());
        assertNull(GiantBoxMesh.of(mesh));
        complete = true;
        for (int i=0; i<256; i++) {
            pose.pose().translation(0, .084f, -1.3f).rotateXYZ(.1f*i, -.43f*i, .03f*i).scale(.0625f,.092f,.07f);
            pose.pose().normal(pose.normal());
            shade = i;
            vertices = 0;
            mesh.drawBank(pose, this,490,68, i, 1);
            assertEquals(0, vertices);
            mesh.drawBank(pose, this,490,68, i, (i&1) == 0 ? -1 : 2);
            assertEquals(4, vertices);
        }
    }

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
            assertEquals(v, new Vector3f((float)x, (float)y, (float)z));
        }
        return this;
    }
    @Override public VertexConsumer normal(float x,float y,float z) {
        if (complete) {
            int n = vertices / 4 * 3;
            Vector3f v = pose.normal().transform(mesh.nrm[n],mesh.nrm[n+1],mesh.nrm[n+2],new Vector3f());
            assertEquals(v, new Vector3f(x,y,z));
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
        assertTrue(r==shade && g==shade && b==shade && a==255); return this;
    }
    @Override public VertexConsumer overlayCoords(int u,int v) { assertEquals(68,u | v<<16); return this; }
    @Override public VertexConsumer uv2(int u,int v) { assertEquals(490,u | v<<16); return this; }
    @Override public void endVertex() { vertices++; }
    @Override public void defaultColor(int r,int g,int b,int a) { fail(); }
    @Override public void unsetDefaultColor() { fail(); }
}
