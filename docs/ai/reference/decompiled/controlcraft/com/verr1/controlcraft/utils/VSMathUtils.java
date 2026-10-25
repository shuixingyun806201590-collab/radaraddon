/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  javax.annotation.Nullable
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Direction$Axis
 *  net.minecraft.core.Direction$AxisDirection
 *  net.minecraft.world.level.Level
 *  org.joml.AxisAngle4d
 *  org.joml.Matrix3d
 *  org.joml.Matrix3dc
 *  org.joml.Matrix4dc
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.Ship
 */
package com.verr1.controlcraft.utils;

import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import org.joml.AxisAngle4d;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Matrix4dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;

public class VSMathUtils {
    static List<List<Integer>> table = List.of(List.of(Integer.valueOf(1), Integer.valueOf(3), Integer.valueOf(2), Integer.valueOf(0), Integer.valueOf(1), Integer.valueOf(1)), List.of(Integer.valueOf(1), Integer.valueOf(3), Integer.valueOf(2), Integer.valueOf(0), Integer.valueOf(1), Integer.valueOf(1)), List.of(Integer.valueOf(0), Integer.valueOf(2), Integer.valueOf(1), Integer.valueOf(3), Integer.valueOf(0), Integer.valueOf(0)), List.of(Integer.valueOf(0), Integer.valueOf(2), Integer.valueOf(1), Integer.valueOf(3), Integer.valueOf(0), Integer.valueOf(0)), List.of(Integer.valueOf(3), Integer.valueOf(1), Integer.valueOf(0), Integer.valueOf(2), Integer.valueOf(3), Integer.valueOf(3)), List.of(Integer.valueOf(1), Integer.valueOf(3), Integer.valueOf(2), Integer.valueOf(0), Integer.valueOf(1), Integer.valueOf(1)));
    static List<Double> fixes = List.of(Double.valueOf(0.0), Double.valueOf(1.5707963267948966), Double.valueOf(Math.PI), Double.valueOf(-1.5707963267948966));

    public static Quaterniond getQuaternionOfPlacement(Direction facing) {
        return switch (facing) {
            case Direction.DOWN -> new Quaterniond(new AxisAngle4d(Math.PI, (Vector3dc)new Vector3d(1.0, 0.0, 0.0)));
            case Direction.NORTH -> new Quaterniond(new AxisAngle4d(Math.PI, (Vector3dc)new Vector3d(0.0, 1.0, 0.0))).mul((Quaterniondc)new Quaterniond(new AxisAngle4d(1.5707963267948966, (Vector3dc)new Vector3d(1.0, 0.0, 0.0)))).normalize();
            case Direction.EAST -> new Quaterniond(new AxisAngle4d(1.5707963267948966, (Vector3dc)new Vector3d(0.0, 1.0, 0.0))).mul((Quaterniondc)new Quaterniond(new AxisAngle4d(1.5707963267948966, (Vector3dc)new Vector3d(1.0, 0.0, 0.0)))).normalize();
            case Direction.SOUTH -> new Quaterniond(new AxisAngle4d(1.5707963267948966, (Vector3dc)new Vector3d(1.0, 0.0, 0.0))).normalize();
            case Direction.WEST -> new Quaterniond(new AxisAngle4d(4.71238898038469, (Vector3dc)new Vector3d(0.0, 1.0, 0.0))).mul((Quaterniondc)new Quaterniond(new AxisAngle4d(1.5707963267948966, (Vector3dc)new Vector3d(1.0, 0.0, 0.0)))).normalize();
            default -> new Quaterniond();
        };
    }

    public static Quaterniond getQuaternionToEast(Direction facing) {
        return switch (facing) {
            default -> throw new IncompatibleClassChangeError();
            case Direction.DOWN -> new Quaterniond(new AxisAngle4d(1.5707963267948966, (Vector3dc)new Vector3d(0.0, 0.0, 1.0)));
            case Direction.NORTH -> new Quaterniond(new AxisAngle4d(-1.5707963267948966, (Vector3dc)new Vector3d(0.0, 1.0, 0.0)));
            case Direction.EAST -> new Quaterniond();
            case Direction.SOUTH -> new Quaterniond(new AxisAngle4d(1.5707963267948966, (Vector3dc)new Vector3d(0.0, 1.0, 0.0)));
            case Direction.WEST -> new Quaterniond(new AxisAngle4d(Math.PI, (Vector3dc)new Vector3d(0.0, 1.0, 0.0)));
            case Direction.UP -> new Quaterniond(new AxisAngle4d(-1.5707963267948966, (Vector3dc)new Vector3d(0.0, 0.0, 1.0)));
        };
    }

