package com.yourname.radaraddon.client.observer;

import com.yourname.radaraddon.client.observer.replay.ReplayPose;
import com.yourname.radaraddon.client.observer.replay.ReplayVec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** Rotation interpolation avoids the collapsing axes produced by component-wise matrix lerp. */
record ReplayScreenPose(long id, Vector3d position, Matrix3f axes) {
    static ReplayScreenPose interpolate(ReplayPose a, ReplayPose b, float t) {
        if (b == null) b = a;
        Matrix3f left = rotation(a), right = rotation(b);
        Quaternionf q = new Quaternionf().setFromNormalized(left).slerp(new Quaternionf().setFromNormalized(right), t).normalize();
        Matrix3f matrix = new Matrix3f().rotation(q).scale(
                mix(length(a.axisX()),length(b.axisX()),t),mix(length(a.axisY()),length(b.axisY()),t),mix(length(a.axisZ()),length(b.axisZ()),t));
        return new ReplayScreenPose(a.id(),new Vector3d(
                mix(a.position().x(),b.position().x(),t),mix(a.position().y(),b.position().y(),t),mix(a.position().z(),b.position().z(),t)),matrix);
    }
    private static Matrix3f rotation(ReplayPose pose) {
        Vector3f x = vec(pose.axisX());
        if (x.lengthSquared()<1e-10f) x.set(1,0,0); else x.normalize();
        Vector3f y = vec(pose.axisY()); y.sub(new Vector3f(x).mul(x.dot(y)));
        if (y.lengthSquared()<1e-10f) {
            y.set(Math.abs(x.y)<.9?0:1,Math.abs(x.y)<.9?1:0,0);
            y.sub(new Vector3f(x).mul(x.dot(y)));
        }
        y.normalize();
        Vector3f z = new Vector3f(x).cross(y).normalize();
        return new Matrix3f().setColumn(0,x).setColumn(1,y).setColumn(2,z);
    }
    private static Vector3f vec(ReplayVec3 v) { return new Vector3f((float)v.x(),(float)v.y(),(float)v.z()); }
    private static float length(ReplayVec3 v) { return (float)Math.max(.001,Math.hypot(Math.hypot(v.x(),v.y()),v.z())); }
    private static float mix(float a,float b,float t) { return a+(b-a)*t; }
    private static double mix(double a,double b,float t) { return a+(b-a)*t; }
}
