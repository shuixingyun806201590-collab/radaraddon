package com.verr1.taov.unstable.pathing.dubins;

import com.verr1.taov.unstable.pathing.path.ArcPath;
import com.verr1.taov.unstable.pathing.path.CombinedPath;
import com.verr1.taov.unstable.pathing.path.IPath;
import com.verr1.taov.unstable.pathing.path.LinePath;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix3d;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Vector2d;
import org.joml.Vector2dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class DubinsCalculator {
   private static final int SEGMENT_PRECISION = 30;

   public static IPath calculateDubinsPath(Vector2d start, double startHeading, Vector2d end, double endHeading, double radius, Matrix4dc transform) {
      double dx = end.x() - start.x();
      double dy = end.y() - start.y();
      double d = Math.sqrt(dx * dx + dy * dy) / radius;
      double theta = mod2pi(Math.atan2(dy, dx));
      double alpha = mod2pi(startHeading - theta);
      double beta = mod2pi(endHeading - theta);
      double[][] paths = new double[6][4];
      paths[0] = LSL(alpha, beta, d);
      paths[1] = LSR(alpha, beta, d);
      paths[2] = RSL(alpha, beta, d);
      paths[3] = RSR(alpha, beta, d);
      paths[4] = RLR(alpha, beta, d);
      paths[5] = LRL(alpha, beta, d);
      int bestIndex = -1;
      double bestLength = Double.MAX_VALUE;
      DubinsCalculator.PathType[] types = new DubinsCalculator.PathType[]{
         DubinsCalculator.PathType.LSL,
         DubinsCalculator.PathType.LSR,
         DubinsCalculator.PathType.RSL,
         DubinsCalculator.PathType.RSR,
         DubinsCalculator.PathType.RLR,
         DubinsCalculator.PathType.LRL
      };

      for (int i = 0; i < 6; i++) {
         if (paths[i][0] < bestLength) {
            bestLength = paths[i][0];
            bestIndex = i;
         }
      }

      if (bestIndex == -1) {
         return null;
      } else {
         double t = paths[bestIndex][1];
         double p = paths[bestIndex][2];
         double q = paths[bestIndex][3];
         DubinsCalculator.PathType pathType = types[bestIndex];
         DubinsCalculator.Vector2dWithAngle p0 = new DubinsCalculator.Vector2dWithAngle(0.0, 0.0, 0.0);
         DubinsCalculator.Vector2dWithAngle p1 = dubinsSegment(t, p0, getSegmentType(pathType, 0));
         DubinsCalculator.Vector2dWithAngle p2 = dubinsSegment(p, p1, getSegmentType(pathType, 1));
         DubinsCalculator.Vector2dWithAngle p3 = dubinsSegment(q, p2, getSegmentType(pathType, 2));
         p0 = toWorldCoord(p0, start, startHeading, radius);
         p1 = toWorldCoord(p1, start, startHeading, radius);
         p2 = toWorldCoord(p2, start, startHeading, radius);
         p3 = toWorldCoord(p3, start, startHeading, radius);
         Vector2d center1 = calculateCenter(start, startHeading, radius, getSegmentType(pathType, 0));
         Vector2d center2 = calculateCenter(end, endHeading, radius, getSegmentType(pathType, 2));
         double startAngle1 = Math.atan2(p0.y() - center1.y(), p0.x() - center1.x());
         double endAngle1 = Math.atan2(p1.y() - center1.y(), p1.x() - center1.x());
         double startAngle2 = Math.atan2(p2.y() - center2.y(), p2.x() - center2.x());
         double endAngle2 = Math.atan2(p3.y() - center2.y(), p3.x() - center2.x());
         List<IPath> segments = new ArrayList<>();
         segments.add(
            new ArcPath(
               startAngle1,
               endAngle1,
               radius,
               transform.translate(expand(center1), new Matrix4d()),
               getSegmentType(pathType, 0) == DubinsCalculator.SegmentType.RIGHT_TURN
            )
         );
         if (pathType != DubinsCalculator.PathType.RLR && pathType != DubinsCalculator.PathType.LRL) {
            segments.add(
               new LinePath(transform.transformPosition(new Vector3d(p1.x(), p1.y(), 0.0)), transform.transformPosition(new Vector3d(p2.x(), p2.y(), 0.0)))
            );
         } else {
            Vector2d centerMid = calculateCenter(p1, p1.angle, radius, getSegmentType(pathType, 1));
            double startAngleMid = Math.atan2(p1.y() - centerMid.y(), p1.x() - centerMid.x());
            double endAngleMid = Math.atan2(p2.y() - centerMid.y(), p2.x() - centerMid.x());
            segments.add(
               new ArcPath(
                  startAngleMid,
                  endAngleMid,
                  radius,
                  transform.translate(expand(centerMid), new Matrix4d()),
                  getSegmentType(pathType, 1) == DubinsCalculator.SegmentType.RIGHT_TURN
               )
            );
         }

         segments.add(
            new ArcPath(
               startAngle2,
               endAngle2,
               radius,
               transform.translate(expand(center2), new Matrix4d()),
               getSegmentType(pathType, 2) == DubinsCalculator.SegmentType.RIGHT_TURN
            )
         );
         return new CombinedPath(segments);
      }
   }

   private static Vector3dc expand(Vector2dc v) {
      return new Vector3d(v.x(), v.y(), 0.0);
   }

   public static IPath dubinsMatchStart(Vector3dc start, Vector3dc startHeading, Vector3dc end, Vector3dc endHeading, double radius) {
      Vector3dc s = new Vector3d(start);
      Vector3dc sh = new Vector3d(startHeading);
      Vector3dc e = new Vector3d(end);
      Vector3dc eh = new Vector3d(endHeading);
      Vector3dc v2 = new Vector3d(e).sub(s);
      Vector3d n = sh.cross(v2, new Vector3d());
      if (n.lengthSquared() < 1.0E-10) {
         Vector3d aux = new Vector3d(0.0, 1.0, 0.0);
         n.set(sh).cross(aux);
         if (n.lengthSquared() < 1.0E-10) {
            aux.set(0.0, 0.0, 1.0);
            n.set(sh).cross(aux);
            if (n.lengthSquared() < 1.0E-10) {
               n.set(0.0, 0.0, 1.0);
            } else {
               n.normalize();
            }
         } else {
            n.normalize();
         }
      } else {
         n.normalize();
      }

      double dot = eh.dot(n);
      Vector3d projEndHeading = new Vector3d(eh).sub(n.mul(dot, new Vector3d()));
      if (projEndHeading.lengthSquared() < 1.0E-10) {
         sh.cross(n, projEndHeading);
         if (projEndHeading.lengthSquared() > 1.0E-10) {
            projEndHeading.normalize();
         } else {
            projEndHeading.set(sh).normalize();
         }
      } else {
         projEndHeading.normalize();
      }

      Vector3d u = new Vector3d(sh).normalize();
      Vector3d v = n.cross(u, new Vector3d());
      v.normalize();
      Matrix4d transform = new Matrix4d()
         .translate(s.x(), s.y(), s.z())
         .mul(new Matrix4d(new Matrix3d(u.x(), u.y(), u.z(), v.x(), v.y(), v.z(), n.x(), n.y(), n.z())));
      double endX = v2.dot(u);
      double endY = v2.dot(v);
      double projX = projEndHeading.dot(u);
      double projY = projEndHeading.dot(v);
      double goalHeading = Math.atan2(projY, projX);
      return calculateDubinsPath(new Vector2d(0.0, 0.0), 0.0, new Vector2d(endX, endY), goalHeading, radius, transform);
   }

   public static IPath dubinsMatchEnd(Vector3dc start, Vector3dc startHeading, Vector3dc end, Vector3dc endHeading, double radius) {
      Vector3dc s = new Vector3d(start);
      Vector3dc e = new Vector3d(end);
      Vector3dc v2 = new Vector3d(e).sub(s);
      Vector3d n = new Vector3d(startHeading).cross(v2, new Vector3d());
      if (n.lengthSquared() < 1.0E-10) {
         Vector3d aux = new Vector3d(0.0, 1.0, 0.0);
         n.set(startHeading).cross(aux);
         if (n.lengthSquared() < 1.0E-10) {
            aux.set(0.0, 0.0, 1.0);
            n.set(startHeading).cross(aux);
            if (n.lengthSquared() < 1.0E-10) {
               n.set(0.0, 0.0, 1.0);
            } else {
               n.normalize();
            }
         } else {
            n.normalize();
         }
      } else {
         n.normalize();
      }

      double startDot = startHeading.dot(n);
      Vector3d projStartHeading = new Vector3d(startHeading).sub(n.mul(startDot, new Vector3d()));
      if (projStartHeading.lengthSquared() < 1.0E-10) {
         Vector3d aux = new Vector3d(0.0, 1.0, 0.0);
         n.cross(aux, projStartHeading);
         if (projStartHeading.lengthSquared() > 1.0E-10) {
            projStartHeading.normalize();
         } else {
            projStartHeading.set(aux).normalize();
         }
      } else {
         projStartHeading.normalize();
      }

      double endDot = endHeading.dot(n);
      Vector3d projEndHeading = new Vector3d(endHeading).sub(n.mul(endDot, new Vector3d()));
      if (projEndHeading.lengthSquared() < 1.0E-10) {
         projStartHeading.cross(n, projEndHeading);
         if (projEndHeading.lengthSquared() > 1.0E-10) {
            projEndHeading.normalize();
         } else {
            projEndHeading.set(projStartHeading).normalize();
         }
      } else {
         projEndHeading.normalize();
      }

      Vector3d u = new Vector3d(projStartHeading).normalize();
      Vector3d v = n.cross(u, new Vector3d());
      v.normalize();
      Matrix4d transform = new Matrix4d()
         .translate(s.x(), s.y(), s.z())
         .mul(new Matrix4d(new Matrix3d(u.x(), u.y(), u.z(), v.x(), v.y(), v.z(), n.x(), n.y(), n.z())));
      double endX = v2.dot(u);
      double endY = v2.dot(v);
      double projX = projEndHeading.dot(u);
      double projY = projEndHeading.dot(v);
      double goalHeading = Math.atan2(projY, projX);
      return calculateDubinsPath(new Vector2d(0.0, 0.0), 0.0, new Vector2d(endX, endY), goalHeading, radius, transform);
   }

   private static Vector2d calculateCenter(Vector2d origin, double heading, double radius, DubinsCalculator.SegmentType type) {
      double offsetAngle;
      if (type == DubinsCalculator.SegmentType.LEFT_TURN) {
         offsetAngle = heading + (Math.PI / 2);
      } else {
         if (type != DubinsCalculator.SegmentType.RIGHT_TURN) {
            return null;
         }

         offsetAngle = heading - (Math.PI / 2);
      }

      return new Vector2d(origin.x() + radius * Math.cos(offsetAngle), origin.y() + radius * Math.sin(offsetAngle));
   }

   private static DubinsCalculator.Vector2dWithAngle toWorldCoord(DubinsCalculator.Vector2dWithAngle point, Vector2d origin, double heading, double radius) {
      double cosTheta = Math.cos(heading);
      double sinTheta = Math.sin(heading);
      return new DubinsCalculator.Vector2dWithAngle(
         radius * (origin.x() + point.x() * cosTheta - point.y() * sinTheta),
         radius * (origin.y() + point.x() * sinTheta + point.y() * cosTheta),
         point.angle + heading
      );
   }

   private static DubinsCalculator.SegmentType getSegmentType(DubinsCalculator.PathType pathType, int index) {
      char c = pathType.name().charAt(index);
      return c == 'L' ? DubinsCalculator.SegmentType.LEFT_TURN : (c == 'R' ? DubinsCalculator.SegmentType.RIGHT_TURN : DubinsCalculator.SegmentType.STRAIGHT);
   }

   private static DubinsCalculator.Vector2dWithAngle dubinsSegment(double segParam, Vector2d segInit, DubinsCalculator.SegmentType segType) {
      DubinsCalculator.Vector2dWithAngle segEnd = new DubinsCalculator.Vector2dWithAngle();
      double x = segInit.x();
      double y = segInit.y();
      double psi = segInit instanceof DubinsCalculator.Vector2dWithAngle ? ((DubinsCalculator.Vector2dWithAngle)segInit).angle : 0.0;
      if (segType == DubinsCalculator.SegmentType.LEFT_TURN) {
         segEnd.x = x + Math.sin(psi + segParam) - Math.sin(psi);
         segEnd.y = y - Math.cos(psi + segParam) + Math.cos(psi);
         segEnd.angle = psi + segParam;
      } else if (segType == DubinsCalculator.SegmentType.RIGHT_TURN) {
         segEnd.x = x - Math.sin(psi - segParam) + Math.sin(psi);
         segEnd.y = y + Math.cos(psi - segParam) - Math.cos(psi);
         segEnd.angle = psi - segParam;
      } else {
         segEnd.x = x + Math.cos(psi) * segParam;
         segEnd.y = y + Math.sin(psi) * segParam;
         segEnd.angle = psi;
      }

      return segEnd;
   }

   private static double mod2pi(double angle) {
      angle %= Math.PI * 2;
      if (angle < 0.0) {
         angle += Math.PI * 2;
      }

      return angle;
   }

   private static double[] LSL(double alpha, double beta, double d) {
      double tmp0 = d + Math.sin(alpha) - Math.sin(beta);
      double p_sq = 2.0 + d * d - 2.0 * Math.cos(alpha - beta) + 2.0 * d * (Math.sin(alpha) - Math.sin(beta));
      if (p_sq < 0.0) {
         return new double[]{Double.MAX_VALUE, 0.0, 0.0, 0.0};
      } else {
         double tmp1 = Math.atan2(Math.cos(beta) - Math.cos(alpha), tmp0);
         double t = mod2pi(-alpha + tmp1);
         double p = Math.sqrt(p_sq);
         double q = mod2pi(beta - tmp1);
         return new double[]{t + p + q, t, p, q};
      }
   }

   private static double[] LSR(double alpha, double beta, double d) {
      double p_sq = -2.0 + d * d + 2.0 * Math.cos(alpha - beta) + 2.0 * d * (Math.sin(alpha) + Math.sin(beta));
      if (p_sq < 0.0) {
         return new double[]{Double.MAX_VALUE, 0.0, 0.0, 0.0};
      } else {
         double p = Math.sqrt(p_sq);
         double tmp2 = Math.atan2(-Math.cos(alpha) - Math.cos(beta), d + Math.sin(alpha) + Math.sin(beta)) - Math.atan2(-2.0, p);
         double t = mod2pi(-alpha + tmp2);
         double q = mod2pi(-beta + tmp2);
         return new double[]{t + p + q, t, p, q};
      }
   }

   private static double[] RSL(double alpha, double beta, double d) {
      double p_sq = d * d - 2.0 + 2.0 * Math.cos(alpha - beta) - 2.0 * d * (Math.sin(alpha) + Math.sin(beta));
      if (p_sq < 0.0) {
         return new double[]{Double.MAX_VALUE, 0.0, 0.0, 0.0};
      } else {
         double p = Math.sqrt(p_sq);
         double tmp2 = Math.atan2(Math.cos(alpha) + Math.cos(beta), d - Math.sin(alpha) - Math.sin(beta)) - Math.atan2(2.0, p);
         double t = mod2pi(alpha - tmp2);
         double q = mod2pi(beta - tmp2);
         return new double[]{t + p + q, t, p, q};
      }
   }

   private static double[] RSR(double alpha, double beta, double d) {
      double tmp0 = d - Math.sin(alpha) + Math.sin(beta);
      double p_sq = 2.0 + d * d - 2.0 * Math.cos(alpha - beta) + 2.0 * d * (Math.sin(beta) - Math.sin(alpha));
      if (p_sq < 0.0) {
         return new double[]{Double.MAX_VALUE, 0.0, 0.0, 0.0};
      } else {
         double tmp1 = Math.atan2(Math.cos(alpha) - Math.cos(beta), tmp0);
         double t = mod2pi(alpha - tmp1);
         double p = Math.sqrt(p_sq);
         double q = mod2pi(-beta + tmp1);
         return new double[]{t + p + q, t, p, q};
      }
   }

   private static double[] RLR(double alpha, double beta, double d) {
      double tmp_rlr = (6.0 - d * d + 2.0 * Math.cos(alpha - beta) + 2.0 * d * (Math.sin(alpha) - Math.sin(beta))) / 8.0;
      if (Math.abs(tmp_rlr) > 1.0) {
         return new double[]{Double.MAX_VALUE, 0.0, 0.0, 0.0};
      } else {
         double p = mod2pi((Math.PI * 2) - Math.acos(tmp_rlr));
         double t = mod2pi(alpha - Math.atan2(Math.cos(alpha) - Math.cos(beta), d - Math.sin(alpha) + Math.sin(beta)) + p / 2.0);
         double q = mod2pi(alpha - beta - t + p);
         return new double[]{t + p + q, t, p, q};
      }
   }

   private static double[] LRL(double alpha, double beta, double d) {
      double tmp_lrl = (6.0 - d * d + 2.0 * Math.cos(alpha - beta) + 2.0 * d * (Math.sin(beta) - Math.sin(alpha))) / 8.0;
      if (Math.abs(tmp_lrl) > 1.0) {
         return new double[]{Double.MAX_VALUE, 0.0, 0.0, 0.0};
      } else {
         double p = mod2pi((Math.PI * 2) - Math.acos(tmp_lrl));
         double t = mod2pi(-alpha - Math.atan2(Math.cos(alpha) - Math.cos(beta), d + Math.sin(alpha) - Math.sin(beta)) + p / 2.0);
         double q = mod2pi(beta - alpha - t + p);
         return new double[]{t + p + q, t, p, q};
      }
   }

   public static enum PathType {
      LSL,
      LSR,
      RSL,
      RSR,
      RLR,
      LRL;
   }

   public static enum SegmentType {
      LEFT_TURN,
      STRAIGHT,
      RIGHT_TURN;
   }

   private static class Vector2dWithAngle extends Vector2d {
      public double angle;

      public Vector2dWithAngle(double x, double y, double angle) {
         super(x, y);
         this.angle = angle;
      }

      public Vector2dWithAngle() {
      }
   }
}
