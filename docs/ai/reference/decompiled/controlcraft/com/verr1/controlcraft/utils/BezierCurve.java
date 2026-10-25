/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.utils;

import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class BezierCurve {
    public static List<Vector3d> calculateCubicBezier(Vector3dc p0, Vector3dc p1, Vector3dc p2, Vector3dc p3, int segments) {
        ArrayList<Vector3d> points = new ArrayList<Vector3d>();
        for (int i = 0; i <= segments; ++i) {
            float t = (float)i / (float)segments;
            points.add(BezierCurve.calculatePoint(p0, p1, p2, p3, t));
        }
        return points;
    }

    private static Vector3d calculatePoint(Vector3dc p0, Vector3dc p1, Vector3dc p2, Vector3dc p3, float t) {
        double u = 1.0f - t;
        double tt = t * t;
        double uu = u * u;
        double uuu = uu * u;
        double ttt = tt * (double)t;
        double x = uuu * p0.x() + 3.0 * uu * (double)t * p1.x() + 3.0 * u * tt * p2.x() + ttt * p3.x();
        double y = uuu * p0.y() + 3.0 * uu * (double)t * p1.y() + 3.0 * u * tt * p2.y() + ttt * p3.y();
        double z = uuu * p0.z() + 3.0 * uu * (double)t * p1.z() + 3.0 * u * tt * p2.z() + ttt * p3.z();
        return new Vector3d(x, y, z);
    }
}

