package com.verr1.taov.foundation.ai.pathing.dwa.flat;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.ai.pathing.dwa.DwaCompositeResult;
import com.verr1.taov.foundation.ai.pathing.dwa.DwaPredictLineResult;
import com.verr1.taov.foundation.ai.pathing.dwa.IDwaResult;
import com.verr1.taov.util.TaovAIUtils;
import com.verr1.taov.util.TaovMinecraftUtils;
import java.util.ArrayList;
import java.util.List;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3i;

public class DwaFlatPredictor {
   public static IDwaResult predictLine(
      Vector3dc position,
      Vector3dc heading,
      double t_predict,
      double ts,
      double v,
      double w,
      double vl,
      double wl,
      double av,
      double ap,
      double avm,
      double apm,
      double coupled
   ) {
      return predictLine(position, heading, 0.0, 0.0, t_predict, ts, v, w, vl, wl, av, ap, avm, apm, coupled);
   }

   public static IDwaResult predictLine(
      Vector3dc position,
      Vector3dc heading,
      double frontalDist,
      double sideDist,
      double t_predict,
      double ts,
      double v,
      double w,
      double vl,
      double wl,
      double av,
      double ap,
      double avm,
      double apm,
      double coupled
   ) {
      int steps = (int)(t_predict / ts);
      List<Vector3i> predictedPath = new ArrayList<>();
      Vector3d currentPosition = new Vector3d(position);
      Vector3d currentDirection = new Vector3d(heading);

      for (int i = 0; i < steps; i++) {
         vl += MathUtils.clamp(av * (v - vl), avm) * ts;
         wl += MathUtils.clamp(ap * (w - wl), apm) * ts;
         double w_couple = TaovMinecraftUtils.computeCoupled(vl, wl, coupled);
         currentDirection.rotateY(w_couple * ts).normalize();
         Vector3d newVd = new Vector3d(currentDirection).mul(vl * ts);
         currentPosition.add(newVd);
         Vector3dc leftOffset = new Vector3d(currentDirection).cross(new Vector3d(0.0, -1.0, 0.0)).normalize().mul(sideDist);
         Vector3dc headPosition = new Vector3d(currentDirection).mul(frontalDist).add(leftOffset).add(currentPosition);
         Vector3i newV = TaovAIUtils.clampToBlock(headPosition);
         if (predictedPath.isEmpty() || !newV.equals(predictedPath.get(predictedPath.size() - 1))) {
            predictedPath.add(newV);
         }
      }

      return new DwaPredictLineResult(predictedPath, new Vector3d(heading), currentDirection, new Vector3d(position), currentPosition);
   }

   public static IDwaResult predict(
      Vector3dc position,
      Vector3dc heading,
      double frontalDist,
      double sideDist,
      double t_predict,
      double ts,
      double v,
      double w,
      double vl,
      double wl,
      double av,
      double ap,
      double avm,
      double apm,
      double coupled
   ) {
      IDwaResult resultHeadL = predictLine(position, heading, -frontalDist, -sideDist, t_predict, ts, v, w, vl, wl, av, ap, avm, apm, coupled);
      IDwaResult resultTailL = predictLine(position, heading, frontalDist, -sideDist, t_predict, ts, v, w, vl, wl, av, ap, avm, apm, coupled);
      IDwaResult resultHeadR = predictLine(position, heading, -frontalDist, sideDist, t_predict, ts, v, w, vl, wl, av, ap, avm, apm, coupled);
      IDwaResult resultTailR = predictLine(position, heading, frontalDist, sideDist, t_predict, ts, v, w, vl, wl, av, ap, avm, apm, coupled);
      return DwaCompositeResult.of(resultHeadL, resultTailL, resultHeadR, resultTailR);
   }

   public static IDwaResult predict(
      Vector3dc position,
      Vector3dc heading,
      double frontalDist,
      double t_predict,
      double ts,
      double v,
      double w,
      double vl,
      double wl,
      double av,
      double ap,
      double avm,
      double apm,
      double coupled,
      int samples,
      double sideExpansion
   ) {
      if (samples <= 1) {
         return predictLine(position, heading, frontalDist, 0.0, t_predict, ts, v, w, vl, wl, av, ap, avm, apm, coupled);
      } else {
         List<IDwaResult> results = new ArrayList<>();

         for (int i = 0; i < samples; i++) {
            double mid = (double)(samples - 1) / 2.0;
            double sideRatio = ((double)i - mid) / mid;
            double sideDist = sideRatio * sideExpansion;
            results.add(predictLine(position, heading, frontalDist, sideDist, t_predict, ts, v, w, vl, wl, av, ap, avm, apm, coupled));
         }

         return DwaCompositeResult.of(results.toArray(new IDwaResult[0]));
      }
   }
}
