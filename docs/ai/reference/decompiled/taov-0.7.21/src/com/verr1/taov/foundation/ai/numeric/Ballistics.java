package com.verr1.taov.foundation.ai.numeric;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleBiFunction;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleFunction;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleFunction13;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleFunction22;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleFunction24;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleFunction33;
import com.verr1.taov.foundation.ai.numeric.functions.DoubleFunction3N;
import com.verr1.taov.foundation.ai.numeric.results.FsolveResult;
import com.verr1.taov.foundation.ai.numeric.results.ImpactResult;
import com.verr1.taov.foundation.ai.numeric.results.OneNumericResult;
import com.verr1.taov.foundation.ai.numeric.results.Result;
import com.verr1.taov.foundation.ai.numeric.results.RocketNumericResult;
import com.verr1.taov.foundation.ai.numeric.results.ThreeNumericResult;
import com.verr1.taov.foundation.ai.numeric.results.TwoNumericResult;
import com.verr1.taov.foundation.ai.numeric.results.Vector3dResult;
import com.verr1.taov.foundation.ai.numeric.results.Vector3dcAndDoubleResult;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import java.util.function.BiFunction;
import java.util.function.Function;
import org.joml.Vector2d;
import org.joml.Vector2dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class Ballistics {
   public static final double err = 1.0E-10;

   public static double torpedoDistFunction(double t, double vh, double vv, double vss, double dh, double c, double g) {
      OneNumericResult res0 = StandardBallisticUtils.dropTime(vv, dh, c, g, 0.01, 0.01, 10, false);
      double t_hit = res0.value();
      if (!res0.status().equals("valid")) {
         TaovDebugUtils.LOGGER.info("drop time solution invalid for torpedo when flat tossed, why?: dh: {} c: {} g: {}", dh, c, g);
         t_hit = 0.0;
      }

      return StandardBallisticUtils.flatDistance(vh, Math.min(t, t_hit), c) + MathUtils.relu(t - t_hit) * vss;
   }

   public static double bouncerDistFunction(double t, double vh, double vv, double dh, double c, double g) {
      Function<OneNumericResult, Double> fetcher = _res -> {
         if (!_res.status().equals("valid")) {
            TaovDebugUtils.LOGGER.info("drop time solution invalid for bomb when flat tossed, why?: dh: {} c: {} g: {}", dh, c, g);
            return 0.0;
         } else {
            return _res.value();
         }
      };
      BiFunction<Double, Double, Double> vtdFunc = (_v, _t) -> StandardBallisticUtils.flatDistance(_v, _t, c);
      BiFunction<Double, Double, Double> hvFunc = (_v, _t) -> StandardBallisticUtils.velocity(_v, _t, c, 0.0);
      BiFunction<Double, Double, Double> vvFunc = (_v, _t) -> StandardBallisticUtils.velocity(_v, _t, c, g);
      double t_accumulate = 0.0;
      double hv_current = vh;
      double vv_current = vv;
      double d_accumulate = 0.0;
      double elasticity = 0.8;
      int maxBounces = 3;

      for (int i = 0; i < maxBounces; i++) {
         double t_drop = fetcher.apply(StandardBallisticUtils.dropTime(vv_current, i == 0 ? dh : 0.0, c, g, 0.01, 0.01, 10, true));
         if (t_accumulate + t_drop > t) {
            double t_remain = t - t_accumulate;
            return d_accumulate + vtdFunc.apply(hv_current, t_remain);
         }

         d_accumulate += vtdFunc.apply(hv_current, t_drop);
         t_accumulate += t_drop;
         vv_current = vvFunc.apply(vv_current, t_drop) * -elasticity;
         hv_current = hvFunc.apply(hv_current, t_drop);
      }

      return d_accumulate;
   }

   public static Vector3d standardBallistic(Vector3dc p, Vector3dc v, double t, double c, Vector3dc g) {
      return new Vector3d(
            StandardBallisticUtils.flatDistance(v.x(), t, c, g.x()),
            StandardBallisticUtils.flatDistance(v.y(), t, c, g.y()),
            StandardBallisticUtils.flatDistance(v.z(), t, c, g.z())
         )
         .add(p);
   }

   public static ImpactResult bombImpact(Vector3dc v, Vector3dc p, double yt, double c, double g) {
      OneNumericResult dropTimeRes = StandardBallisticUtils.dropTime(v.y(), yt - p.y(), c, g, 0.01, 0.01, 10, false);
      double dropTime = dropTimeRes.value();
      if (!dropTimeRes.status().equals("valid")) {
         return new ImpactResult(new Vector3d(p).setComponent(1, yt), 0.0, dropTimeRes.status());
      } else {
         Vector3dc v_xz = new Vector3d(v.x(), 0.0, v.z());
         double flatDist = StandardBallisticUtils.flatDistance(v_xz.length(), dropTime, c);
         Vector3dc flat_xz = MathUtils.safeNormalize(v_xz).mul(flatDist);
         return new ImpactResult(p.add(flat_xz, new Vector3d()).setComponent(1, yt), dropTime, dropTimeRes.status());
      }
   }

   public static ImpactResult rocketImpactNumeric(Vector3dc v, Vector3dc p, double yt, double c, double g, double th, int tht, double vss) {
      RocketNumericResult res = ssvNumeric(v, p, yt, c, g, th, tht, vss);
      if (res.arrive()) {
         return new ImpactResult(res.endPosition(), res.t(), "valid");
      } else {
         ImpactResult res1 = bombImpact(res.endVelocity(), res.endPosition(), yt, c, g);
         return new ImpactResult(res1.impact(), res1.t() + res.t(), res1.status());
      }
   }

   public static RocketNumericResult ssvNumeric(Vector3dc v, Vector3dc p, double yt, double c, double g, double th, int tht, double vss) {
      Vector3dc v_current = new Vector3d(v).mul(0.05);
      Vector3dc p_current = new Vector3d(p);
      double latest_y = p_current.y();
      boolean cross = false;

      int i;
      for (i = 0; i < tht; i++) {
         double vl = v_current.length();
         double drag = th * (vl - vss) + c * vl;
         Vector3dc accel = new Vector3d(0.0, g, 0.0).add(MathUtils.safeNormalize(v_current).mul(-drag));
         p_current = new Vector3d(p_current).add(v_current).add(accel.mul(0.5, new Vector3d()));
         v_current = new Vector3d(v_current).add(accel);
         if ((p_current.y() - yt) * (latest_y - yt) < 0.0) {
            cross = true;
            break;
         }
      }

      return new RocketNumericResult(p_current, v_current.mul(20.0, new Vector3d()), (double)i * 0.05, cross);
   }

   public static Vector3dcAndDoubleResult standardAimPredict(
      Vector3dc v_extra,
      Vector3dc initial_guess,
      Vector3dc ps_wc,
      Vector3dc pt_wc,
      double vb,
      double c,
      double g,
      int maxIter,
      double tol,
      double alphaX,
      double alphaY,
      double beta,
      double h
   ) {
      double yaw_0 = Math.atan2(initial_guess.x(), initial_guess.z());
      double pitch_0 = Math.asin(initial_guess.y() / (1.0E-5 + initial_guess.length()));
      DoubleFunction24 loss = (yaw, pitch) -> {
         Vector3dc v_b_dir = toView(yaw, pitch);
         Vector3dc v_b_cur = new Vector3d(v_b_dir).mul(vb).add(v_extra);
         return fastStandardLoss(v_b_cur, ps_wc, pt_wc, c, g);
      };
      DoubleBiFunction lossFunction = (yaw, pitch) -> {
         double[] v_n_t = loss.apply(yaw, pitch);
         return Math.sqrt(v_n_t[0] * v_n_t[0] + v_n_t[1] * v_n_t[1] + v_n_t[2] * v_n_t[2]);
      };
      DoubleFunction22 projector = (yaw, pitch) -> new double[]{MathUtils.radianReset(yaw), MathUtils.clamp(pitch, Math.PI / 2)};
      TwoNumericResult result = Optimizers.grad(lossFunction, projector, 0.0, maxIter, yaw_0, pitch_0, tol, alphaX, alphaY, beta, h);
      if (!result.status().equals("valid")) {
         return new Vector3dcAndDoubleResult(new Vector3d(), 0.0, result.status());
      } else {
         double[] loss_n_t = loss.apply(result.x(), result.y());
         return new Vector3dcAndDoubleResult(toView(result.x(), result.y()), loss_n_t[3], "valid");
      }
   }

   public static Vector3dcAndDoubleResult standardAimPredict(
      Vector3dc v_extra,
      Vector3dc initial_guess,
      Vector3dc ps_wc,
      Vector3dc pt_wc,
      Vector3dc vt_wc,
      double vb,
      double c,
      double g,
      int max_vIter,
      double v_tol,
      int maxIter,
      double tol,
      double alphaX,
      double alphaY,
      double beta,
      double h
   ) {
      Vector3dcAndDoubleResult last_v_n_t = new Vector3dcAndDoubleResult(initial_guess, 0.0, "solved but invalid solution");

      for (int i = 0; i < max_vIter; i++) {
         Vector3dc pt_predict = new Vector3d(pt_wc).fma(last_v_n_t.value(), vt_wc);
         Vector3dcAndDoubleResult v_n_t = standardAimPredict(v_extra, last_v_n_t.vector(), ps_wc, pt_predict, vb, c, g, maxIter, tol, alphaX, alphaY, beta, h);
         if (!v_n_t.status().equals("valid") || Math.abs(last_v_n_t.value() - v_n_t.value()) * vt_wc.length() < v_tol) {
            return v_n_t;
         }

         last_v_n_t = v_n_t;
      }

      return last_v_n_t;
   }

   public static Vector3dcAndDoubleResult standardAimPredictLM(
      final Vector3dc v_extra,
      Vector3dc initial_guess,
      final Vector3dc ps_wc,
      final Vector3dc pt_wc,
      final Vector3dc vt_wc,
      final double vb,
      final double c,
      final double g,
      int maxIter,
      double tol,
      double lambda,
      double h
   ) {
      double yaw_0 = Math.atan2(initial_guess.x(), initial_guess.z());
      double pitch_0 = Math.asin(initial_guess.y() / (1.0E-5 + initial_guess.length()));
      double t_0 = ps_wc.distance(pt_wc) / vb;
      DoubleFunction3N loss = new DoubleFunction3N() {
         @Override
         public double[] applyUnsafe(double yaw, double pitch, double t) {
            Vector3dc v_b_dir = Ballistics.toView(yaw, pitch);
            Vector3dc v_b_cur = new Vector3d(v_b_dir).mul(vb).add(v_extra);
            double[] pos = Ballistics.standardBallisticArray(t, c, g, v_b_cur);
            Vector3dc p_proj = new Vector3d(pos[0], pos[1], pos[2]).add(ps_wc);
            return new double[]{p_proj.x() - pt_wc.x() - vt_wc.x() * t, p_proj.y() - pt_wc.y() - vt_wc.y() * t, p_proj.z() - pt_wc.z() - vt_wc.z() * t};
         }

         @Override
         public int size() {
            return 3;
         }
      };
      DoubleFunction33 projector = (yaw, pitch, t) -> new double[]{MathUtils.radianReset(yaw), MathUtils.clamp(pitch, Math.PI / 2), Math.max(0.01, t)};
      ThreeNumericResult result = Optimizers.levenbergMarquardt(loss, projector, 0.0, maxIter, yaw_0, pitch_0, t_0, tol, lambda, h);
      return !result.status().equals("valid")
         ? new Vector3dcAndDoubleResult(new Vector3d(), 0.0, result.status())
         : new Vector3dcAndDoubleResult(toView(result.x(), result.y()), result.z(), "valid");
   }

   public static Vector3dcAndDoubleResult ballisticLossLM(
      DoubleFunction13 ballisticFunction, Vector3dc ps_wc, Vector3dc pt_wc, Vector3dc vt_wc, int maxIter, double x0, double tol, double lambda, double h
   ) {
      DoubleFunction13 lossFunction = tx -> {
         Vector3dc pt_predict = pt_wc.fma(tx, vt_wc, new Vector3d());
         Vector3dc pb = new Vector3d(ballisticFunction.apply(tx)).add(ps_wc, new Vector3d());
         Vector3dc delta = pt_predict.sub(pb, new Vector3d());
         return new double[]{delta.x(), delta.y(), delta.z()};
      };
      DoubleFunction projector = tx -> Math.max(0.01, tx);
      OneNumericResult optimization = Optimizers.levenbergMarquardt(lossFunction, projector, 0.0, maxIter, x0, tol, lambda, h);
      if (!optimization.status().equals("valid")) {
         return new Vector3dcAndDoubleResult(new Vector3d(), 0.0, optimization.status());
      } else {
         double t = optimization.value();
         double[] loss = lossFunction.apply(t);
         return new Vector3dcAndDoubleResult(new Vector3d(loss), t, "valid");
      }
   }

   public static double[] standardBallistic(double xz_flat, double c, double g, double v_y, double v_xz) {
      double t = StandardBallisticUtils.flatTime(v_xz, xz_flat, c);
      double y = StandardBallisticUtils.dropDistance(t, v_y, c, g);
      return new double[]{t, y};
   }

   public static Vector3dc standardBallistic(double t, double c, double g, Vector3dc v0) {
      return new Vector3d(standardBallisticArray(t, c, g, v0));
   }

   public static double[] standardBallisticArray(double t, double c, double g, Vector3dc v0) {
      double x = StandardBallisticUtils.flatDistance(v0.x(), t, c);
      double z = StandardBallisticUtils.flatDistance(v0.z(), t, c);
      double y = StandardBallisticUtils.dropDistance(t, v0.y(), c, g);
      return new double[]{x, y, z};
   }

   public static Vector3d toView(double yaw, double pitch) {
      return new Vector3d(Math.cos(pitch) * Math.sin(yaw), Math.sin(pitch), Math.cos(pitch) * Math.cos(yaw));
   }

   public static double[] fastStandardLoss(Vector3dc vb, Vector3dc ps_wc, Vector3dc pt_wc, double c, double g) {
      Vector3dc rel = pt_wc.sub(ps_wc, new Vector3d());
      double dxz = lengthXZ(rel);
      double vxz = lengthXZ(vb);
      Vector2dc vxz_norm = Math.abs(vxz) < 1.0E-10 ? new Vector2d() : new Vector2d(vb.x(), vb.z()).div(vxz);
      double[] t_n_y = standardBallistic(dxz, c, g, vb.y(), vxz);
      double t = t_n_y[0];
      double y = t_n_y[1];
      Vector3dc pb = new Vector3d(ps_wc).add(dxz * vxz_norm.x(), y, dxz * vxz_norm.y());
      Vector3dc pt = new Vector3d(pt_wc);
      Vector3dc delta = pt.sub(pb, new Vector3d());
      return new double[]{delta.x(), delta.y(), delta.z(), t};
   }

   public static Result<Vector3dc> fastBallisticLoss(
      Function<Double, Vector3dc> ballisticFunction, Vector3dc ps_wc, Vector3dc pt_wc, Vector3dc vt_wc, int maxIter, double x0, double tol, double h
   ) {
      Vector3dc rel = pt_wc.sub(ps_wc, new Vector3d());
      double dxz = lengthXZ(rel);
      Function<Double, Double> t2dxzFunction = tx -> lengthXZ(ballisticFunction.apply(tx)) - dxz;
      FsolveResult res = Optimizers.fsolve(t2dxzFunction, tol, x0, h, maxIter);
      if (res.loss() > tol) {
         return new Vector3dResult(new Vector3d(), "fail to coverage");
      } else {
         double t = res.value();
         Vector3dc delta = ballisticFunction.apply(t);
         Vector3dc pb = new Vector3d(ps_wc).add(delta);
         Vector3dc pt = new Vector3d(pt_wc).fma(t, vt_wc);
         return new Vector3dResult(pt.sub(pb, new Vector3d()), "valid");
      }
   }

   public static double lengthXZ(Vector3dc v) {
      return Math.sqrt(v.x() * v.x() + v.z() * v.z());
   }

   public static Vector3dcAndDoubleResult ballisticLoss(
      DoubleFunction13 ballisticFunction,
      Vector3dc ps_wc,
      Vector3dc pt_wc,
      Vector3dc vt_wc,
      int maxIter,
      double x0,
      double tol,
      double alpha,
      double beta,
      double h
   ) {
      DoubleFunction13 lossFunction = tx -> {
         Vector3dc pt_predict = pt_wc.fma(tx, vt_wc, new Vector3d());
         Vector3dc pb = new Vector3d(ballisticFunction.apply(tx)).add(ps_wc, new Vector3d());
         Vector3dc delta = pt_predict.sub(pb, new Vector3d());
         return new double[]{delta.x(), delta.y(), delta.z()};
      };
      DoubleFunction lossSquare = tx -> {
         double[] delta = lossFunction.apply(tx);
         return delta[0] * delta[0] + delta[1] * delta[1] + delta[2] * delta[2];
      };
      OneNumericResult optimization = Optimizers.grad(lossSquare, Math::abs, 0.0, maxIter, x0, tol, alpha, beta, h);
      if (!optimization.status().equals("valid")) {
         return new Vector3dcAndDoubleResult(new Vector3d(), 0.0, optimization.status());
      } else {
         double t = optimization.value();
         double[] loss = lossFunction.apply(t);
         return new Vector3dcAndDoubleResult(new Vector3d(loss), t, "valid");
      }
   }
}