    public static Quaterniond getQuaternionToEast_(Direction facing) {
        return new Quaterniond((Quaterniondc)VSMathUtils.getQuaternionOfPlacement(facing)).mul((Quaterniondc)new Quaterniond(new AxisAngle4d(Math.toRadians(90.0), 0.0, 0.0, 1.0))).normalize();
    }

    public static Quaterniond getQuaternionOfPlacement(Direction aDir, Direction bDir) {
        return VSMathUtils.m2q((Matrix3dc)VSMathUtils.getRotationMatrixOfPlacement(aDir, bDir));
    }

    public static Matrix3d getRotationMatrixOfPlacement(Direction aDir, Direction bDir) {
        Vector3d xDirJOML = ValkyrienSkies.set(new Vector3d(), aDir.m_122436_());
        Vector3d yDirJOML = ValkyrienSkies.set(new Vector3d(), bDir.m_122436_());
        Vector3d zDirJOML = new Vector3d((Vector3dc)xDirJOML).cross((Vector3dc)yDirJOML);
        return new Matrix3d().setRow(0, (Vector3dc)xDirJOML).setRow(1, (Vector3dc)yDirJOML).setRow(2, (Vector3dc)zDirJOML).transpose();
    }

    public static Vector3d ColumnFunction(double xq, double yq, Vector3d x2y) {
        double r3 = Math.pow(x2y.length(), 3.0);
        return new Vector3d((Vector3dc)x2y).mul(-1.0 * xq * yq / r3);
    }

    public static Vector3d BiotSavartFunction(Vector3d xi, Vector3d yi, Vector3d x2y) {
        double r3 = Math.pow(x2y.length(), 3.0);
        return new Vector3d((Vector3dc)yi).cross((Vector3dc)new Vector3d((Vector3dc)xi).cross((Vector3dc)x2y)).mul(-1.0 / r3);
    }

    public static double get_dyc2xc(@Nullable Ship ship_x, @Nullable Ship ship_y, Vector3dc w_x, Vector3dc w_y, Direction d_x, Direction d_y) {
        Matrix3d m_wc2xc = VSMathUtils.get_wc2sc(ship_x);
        return VSMathUtils.get_dyc2xc((Matrix3dc)m_wc2xc, w_x, w_y, d_x, d_y);
    }

    public static double get_dyc2xc(@Nullable Matrix3dc m_wc2xc, Vector3dc w_x, Vector3dc w_y, Direction d_x, Direction d_y) {
        Vector3d w_y2x_wc = w_y.sub(w_x, new Vector3d());
        Vector3d w_y2x_xc = m_wc2xc.transform((Vector3dc)w_y2x_wc, new Vector3d());
        int sign = d_x == Direction.DOWN || d_x == Direction.WEST || d_x == Direction.NORTH ? 1 : -1;
        double w_y2x = switch (d_x.m_122434_()) {
            default -> throw new IncompatibleClassChangeError();
            case Direction.Axis.X -> w_y2x_xc.x() * (double)sign;
            case Direction.Axis.Y -> w_y2x_xc.y() * (double)sign;
            case Direction.Axis.Z -> w_y2x_xc.z() * (double)sign;
        };
        return w_y2x;
    }

    public static double clamp(double x, double threshold) {
        if (x > threshold) {
            return threshold;
        }
        if (x < -threshold) {
            return -threshold;
        }
        return x;
    }

    public static double clamp0(double x, double threshold) {
        if (x > threshold) {
            return 0.0;
        }
        if (x < -threshold) {
            return 0.0;
        }
        return x;
    }

