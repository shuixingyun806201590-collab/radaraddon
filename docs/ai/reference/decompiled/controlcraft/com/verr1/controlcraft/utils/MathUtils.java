/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.util.Mth
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.joml.Vector3ic
 *  org.joml.primitives.AABBd
 *  org.joml.primitives.AABBdc
 *  org.joml.primitives.AABBi
 *  org.joml.primitives.AABBic
 */
package com.verr1.controlcraft.utils;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Mth;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3ic;
import org.joml.primitives.AABBd;
import org.joml.primitives.AABBdc;
import org.joml.primitives.AABBi;
import org.joml.primitives.AABBic;

public class MathUtils {
    public static final double EXP_1 = Math.exp(1.0);
    public static final double eps = 1.0E-10;

    public static double volume(AABBic aabBic) {
        return (aabBic.maxX() - aabBic.minX()) * (aabBic.maxY() - aabBic.minY()) * (aabBic.maxZ() - aabBic.minZ());
    }

    public static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static double clamp(double value, double max) {
        max = Math.abs(max);
        return MathUtils.clamp(value, -max, max);
    }

    public static double lerp(double factor, double min, double max) {
        return min + factor * (max - min);
    }

    public static double reverseLerp(double start, double end, double val) {
        if (start == end) {
            return 0.0;
        }
        return (val - start) / (end - start);
    }

    public static double safeDiv(double x, double y) {
        if (Math.abs(y) < 1.0E-10 && Math.abs(x) < 1.0E-10) {
            return 0.0;
        }
        if (Math.abs(y) < 1.0E-10) {
            return x > 0.0 ? 1.0E20 : -1.0E20;
        }
        return x / y;
    }

    public static double safeAsin(double x) {
        if (Math.abs(x) > 1.0) {
            return x > 0.0 ? 1.5707963267948966 : -1.5707963267948966;
        }
        return Math.asin(x);
    }

    public static double safeAcos(double x) {
        if (Math.abs(x) > 1.0) {
            return x > 0.0 ? 0.0 : Math.PI;
        }
        return Math.acos(x);
    }

    public static double clamp1(double x) {
        return Math.atan(x) / Math.PI * 0.5;
    }

    public static Vector3d abs(Vector3dc v) {
        return new Vector3d(Math.abs(v.x()), Math.abs(v.y()), Math.abs(v.z()));
    }

    public static Vector3d clamp(Vector3dc value, double max) {
        double x = MathUtils.clamp(value.x(), max);
        double y = MathUtils.clamp(value.y(), max);
        double z = MathUtils.clamp(value.z(), max);
        return new Vector3d(x, y, z);
    }

    public static double clampHalf(double x, double max) {
        return Math.min(max, Math.max(0.0, x));
    }

    public static double relu(double x) {
        return Math.max(0.0, x);
    }

    public static int max(Integer ... ints) {
        int max = Integer.MIN_VALUE;
        Integer[] integerArray = ints;
        int n = integerArray.length;
        for (int i = 0; i < n; ++i) {
            int i2 = integerArray[i];
            max = Math.max(max, i2);
        }
        return max;
    }

    public static double radErrFix(double err) {
        if (err > Math.PI) {
            return err - Math.PI * 2;
        }
        if (err < -Math.PI) {
            return err + Math.PI * 2;
        }
        return err;
    }

    public static float angleReset(float angle) {
        while (angle > 180.0f) {
            angle -= 360.0f;
        }
        while (angle < -180.0f) {
            angle += 360.0f;
        }
        return angle;
    }

    public static double angleReset(double angle) {
        if ((angle %= 360.0) > 180.0) {
            angle -= 360.0;
        } else if (angle < -180.0) {
            angle += 360.0;
        }
        return angle;
    }

    public static double radianReset(double radian) {
        if ((radian %= Math.PI * 2) > Math.PI) {
            radian -= Math.PI * 2;
        } else if (radian < -Math.PI) {
            radian += Math.PI * 2;
        }
        return radian;
    }

    public static double toControlCraftAngular(double createSpeed) {
        return createSpeed / 60.0 * 2.0 * Math.PI;
    }

