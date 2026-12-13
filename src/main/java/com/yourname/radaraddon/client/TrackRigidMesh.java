package com.yourname.radaraddon.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.util.RenderUtils;

/** One rigid bone. Keep the caller's vertex consumer, face order, UV seams and per-instance lighting. */
final class TrackRigidMesh {
    private record Box(Matrix4f inverse, Vector3f min, Vector3f max) {
        boolean covers(Vector3f[] corners) {
            for (Vector3f p : corners) {
                float x = inverse.m00()*p.x + inverse.m10()*p.y + inverse.m20()*p.z + inverse.m30();
                float y = inverse.m01()*p.x + inverse.m11()*p.y + inverse.m21()*p.z + inverse.m31();
                float z = inverse.m02()*p.x + inverse.m12()*p.y + inverse.m22()*p.z + inverse.m32();
                if (!(x > min.x && x < max.x && y > min.y && y < max.y && z > min.z && z < max.z)) return false;
            }
            return true;
        }
    }
    private record Face(GeoCube owner, GeoQuad quad, Vector3f normal, Vector3f[] corners) {}
    private final Vector3f[] local, transformed, normals;
    private final int[] index;
    private final float[] uv;
    private final Vector3f normal = new Vector3f();

    TrackRigidMesh(List<GeoCube> cubes, boolean opaque) {
        var faces = new ArrayList<Face>();
        var boxes = new java.util.IdentityHashMap<GeoCube, Box>();
        for (GeoCube cube : cubes) {
            PoseStack stack = new PoseStack();
            RenderUtils.translateToPivotPoint(stack, cube);
            RenderUtils.rotateMatrixAroundCube(stack, cube);
            RenderUtils.translateAwayFromPivotPoint(stack, cube);
            var pose = stack.last();
            Vector3f lo = new Vector3f(Float.POSITIVE_INFINITY), hi = new Vector3f(Float.NEGATIVE_INFINITY);
            int sides = 0;
            for (GeoQuad q : cube.quads()) {
                if (q == null) continue;
                Vector3f[] points = new Vector3f[4];
                for (int j = 0; j < 4; j++) {
                    Vector3f p = q.vertices()[j].position();
                    lo.min(p); hi.max(p);
                    points[j] = pose.pose().transformPosition(p, new Vector3f());
                }
                Vector3f n = pose.normal().transform(q.normal(), new Vector3f());
                faces.add(new Face(cube, q, n, points));
                sides++;
            }
            // Only a fully enclosed quad can be discarded. Coplanar or touching faces survive.
            if (opaque && sides == 6)
                boxes.put(cube, new Box(new Matrix4f(pose.pose()).invert(), lo.add(.00001f,.00001f,.00001f),
                        hi.sub(.00001f,.00001f,.00001f)));
        }
        if (!boxes.isEmpty()) faces.removeIf(f -> {
            for (var entry : boxes.entrySet())
                if (entry.getKey() != f.owner && entry.getValue().covers(f.corners)) return true;
            return false;
        });
        var ids = new HashMap<Vector3f,Integer>();
        index = new int[faces.size()*4];
        uv = new float[index.length*2];
        normals = new Vector3f[faces.size()];
        int at = 0;
        for (Face f : faces) {
            normals[at/4] = f.normal;
            for (int j = 0; j < 4; j++, at++) {
                index[at] = ids.computeIfAbsent(f.corners[j], key -> ids.size());
                uv[2*at] = f.quad.vertices()[j].texU();
                uv[2*at+1] = f.quad.vertices()[j].texV();
            }
        }
        local = new Vector3f[ids.size()];
        transformed = new Vector3f[ids.size()];
        ids.forEach((v,i) -> { local[i] = v; transformed[i] = new Vector3f(); });
    }

    void draw(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, float r, float g, float b, float a) {
        Matrix4f matrix = pose.pose();
        Matrix3f rotation = pose.normal();
        for (int i = 0; i < local.length; i++) matrix.transformPosition(local[i], transformed[i]);
        for (int i = 0; i < normals.length; i++) {
            rotation.transform(normals[i], normal);
            for (int k = i*4; k < i*4+4; k++) {
                Vector3f p = transformed[index[k]];
                out.vertex(p.x,p.y,p.z,r,g,b,a,uv[k*2],uv[k*2+1],overlay,light,normal.x,normal.y,normal.z);
            }
        }
    }
}