    public static Matrix3d get_wc2sc(@Nullable Ship ship) {
        if (ship == null) {
            return new Matrix3d();
        }
        return ship.getTransform().getWorldToShip().get3x3(new Matrix3d());
    }

    public static Matrix3d get_sc2wc(@Nullable Ship ship) {
        if (ship == null) {
            return new Matrix3d();
        }
        return ship.getTransform().getShipToWorld().get3x3(new Matrix3d());
    }

    public static Matrix3d get_yc2xc(@Nullable Ship ship_x, @Nullable Ship ship_y) {
        Matrix3d wc2sc_x = VSMathUtils.get_wc2sc(ship_x);
        Matrix3d wc2sc_y = VSMathUtils.get_wc2sc(ship_y);
        return VSMathUtils.get_yc2xc((Matrix3dc)wc2sc_x, (Matrix3dc)wc2sc_y);
    }

    public static Matrix3d get_yc2xc(Matrix3dc wc2sc_x, Matrix3dc wc2sc_y) {
        return new Matrix3d(wc2sc_x).mul((Matrix3dc)new Matrix3d(wc2sc_y).transpose());
    }

    public static double get_yc2xc(Matrix3dc wc2sc_x, Matrix3dc wc2sc_y, Direction direction) {
        Matrix3d m = VSMathUtils.get_yc2xc(wc2sc_x, wc2sc_y);
        return VSMathUtils.get_yc2xc((Matrix3dc)m, direction);
    }

    public static double get_yc2xc(Matrix3dc yc2xc, Direction direction) {
        double sign;
        Direction.Axis axis = direction.m_122434_();
        double d = sign = direction == Direction.UP || direction == Direction.WEST || direction == Direction.NORTH ? -1.0 : 1.0;
        if (axis == Direction.Axis.X) {
            return Math.atan2(yc2xc.m21(), yc2xc.m22()) * sign;
        }
        if (axis == Direction.Axis.Y) {
            return Math.atan2(yc2xc.m20(), yc2xc.m22()) * sign;
        }
        if (axis == Direction.Axis.Z) {
            return Math.atan2(yc2xc.m10(), yc2xc.m11()) * sign;
        }
        return 0.0;
    }

    public static double get_yc2xc(Matrix3dc yc2xc, Direction xDir, Direction yDir) {
        int[] shuffle_1 = new int[]{2, 0, 1};
        int[] shuffle_2 = new int[]{1, 2, 0};
        Direction.Axis axis_x = xDir.m_122434_();
        Direction.Axis axis_y = yDir.m_122434_();
        int sign_0 = xDir == Direction.DOWN || xDir == Direction.WEST || xDir == Direction.NORTH ? -1 : 1;
        int s_axis_y0 = shuffle_1[axis_y.ordinal()];
        int s_axis_x1 = shuffle_2[axis_x.ordinal()];
        int s_axis_x2 = shuffle_1[axis_x.ordinal()];
        double Y = yc2xc.get(s_axis_y0, s_axis_x1);
        double X = yc2xc.get(s_axis_y0, s_axis_x2);
        return (double)(-sign_0) * Math.atan2(X, Y);
    }

    public static double get_yc2xc(Matrix3dc wc2sc_x, Matrix3dc wc2sc_y, Direction xDir, Direction yDir) {
        return VSMathUtils.get_yc2xc((Matrix3dc)VSMathUtils.get_yc2xc(wc2sc_x, wc2sc_y), xDir, yDir);
    }

    public static Matrix3d q2m(Quaterniondc q) {
        return q.get(new Matrix3d());
    }

