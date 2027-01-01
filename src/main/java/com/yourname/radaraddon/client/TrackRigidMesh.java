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
    private final Matrix4f view = new Matrix4f();
    private final Vector3f eye = new Vector3f();
    private final Vector3f[] outward;
    private final Vector3f low = new Vector3f(Float.POSITIVE_INFINITY);
    private final Vector3f high = new Vector3f(Float.NEGATIVE_INFINITY);

    TrackRigidMesh(List<GeoCube> cubes, boolean opaque) {
        var centers = new java.util.IdentityHashMap<GeoCube, Vector3f>();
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
            if (opaque && sides == 6) {
                centers.put(cube, pose.pose().transformPosition(new Vector3f(lo).lerp(hi, .5f)));
                boxes.put(cube, new Box(new Matrix4f(pose.pose()).invert(), lo.add(.00001f,.00001f,.00001f),
                        hi.sub(.00001f,.00001f,.00001f)));
            }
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
        outward = new Vector3f[faces.size()];
        int at = 0;
        for (Face f : faces) {
            normals[at/4] = f.normal;
            // Geometric face direction is independent of mirrored UVs and shading normals.
            Vector3f center = centers.get(f.owner);
            if (center != null) {
                Vector3f dir = new Vector3f();
                for (Vector3f v : f.corners) dir.add(v);
                dir.mul(.25f).sub(center);
                float side = dir.dot(f.normal);
                if (Math.abs(side) > .00001f)
                    outward[at/4] = new Vector3f(f.normal).mul(Math.signum(side));
            }
            for (int j = 0; j < 4; j++, at++) {
                index[at] = ids.computeIfAbsent(f.corners[j], key -> ids.size());
                uv[2*at] = f.quad.vertices()[j].texU();
                uv[2*at+1] = f.quad.vertices()[j].texV();
            }
        }
        local = new Vector3f[ids.size()];
        transformed = new Vector3f[ids.size()];
        ids.forEach((v,i) -> { low.min(v); high.max(v); local[i] = v; transformed[i] = new Vector3f(); });
    }

    // Require the whole bone in front of the near plane. Clipping can expose an interior.
    private boolean findEye(Matrix4f model, Matrix4f modelView, Matrix4f projection) {
        if (modelView == null || projection == null || projection.m23() != -1f || projection.m33() != 0f
                || projection.m03() != 0 || projection.m13() != 0 || projection.m02() != 0 || projection.m12() != 0
                || projection.m30() != 0 || projection.m31() != 0) return false;
        float near = projection.m32() / (projection.m22() - 1f);
        view.set(modelView).mul(model);
        float closest = view.m32() + view.m02() * (view.m02() > 0 ? high.x : low.x)
                + view.m12() * (view.m12() > 0 ? high.y : low.y)
                + view.m22() * (view.m22() > 0 ? high.z : low.z);
        if (!(near > 0 && closest < -near - .02f && Math.abs(view.determinant3x3()) > 1e-8f)) return false;
        view.invertAffine().getTranslation(eye);
        return eye.isFinite();
    }

    void draw(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, float r, float g, float b, float a,
              Matrix4f modelView, Matrix4f projection) {
        emit(pose,out,light,overlay,r,g,b,a,modelView,projection,null,0,false);
    }

    // At most 96 weak owners per mesh. Model reload or world unload drops the mesh.
    private final java.util.WeakHashMap<Object,TrackRigidLeaf> leaves=new java.util.WeakHashMap<>();

    void drawCached(Object owner,PoseStack.Pose pose,VertexConsumer out,int light,int overlay,
                    float r,float g,float b,float a,Matrix4f mv,Matrix4f projection) {
        TrackRigidLeaf leaf=leaves.get(owner);
        if (leaf==null) {
            if (leaves.size()>=96 || faces()>256) {draw(pose,out,light,overlay,r,g,b,a,mv,projection);return;}
            leaves.put(owner,leaf=new TrackRigidLeaf());
        }
        if (!leaf.stable(pose.pose(),pose.normal(),mv,projection)) {
            draw(pose,out,light,overlay,r,g,b,a,mv,projection);
        } else if (leaf.visible<0) {
            if (leaf.data==null) leaf.data=new float[faces()*16];
            leaf.visible=emit(pose,out,light,overlay,r,g,b,a,mv,projection,leaf.data,0,true);
        } else {
            int at=0;
            while(at<leaf.visible) {
                int uvAt=(int)leaf.data[at++];
                float nx=leaf.data[at++],ny=leaf.data[at++],nz=leaf.data[at++];
                for(int v=0;v<4;v++,uvAt+=2) {
                    out.vertex(leaf.data[at++],leaf.data[at++],leaf.data[at++],r,g,b,a,uv[uvAt],uv[uvAt+1],overlay,light,nx,ny,nz);
                }
            }
        }
    }

    int faces() { return normals.length; }

    int capture(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, float r,float g,float b,float a,
                Matrix4f modelView, Matrix4f projection,float[] data,int at) {
        return emit(pose,out,light,overlay,r,g,b,a,modelView,projection,data,at,false);
    }

    private int emit(PoseStack.Pose pose,VertexConsumer out,int light,int overlay,float r,float g,float b,float a,
                     Matrix4f modelView,Matrix4f projection,float[] data,int at,boolean indexed) {
        int mask=0;
        Matrix4f matrix = pose.pose();
        Matrix3f rotation = pose.normal();
        boolean cull = a == 1f && findEye(matrix, modelView, projection);
        for (int i = 0; i < local.length; i++) matrix.transformPosition(local[i], transformed[i]);
        for (int i = 0; i < normals.length; i++) {
            if (cull && outward[i] != null) {
                Vector3f n = outward[i], p = local[index[i*4]];
                if (n.x*(eye.x-p.x) + n.y*(eye.y-p.y) + n.z*(eye.z-p.z) < -.001f) continue;
            }
            rotation.transform(normals[i], normal);
            int first=i*4;
            if (data==null) {
                // Moving parts and shader passes only stream the current transform.
                for(int k=first;k<first+4;k++) {
                    Vector3f p=transformed[index[k]];
                    out.vertex(p.x,p.y,p.z,r,g,b,a,uv[k*2],uv[k*2+1],overlay,light,normal.x,normal.y,normal.z);
                }
                continue;
            }
            if(indexed) data[at++]=i*8;
            else mask |= 1 << i;
            data[at++]=normal.x; data[at++]=normal.y; data[at++]=normal.z;
            for (int k=first;k<first+4;k++) {
                Vector3f p = transformed[index[k]];
                data[at++]=p.x; data[at++]=p.y; data[at++]=p.z;
                out.vertex(p.x,p.y,p.z,r,g,b,a,uv[k*2],uv[k*2+1],overlay,light,normal.x,normal.y,normal.z);
            }
        }
        return indexed ? at : mask;
    }

    void replay(VertexConsumer out,int light,int overlay,float r,float g,float b,float a,
                float[] data,int at,int mask) {
        while(mask!=0) {
            int i=Integer.numberOfTrailingZeros(mask);
            mask &= mask-1;
            float nx=data[at++],ny=data[at++],nz=data[at++];
            for(int k=i*8;k<i*8+8;k+=2) {
                out.vertex(data[at++],data[at++],data[at++],r,g,b,a,uv[k],uv[k+1],overlay,light,nx,ny,nz);
            }
        }
    }
}

/** One rigid part, no world or consumer references. Negative counts skip sampling while moving. */
final class TrackRigidLeaf {
    private static final int STABLE_DRAWS=4, SKIP_DRAWS=4;
    private final Matrix4f pose=new Matrix4f(), view=new Matrix4f(), projection=new Matrix4f();
    private final Matrix3f normal=new Matrix3f();
    private int observations;
    float[] data;
    int visible;

    boolean stable(Matrix4f model, Matrix3f rotation, Matrix4f mv, Matrix4f proj) {
        if (observations<0) {
            observations++;
            return false;
        }
        if (observations>0) {
            if (pose.equals(model) && normal.equals(rotation) && view.equals(mv) && projection.equals(proj)) {
                if (observations<STABLE_DRAWS) observations++;
                return observations==STABLE_DRAWS;
            }
            // Two changes before settling. Skip both snapshots and replay until the next probe.
            if (observations<STABLE_DRAWS) {
                observations=-SKIP_DRAWS;
                return false;
            }
        }
        observations=1;
        pose.set(model); normal.set(rotation);
        view.set(mv); projection.set(proj);
        visible=-1;
        return false;
    }
}
