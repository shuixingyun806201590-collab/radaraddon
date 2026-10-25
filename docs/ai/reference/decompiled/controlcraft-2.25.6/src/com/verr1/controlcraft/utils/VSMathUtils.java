package com.verr1.controlcraft.utils;

import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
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
   static List<List<Integer>> table = List.of(
      List.of(1, 3, 2, 0, 1, 1),
      List.of(1, 3, 2, 0, 1, 1),
      List.of(0, 2, 1, 3, 0, 0),
      List.of(0, 2, 1, 3, 0, 0),
      List.of(3, 1, 0, 2, 3, 3),
      List.of(1, 3, 2, 0, 1, 1)
   );
   static List<Double> fixes = List.of(0.0, Math.PI / 2, Math.PI, -Math.PI / 2);

   public static Quaterniond getQuaternionOfPlacement(Direction facing) {
      return switch (facing) {
         case DOWN -> new Quaterniond(new AxisAngle4d(Math.PI, new Vector3d(1.0, 0.0, 0.0)));
         case NORTH -> new Quaterniond(new AxisAngle4d(Math.PI, new Vector3d(0.0, 1.0, 0.0)))
         .mul(new Quaterniond(new AxisAngle4d(Math.PI / 2, new Vector3d(1.0, 0.0, 0.0))))
         .normalize();
         case EAST -> new Quaterniond(new AxisAngle4d(Math.PI / 2, new Vector3d(0.0, 1.0, 0.0)))
         .mul(new Quaterniond(new AxisAngle4d(Math.PI / 2, new Vector3d(1.0, 0.0, 0.0))))
         .normalize();
         case SOUTH -> new Quaterniond(new AxisAngle4d(Math.PI / 2, new Vector3d(1.0, 0.0, 0.0))).normalize();
         case WEST -> new Quaterniond(new AxisAngle4d(Math.PI * 3.0 / 2.0, new Vector3d(0.0, 1.0, 0.0)))
         .mul(new Quaterniond(new AxisAngle4d(Math.PI / 2, new Vector3d(1.0, 0.0, 0.0))))
         .normalize();
         default -> new Quaterniond();
      };
   }

   public static Quaterniond getQuaternionToEast(Direction facing) {
      return switch (facing) {
         case DOWN -> new Quaterniond(new AxisAngle4d(Math.PI / 2, new Vector3d(0.0, 0.0, 1.0)));
         case NORTH -> new Quaterniond(new AxisAngle4d(-Math.PI / 2, new Vector3d(0.0, 1.0, 0.0)));
         case EAST -> new Quaterniond();
         case SOUTH -> new Quaterniond(new AxisAngle4d(Math.PI / 2, new Vector3d(0.0, 1.0, 0.0)));
         case WEST -> new Quaterniond(new AxisAngle4d(Math.PI, new Vector3d(0.0, 1.0, 0.0)));
         case UP -> new Quaterniond(new AxisAngle4d(-Math.PI / 2, new Vector3d(0.0, 0.0, 1.0)));
         default -> throw new IncompatibleClassChangeError();
      };
   }

   public static Quaterniond getQuaternionToEast_(Direction facing) {
      return new Quaterniond(getQuaternionOfPlacement(facing)).mul(new Quaterniond(new AxisAngle4d(Math.toRadians(90.0), 0.0, 0.0, 1.0))).normalize();
   }

   public static Quaterniond getQuaternionOfPlacement(Direction aDir, Direction bDir) {
      return m2q(getRotationMatrixOfPlacement(aDir, bDir));
   }

   public static Matrix3d getRotationMatrixOfPlacement(Direction aDir, Direction bDir) {
      Vector3d xDirJOML = ValkyrienSkies.set(new Vector3d(), aDir.m_122436_());
      Vector3d yDirJOML = ValkyrienSkies.set(new Vector3d(), bDir.m_122436_());
      Vector3d zDirJOML = new Vector3d(xDirJOML).cross(yDirJOML);
      return new Matrix3d().setRow(0, xDirJOML).setRow(1, yDirJOML).setRow(2, zDirJOML).transpose();
   }

   public static Vector3d ColumnFunction(double xq, double yq, Vector3d x2y) {
      double r3 = Math.pow(x2y.length(), 3.0);
      return new Vector3d(x2y).mul(-1.0 * xq * yq / r3);
   }

   public static Vector3d BiotSavartFunction(Vector3d xi, Vector3d yi, Vector3d x2y) {
      double r3 = Math.pow(x2y.length(), 3.0);
      return new Vector3d(yi).cross(new Vector3d(xi).cross(x2y)).mul(-1.0 / r3);
   }

   public static double get_dyc2xc(@Nullable Ship ship_x, @Nullable Ship ship_y, Vector3dc w_x, Vector3dc w_y, Direction d_x, Direction d_y) {
      Matrix3dc m_wc2xc = get_wc2sc(ship_x);
      return get_dyc2xc(m_wc2xc, w_x, w_y, d_x, d_y);
   }

   public static double get_dyc2xc(@Nullable Matrix3dc m_wc2xc, Vector3dc w_x, Vector3dc w_y, Direction d_x, Direction d_y) {
      Vector3dc w_y2x_wc = w_y.sub(w_x, new Vector3d());
      Vector3dc w_y2x_xc = m_wc2xc.transform(w_y2x_wc, new Vector3d());
      int sign = d_x != Direction.DOWN && d_x != Direction.WEST && d_x != Direction.NORTH ? -1 : 1;

      return switch (d_x.m_122434_()) {
         case X -> w_y2x_xc.x() * (double)sign;
         case Y -> w_y2x_xc.y() * (double)sign;
         case Z -> w_y2x_xc.z() * (double)sign;
         default -> throw new IncompatibleClassChangeError();
      };
   }

   public static double clamp(double x, double threshold) {
      if (x > threshold) {
         return threshold;
      } else {
         return x < -threshold ? -threshold : x;
      }
   }

   public static double clamp0(double x, double threshold) {
      if (x > threshold) {
         return 0.0;
      } else {
         return x < -threshold ? 0.0 : x;
      }
   }

   public static Matrix3d get_wc2sc(@Nullable Ship ship) {
      return ship == null ? new Matrix3d() : ship.getTransform().getWorldToShip().get3x3(new Matrix3d());
   }

   public static Matrix3d get_sc2wc(@Nullable Ship ship) {
      return ship == null ? new Matrix3d() : ship.getTransform().getShipToWorld().get3x3(new Matrix3d());
   }

   public static Matrix3d get_yc2xc(@Nullable Ship ship_x, @Nullable Ship ship_y) {
      Matrix3d wc2sc_x = get_wc2sc(ship_x);
      Matrix3d wc2sc_y = get_wc2sc(ship_y);
      return get_yc2xc(wc2sc_x, wc2sc_y);
   }

   public static Matrix3d get_yc2xc(Matrix3dc wc2sc_x, Matrix3dc wc2sc_y) {
      return new Matrix3d(wc2sc_x).mul(new Matrix3d(wc2sc_y).transpose());
   }

   public static double get_yc2xc(Matrix3dc wc2sc_x, Matrix3dc wc2sc_y, Direction direction) {
      Matrix3d m = get_yc2xc(wc2sc_x, wc2sc_y);
      return get_yc2xc(m, direction);
   }

   public static double get_yc2xc(Matrix3dc yc2xc, Direction direction) {
      Axis axis = direction.m_122434_();
      double sign = direction != Direction.UP && direction != Direction.WEST && direction != Direction.NORTH ? 1.0 : -1.0;
      if (axis == Axis.X) {
         return Math.atan2(yc2xc.m21(), yc2xc.m22()) * sign;
      } else if (axis == Axis.Y) {
         return Math.atan2(yc2xc.m20(), yc2xc.m22()) * sign;
      } else {
         return axis == Axis.Z ? Math.atan2(yc2xc.m10(), yc2xc.m11()) * sign : 0.0;
      }
   }

   public static double get_yc2xc(Matrix3dc yc2xc, Direction xDir, Direction yDir) {
      int[] shuffle_1 = new int[]{2, 0, 1};
      int[] shuffle_2 = new int[]{1, 2, 0};
      Axis axis_x = xDir.m_122434_();
      Axis axis_y = yDir.m_122434_();
      int sign_0 = xDir != Direction.DOWN && xDir != Direction.WEST && xDir != Direction.NORTH ? 1 : -1;
      int s_axis_y0 = shuffle_1[axis_y.ordinal()];
      int s_axis_x1 = shuffle_2[axis_x.ordinal()];
      int s_axis_x2 = shuffle_1[axis_x.ordinal()];
      double Y = yc2xc.get(s_axis_y0, s_axis_x1);
      double X = yc2xc.get(s_axis_y0, s_axis_x2);
      return (double)(-sign_0) * Math.atan2(X, Y);
   }

   public static double get_yc2xc(Matrix3dc wc2sc_x, Matrix3dc wc2sc_y, Direction xDir, Direction yDir) {
      return get_yc2xc(get_yc2xc(wc2sc_x, wc2sc_y), xDir, yDir);
   }

   public static Matrix3d q2m(Quaterniondc q) {
      return q.get(new Matrix3d());
   }

   public static Quaterniond m2q(Matrix3dc m) {
      double trace = m.m00() + m.m11() + m.m22();
      double qw;
      double qx;
      double qy;
      double qz;
      if (trace > 0.0) {
         double s = Math.sqrt(trace + 1.0) * 2.0;
         qw = 0.25 * s;
         qx = (m.m21() - m.m12()) / s;
         qy = (m.m02() - m.m20()) / s;
         qz = (m.m10() - m.m01()) / s;
      } else if (m.m00() > m.m11() && m.m00() > m.m22()) {
         double s = Math.sqrt(1.0 + m.m00() - m.m11() - m.m22()) * 2.0;
         qw = (m.m21() - m.m12()) / s;
         qx = 0.25 * s;
         qy = (m.m01() + m.m10()) / s;
         qz = (m.m02() + m.m20()) / s;
      } else if (m.m11() > m.m22()) {
         double s = Math.sqrt(1.0 + m.m11() - m.m00() - m.m22()) * 2.0;
         qw = (m.m02() - m.m20()) / s;
         qx = (m.m01() + m.m10()) / s;
         qy = 0.25 * s;
         qz = (m.m12() + m.m21()) / s;
      } else {
         double s = Math.sqrt(1.0 + m.m22() - m.m00() - m.m11()) * 2.0;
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
      Matrix3d m = get_yc2xc(ship_x, ship_y);
      return get_yc2xc(m, direction);
   }

   public static double get_yc2xc(Ship ship_x, Ship ship_y, Direction xDir, Direction yDir) {
      Matrix3d wc2sc_x = get_wc2sc(ship_x);
      Matrix3d wc2sc_y = get_wc2sc(ship_y);
      return get_yc2xc(wc2sc_x, wc2sc_y, xDir, yDir);
   }

   public static double get_y2x(Ship ship_x, Ship ship_y, Vector3dc loc_sc_x, Vector3dc loc_sc_y, Direction direction) {
      Matrix4dc s2w_x = ship_x.getTransform().getShipToWorld();
      Matrix4dc w2s_x = ship_x.getTransform().getWorldToShip();
      Matrix4dc s2w_y = ship_y.getTransform().getShipToWorld();
      Vector3dc x_wc = s2w_x.transformPosition(loc_sc_x, new Vector3d());
      Vector3dc y_wc = s2w_y.transformPosition(loc_sc_y, new Vector3d());
      Vector3dc sub_sc = w2s_x.transformDirection(y_wc.sub(x_wc, new Vector3d()), new Vector3d());
      double sign = direction.m_122421_() == AxisDirection.POSITIVE ? 1.0 : -1.0;

      return switch (direction.m_122434_()) {
         case X -> sign * sub_sc.x();
         case Y -> sign * sub_sc.y();
         case Z -> sign * sub_sc.z();
         default -> throw new IncompatibleClassChangeError();
      };
   }

   public static double get_dy2x_sc(Ship ship_x, Ship ship_y, Direction direction) {
      Matrix4dc w2s_x = ship_x.getTransform().getWorldToShip();
      Vector3dc vx_wc = ship_x.getVelocity();
      Vector3dc vy_wc = ship_y.getVelocity();
      Vector3dc sub_sc = w2s_x.transformDirection(vy_wc.sub(vx_wc, new Vector3d()));
      double sign = direction.m_122421_() == AxisDirection.POSITIVE ? 1.0 : -1.0;

      return switch (direction.m_122434_()) {
         case X -> sign * sub_sc.x();
         case Y -> sign * sub_sc.y();
         case Z -> sign * sub_sc.z();
         default -> throw new IncompatibleClassChangeError();
      };
   }

   public static double radErrFix(double radErr) {
      if (radErr > Math.PI) {
         return radErr - (Math.PI * 2);
      } else {
         return radErr < -Math.PI ? radErr + (Math.PI * 2) : radErr;
      }
   }

   public static Vector3d safeNormalize(Vector3d v) {
      return v.lengthSquared() > 1.0E-6 ? new Vector3d(v).normalize() : v;
   }

   public static Vector3dc clamp(Vector3dc v, double threshold) {
      Vector3d vc = new Vector3d(v);
      vc.x = clamp(vc.x, threshold);
      vc.y = clamp(vc.y, threshold);
      vc.z = clamp(vc.z, threshold);
      return vc;
   }

   public static Vector3d clamp(Vector3d v, double threshold) {
      v.x = clamp(v.x, threshold);
      v.y = clamp(v.y, threshold);
      v.z = clamp(v.z, threshold);
      return v;
   }

   public static Quaterniond rotationToAlign(Direction staticFace, Direction dynamicFace) {
      return new Quaterniond(getQuaternionOfPlacement(staticFace.m_122424_()))
         .mul(new Quaterniond(getQuaternionOfPlacement(dynamicFace)).conjugate())
         .normalize();
   }

   public static boolean isVertical(Direction a, Direction b) {
      return a != b.m_122424_() && a != b;
   }

   public static Quaterniond rotationToAlign(Direction align_x, Direction forward_x, Direction align_y, Direction forward_y) {
      if (isVertical(align_x, forward_x) && isVertical(align_y, forward_y)) {
         Matrix3d m_x = getRotationMatrixOfPlacement(align_x.m_122424_(), forward_x).transpose();
         Matrix3d m_y = getRotationMatrixOfPlacement(align_y, forward_y).transpose();
         Matrix3d y2x = new Matrix3d(m_x.transpose()).mul(new Matrix3d(m_y));
         return m2q(y2x.transpose());
      } else {
         return new Quaterniond();
      }
   }

   public static double getDumbFixOfLockMode(Direction dir_x, Direction dir_y) {
      int i_x = dir_x.ordinal() % 6;
      int i_y = dir_y.ordinal() % 6;
      return fixes.get(table.get(i_y).get(i_x));
   }

   public static Vector3d getFaceCenterPos(Level level, BlockPos pos, Direction dir) {
      Ship xShip = ValkyrienSkies.getShipManagingBlock(level, pos);
      Vector3d xFace_sc = getFaceCenterPosNoTransform(pos, dir);
      return xShip == null ? xFace_sc : xShip.getTransform().getShipToWorld().transformPosition(xFace_sc, new Vector3d());
   }

   public static Vector3d getFaceCenterPosNoTransform(BlockPos pos, Direction dir) {
      Vector3d xCenterJOML = ValkyrienSkies.set(new Vector3d(), pos.m_252807_());
      Vector3d xDirJOML = ValkyrienSkies.set(new Vector3d(), dir.m_122436_());
      return xCenterJOML.fma(0.5, xDirJOML);
   }

   public static Direction left(Direction direction) {
      return direction.m_122434_().m_122479_() ? direction.m_175364_(Axis.Y) : direction.m_175364_(Axis.X);
   }

   public static Vector3d toJOML(Direction direction) {
      return switch (direction) {
         case DOWN -> new Vector3d(0.0, -1.0, 0.0);
         case NORTH -> new Vector3d(0.0, 0.0, -1.0);
         case EAST -> new Vector3d(1.0, 0.0, 0.0);
         case SOUTH -> new Vector3d(0.0, 0.0, 1.0);
         case WEST -> new Vector3d(-1.0, 0.0, 0.0);
         case UP -> new Vector3d(0.0, 1.0, 0.0);
         default -> throw new IncompatibleClassChangeError();
      };
   }
}