    public static Quaterniond m2q(Matrix3dc m) {
        double qz;
        double qy;
        double qx;
        double qw;
        double trace = m.m00() + m.m11() + m.m22();
        if (trace > 0.0) {
            s = Math.sqrt(trace + 1.0) * 2.0;
            qw = 0.25 * s;
            qx = (m.m21() - m.m12()) / s;
            qy = (m.m02() - m.m20()) / s;
            qz = (m.m10() - m.m01()) / s;
        } else if (m.m00() > m.m11() && m.m00() > m.m22()) {
            s = Math.sqrt(1.0 + m.m00() - m.m11() - m.m22()) * 2.0;
            qw = (m.m21() - m.m12()) / s;
            qx = 0.25 * s;
            qy = (m.m01() + m.m10()) / s;
            qz = (m.m02() + m.m20()) / s;
        } else if (m.m11() > m.m22()) {
            s = Math.sqrt(1.0 + m.m11() - m.m00() - m.m22()) * 2.0;
            qw = (m.m02() - m.m20()) / s;
            qx = (m.m01() + m.m10()) / s;
            qy = 0.25 * s;
            qz = (m.m12() + m.m21()) / s;
        } else {
            s = Math.sqrt(1.0 + m.m22() - m.m00() - m.m11()) * 2.0;
            qw = (m.m10() - m.m01()) / s;
            qx = (m.m02() + m.m20()) / s;
            qy = (m.m12() + m.m21()) / s;
            qz = 0.25 * s;
        }
        Quaterniond quaternion = new Quaterniond(qx, qy, qz, qw);
        quaternion.normalize();
        return quaternion;
    }

    public static double get_yc2xc(@Nullable Ship ship_x, @Nullable Ship ship_y, Direction direction) {
        Matrix3d m = VSMathUtils.get_yc2xc(ship_x, ship_y);
        return VSMathUtils.get_yc2xc((Matrix3dc)m, direction);
    }

    public static double get_yc2xc(Ship ship_x, Ship ship_y, Direction xDir, Direction yDir) {
        Matrix3d wc2sc_x = VSMathUtils.get_wc2sc(ship_x);
        Matrix3d wc2sc_y = VSMathUtils.get_wc2sc(ship_y);
        return VSMathUtils.get_yc2xc((Matrix3dc)wc2sc_x, (Matrix3dc)wc2sc_y, xDir, yDir);
    }

    public static double get_y2x(Ship ship_x, Ship ship_y, Vector3dc loc_sc_x, Vector3dc loc_sc_y, Direction direction) {
        Matrix4dc s2w_x = ship_x.getTransform().getShipToWorld();
        Matrix4dc w2s_x = ship_x.getTransform().getWorldToShip();
        Matrix4dc s2w_y = ship_y.getTransform().getShipToWorld();
        Vector3d x_wc = s2w_x.transformPosition(loc_sc_x, new Vector3d());
        Vector3d y_wc = s2w_y.transformPosition(loc_sc_y, new Vector3d());
        Vector3d sub_sc = w2s_x.transformDirection((Vector3dc)y_wc.sub((Vector3dc)x_wc, new Vector3d()), new Vector3d());
        double sign = direction.m_122421_() == Direction.AxisDirection.POSITIVE ? 1.0 : -1.0;
        double distance = switch (direction.m_122434_()) {
            default -> throw new IncompatibleClassChangeError();
            case Direction.Axis.X -> sign * sub_sc.x();
            case Direction.Axis.Y -> sign * sub_sc.y();
            case Direction.Axis.Z -> sign * sub_sc.z();
        };
        return distance;
    }

    public static double get_dy2x_sc(Ship ship_x, Ship ship_y, Direction direction) {
        Matrix4dc w2s_x = ship_x.getTransform().getWorldToShip();
        Vector3dc vx_wc = ship_x.getVelocity();
        Vector3dc vy_wc = ship_y.getVelocity();
        Vector3d sub_sc = w2s_x.transformDirection(vy_wc.sub(vx_wc, new Vector3d()));
        double sign = direction.m_122421_() == Direction.AxisDirection.POSITIVE ? 1.0 : -1.0;
        double velocity = switch (direction.m_122434_()) {
            default -> throw new IncompatibleClassChangeError();
            case Direction.Axis.X -> sign * sub_sc.x();
            case Direction.Axis.Y -> sign * sub_sc.y();
            case Direction.Axis.Z -> sign * sub_sc.z();
        };
        return velocity;
    }

    public static double radErrFix(double radErr) {
        if (radErr > Math.PI) {
            return radErr - Math.PI * 2;
        }
        if (radErr < -Math.PI) {
            return radErr + Math.PI * 2;
        }
        return radErr;
    }

    public static Vector3d safeNormalize(Vector3d v) {
        if (v.lengthSquared() > 1.0E-6) {
            return new Vector3d((Vector3dc)v).normalize();
        }
        return v;
    }

