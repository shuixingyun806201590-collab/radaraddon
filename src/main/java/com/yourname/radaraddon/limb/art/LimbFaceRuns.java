package com.yourname.radaraddon.limb.art;

import java.util.List;

/** One plane per box face, including all bevel and tiled quads emitted by LimbHingeMesh.face. */
final class LimbFaceRuns {
    static boolean perspective(org.joml.Matrix4f projection) {
        // JOML indexes column first. m32 holds the near/far depth term.
        return Math.abs(projection.m23()+1f)<1e-5f && Math.abs(projection.m33())<1e-5f;
    }

    final int[] end;
    private final double[] plane;
    private final double safeRadius2;

    LimbFaceRuns(List<LimbHingeQuad> source) {
        end = new int[source.size()];
        plane = new double[source.size()];
        double radius2 = 0;
        for (int i = 0; i < source.size();) {
            var q = source.get(i);
            var n = q.normal;
            plane[i] = n[0]*q.pos[0] + n[1]*q.pos[1] + n[2]*q.pos[2];
            int j = i;
            // The mesh assigns a fresh normal array per face, never per orientation.
            while (j < source.size() && source.get(j).normal == n) {
                double[] v = source.get(j++).pos;
                for (int k=0; k<12; k+=3)
                    radius2 = Math.max(radius2, v[k]*v[k]+v[k+1]*v[k+1]+v[k+2]*v[k+2]);
            }
            end[i] = j;
            i = j;
        }
        safeRadius2 = Math.pow(Math.sqrt(radius2)+0.25, 2);
    }

    // Frobenius norm bounds the maximum stretch, including nonuniform VS transforms.
    boolean visible(org.joml.Matrix4f clip, double[] m) {
        double stretch2=0;
        for(int i=0;i<12;i+=4)
            stretch2+=m[i]*m[i]+m[i+1]*m[i+1]+m[i+2]*m[i+2];
        float radius=(float)Math.sqrt(safeRadius2*stretch2);
        return !Float.isFinite(radius) || clip.testSphere((float)m[12],(float)m[13],(float)m[14],radius);
    }

    boolean outside(double x, double y, double z) {
        double r2 = x*x+y*y+z*z;
        return Double.isFinite(r2) && r2 > safeRadius2;
    }

    boolean behind(int i, double nx, double ny, double nz, double x, double y, double z) {
        return nx*x+ny*y+nz*z < plane[i]-0.002;
    }
}