    public static double toCreateAngular(double controlcraftSpeed) {
        return controlcraftSpeed * 60.0 / (Math.PI * 2);
    }

    public static double toControlCraftLinear(double createSpeed) {
        return Mth.m_14036_((float)((float)createSpeed / 512.0f), (float)-0.49f, (float)0.49f) * 20.0f;
    }

    public static double toCreateLinear(double controlcraftSpeed) {
        return 512.0f * (float)Mth.m_14008_((double)(controlcraftSpeed / 20.0), (double)-0.49f, (double)0.49f);
    }

    public static AABBd coverOf(List<Vector3dc> points) {
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxZ = Double.NEGATIVE_INFINITY;
        for (Vector3dc point : points) {
            minX = Math.min(minX, point.x());
            minY = Math.min(minY, point.y());
            minZ = Math.min(minZ, point.z());
            maxX = Math.max(maxX, point.x());
            maxY = Math.max(maxY, point.y());
            maxZ = Math.max(maxZ, point.z());
        }
        return new AABBd(minX, minY, minZ, maxX, maxY, maxZ);
    }

    public static AABBi offset(AABBic aabb, Vector3ic offset) {
        return new AABBi(aabb.minX() + offset.x(), aabb.minY() + offset.y(), aabb.minZ() + offset.z(), aabb.maxX() + offset.x(), aabb.maxY() + offset.y(), aabb.maxZ() + offset.z());
    }

    public static double clampDigit(double value, int digits) {
        return (double)Math.round(value * Math.pow(10.0, digits)) / Math.pow(10.0, digits);
    }

    public static AABBd centerWithRadius(Vector3dc center, double r) {
        return new AABBd(center.x() - r, center.y() - r, center.z() - r, center.x() + r, center.y() + r, center.z() + r);
    }

    public static ArrayList<Vector3dc> pointOf(AABBdc aabBdc) {
        return new ArrayList<Vector3d>(List.of(new Vector3d(aabBdc.minX(), aabBdc.minY(), aabBdc.minZ()), new Vector3d(aabBdc.maxX(), aabBdc.minY(), aabBdc.minZ()), new Vector3d(aabBdc.minX(), aabBdc.maxY(), aabBdc.minZ()), new Vector3d(aabBdc.maxX(), aabBdc.maxY(), aabBdc.minZ()), new Vector3d(aabBdc.minX(), aabBdc.minY(), aabBdc.maxZ()), new Vector3d(aabBdc.maxX(), aabBdc.minY(), aabBdc.maxZ()), new Vector3d(aabBdc.minX(), aabBdc.maxY(), aabBdc.maxZ()), new Vector3d(aabBdc.maxX(), aabBdc.maxY(), aabBdc.maxZ())));
    }

    public static Vector3d tangent(Vector3dc v, Vector3dc proj) {
        return v.sub((Vector3dc)proj.normalize(v.dot(proj) / proj.length(), new Vector3d()), new Vector3d());
    }

    public static Vector3d safeNormalize(Vector3dc hvt) {
        double length = hvt.length();
        if (length < 1.0E-9) {
            return new Vector3d(0.0, 0.0, 0.0);
        }
        return new Vector3d(hvt.x() / length, hvt.y() / length, hvt.z() / length);
    }

    public static Vector3d nonNan(Vector3dc v) {
        if (Double.isNaN(v.x()) || Double.isNaN(v.y()) || Double.isNaN(v.z())) {
            return new Vector3d(0.0, 0.0, 0.0);
        }
        return new Vector3d(v);
    }

    public static Quaterniond nonNan(Quaterniondc v) {
        if (Double.isNaN(v.x()) || Double.isNaN(v.y()) || Double.isNaN(v.z()) || Double.isNaN(v.z())) {
            return new Quaterniond(0.0, 0.0, 0.0, 1.0);
        }
        return new Quaterniond(v);
    }

    public static Vector3d safeNormalize(Vector3dc hvt, Vector3dc orElse) {
        double length = hvt.length();
        if (length < 1.0E-9) {
            return new Vector3d(orElse);
        }
        return new Vector3d(hvt.x() / length, hvt.y() / length, hvt.z() / length);
    }
}