    public static Vector3dc clamp(Vector3dc v, double threshold) {
        Vector3d vc = new Vector3d(v);
        vc.x = VSMathUtils.clamp(vc.x, threshold);
        vc.y = VSMathUtils.clamp(vc.y, threshold);
        vc.z = VSMathUtils.clamp(vc.z, threshold);
        return vc;
    }

    public static Vector3d clamp(Vector3d v, double threshold) {
        v.x = VSMathUtils.clamp(v.x, threshold);
        v.y = VSMathUtils.clamp(v.y, threshold);
        v.z = VSMathUtils.clamp(v.z, threshold);
        return v;
    }

    public static Quaterniond rotationToAlign(Direction staticFace, Direction dynamicFace) {
        return new Quaterniond((Quaterniondc)VSMathUtils.getQuaternionOfPlacement(staticFace.m_122424_())).mul((Quaterniondc)new Quaterniond((Quaterniondc)VSMathUtils.getQuaternionOfPlacement(dynamicFace)).conjugate()).normalize();
    }

    public static boolean isVertical(Direction a, Direction b) {
        return a != b.m_122424_() && a != b;
    }

    public static Quaterniond rotationToAlign(Direction align_x, Direction forward_x, Direction align_y, Direction forward_y) {
        if (!VSMathUtils.isVertical(align_x, forward_x) || !VSMathUtils.isVertical(align_y, forward_y)) {
            return new Quaterniond();
        }
        Matrix3d m_x = VSMathUtils.getRotationMatrixOfPlacement(align_x.m_122424_(), forward_x).transpose();
        Matrix3d m_y = VSMathUtils.getRotationMatrixOfPlacement(align_y, forward_y).transpose();
        Matrix3d y2x = new Matrix3d((Matrix3dc)m_x.transpose()).mul((Matrix3dc)new Matrix3d((Matrix3dc)m_y));
        return VSMathUtils.m2q((Matrix3dc)y2x.transpose());
    }

    public static double getDumbFixOfLockMode(Direction dir_x, Direction dir_y) {
        int i_x = dir_x.ordinal() % 6;
        int i_y = dir_y.ordinal() % 6;
        return fixes.get(table.get(i_y).get(i_x));
    }

    public static Vector3d getFaceCenterPos(Level level, BlockPos pos, Direction dir) {
        Ship xShip = ValkyrienSkies.getShipManagingBlock(level, pos);
        Vector3d xFace_sc = VSMathUtils.getFaceCenterPosNoTransform(pos, dir);
        if (xShip == null) {
            return xFace_sc;
        }
        Vector3d xFace_wc = xShip.getTransform().getShipToWorld().transformPosition((Vector3dc)xFace_sc, new Vector3d());
        return xFace_wc;
    }

    public static Vector3d getFaceCenterPosNoTransform(BlockPos pos, Direction dir) {
        Vector3d xCenterJOML = ValkyrienSkies.set(new Vector3d(), pos.m_252807_());
        Vector3d xDirJOML = ValkyrienSkies.set(new Vector3d(), dir.m_122436_());
        Vector3d xFace_sc = xCenterJOML.fma(0.5, (Vector3dc)xDirJOML);
        return xFace_sc;
    }

    public static Direction left(Direction direction) {
        if (direction.m_122434_().m_122479_()) {
            return direction.m_175364_(Direction.Axis.Y);
        }
        return direction.m_175364_(Direction.Axis.X);
    }

    public static Vector3d toJOML(Direction direction) {
        return switch (direction) {
            default -> throw new IncompatibleClassChangeError();
            case Direction.NORTH -> new Vector3d(0.0, 0.0, -1.0);
            case Direction.SOUTH -> new Vector3d(0.0, 0.0, 1.0);
            case Direction.WEST -> new Vector3d(-1.0, 0.0, 0.0);
            case Direction.EAST -> new Vector3d(1.0, 0.0, 0.0);
            case Direction.UP -> new Vector3d(0.0, 1.0, 0.0);
            case Direction.DOWN -> new Vector3d(0.0, -1.0, 0.0);
        };
    }
}

