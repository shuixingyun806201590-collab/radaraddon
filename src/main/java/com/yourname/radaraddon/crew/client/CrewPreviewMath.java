package com.yourname.radaraddon.crew.client;

import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** Only screen-space drawing. Keep shipyard/world coordinates in doubles until the common offset is gone. */
final class CrewPreviewMath {
    private CrewPreviewMath() {}

    static Matrix4d basis(Vector3d o, Vector3d x, Vector3d y, Vector3d z) {
        if (o==null || x==null || y==null || z==null) return null;
        Matrix4d m=new Matrix4d(
            x.x-o.x,x.y-o.y,x.z-o.z,0, y.x-o.x,y.y-o.y,y.z-o.z,0,
            z.x-o.x,z.y-o.y,z.z-o.z,0, o.x,o.y,o.z,1);
        return m.isFinite() && Math.abs(m.determinant3x3())>1e-12 ? m : null;
    }

    static Matrix4f relative(Matrix4d inverse, Matrix4d child) {
        if (inverse==null || child==null) return null;
        Matrix4d m=new Matrix4d(inverse).mul(child);
        if (!m.isFinite() || Math.abs(m.determinant3x3())<1e-12) return null;
        Matrix4f f=new Matrix4f(m);
        return f.isFinite() ? f : null;
    }

    static Matrix4f camera(float x,float y,int w,int h,float yaw,float pitch,float zoom,Vector3f center,float span) {
        float scale=Math.min(w,h)/Math.max(8,span*1.15f)*Math.max(.35f,zoom);
        return new Matrix4f().translation(x+w*.5f,y+h*.52f,200)
                .scale(scale,-scale,scale).rotateX((float)Math.toRadians(pitch))
                .rotateY((float)Math.toRadians(yaw)).translate(-center.x,-center.y,-center.z);
    }

    static int stride(int nx,int ny,int nz,int budget) {
        if (budget<1 || nx<1 || ny<1 || nz<1) return 0;
        int low=1, high=Math.max(nx,Math.max(ny,nz));
        while (low<high) {
            int mid=low+(high-low)/2;
            double count=(double)(1+(nx-1)/mid)*(1+(ny-1)/mid)*(1+(nz-1)/mid);
            if (count>budget) low=mid+1;
            else high=mid;
        }
        return low;
    }
}
