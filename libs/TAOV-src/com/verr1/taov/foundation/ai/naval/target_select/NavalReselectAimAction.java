package com.verr1.taov.foundation.ai.naval.target_select;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.ai.collision.CollisionTTC;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.naval.INavalAwareness;
import com.verr1.taov.foundation.ai.context.naval.INavalControlContext;
import com.verr1.taov.foundation.ai.context.naval.INavalParams;
import com.verr1.taov.foundation.ai.naval.NavalAddresses;
import com.verr1.taov.foundation.ai.naval.low_level.CollideContext2d;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.util.TaovMathUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class NavalReselectAimAction extends Action {
   private final INavalControlContext control;
   private final INavalAwareness awareness;
   private final INavalParams params;

   public NavalReselectAimAction(INavalControlContext control, INavalAwareness awareness, INavalParams params) {
      this.control = control;
      this.awareness = awareness;
      this.params = params;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      INonNullAITarget aiTarget = this.awareness.targeter().followTarget();
      Vector3dc ps = this.awareness.currentPosition();
      Vector3dc vs = this.awareness.currentVelocityXZ();
      Vector3dc hs = this.awareness.currentFrontXZ();
      Vector3dc pt = new Vector3d(aiTarget.position()).setComponent(1, ps.y());
      Vector3dc vt = aiTarget.velocity();
      Vector3dc rel_xz = pt.sub(ps, new Vector3d()).setComponent(1, 0.0);
      Vector3dc rel_dir_xz = MathUtils.safeNormalize(rel_xz, new Vector3d(0.0, 0.0, 1.0));
      Vector3dc cls = (Vector3dc)blackboard.computeIfAbsent(NavalAddresses.CLS, Vector3d::new);
      double cas = cls.length();
      Vector3dc v_lerp = TaovMathUtils.rotateAlign(vt, cls, Math.toRadians(120.0) * cas);
      double rm = this.params.minDistanceToTarget();
      double d_collide = this.params.safeCollideDistance();
      double samples = 12.0;

      for (double r0 = this.params.tryMinDistanceToTarget(); r0 < this.params.tryMaxDistanceToTarget(); r0 += 50.0) {
         List<Vector3dc> candidates = new ArrayList<>();

         for (int i = 0; (double)i < samples; i++) {
            double rot = Math.toRadians(360.0 / samples * (double)i);
            Vector3dc dir_s = rel_dir_xz.rotateY(rot, new Vector3d()).normalize();
            Vector3dc p_sample = pt.fma(r0, dir_s, new Vector3d());
            Vector3dc dir_sample = p_sample.sub(ps, new Vector3d()).setComponent(1, 0.0);
            Vector3dc dir_sample_norm = MathUtils.safeNormalize(dir_sample, new Vector3d(0.0, 0.0, 1.0));
            Vector3dc rt = pt.sub(ps, new Vector3d());
            double travel = dir_sample.length();
            double[] minDT = CollisionTTC.minDT(dir_sample_norm.negate(new Vector3d()), rt);
            double tc = Math.max(0.0, Math.min(minDT[1], travel));
            double dAtClosest = new Vector3d(rt).fma(-tc, dir_sample_norm).length();
            if (!(dAtClosest < Math.min(rm, rt.length())) && !(p_sample.distance(ps) < 50.0)) {
               double collideDist = CollideContext2d.collideDistance(
                  this.awareness.cachedWorld(), ps, dir_sample_norm, d_collide, this.params.clearanceInflate(), this.params.depthTolerant()
               );
               if (!(collideDist < d_collide - 1.0)) {
                  Vector3dc rel_t = p_sample.sub(pt, new Vector3d());
                  candidates.add(rel_t);
               }
            }
         }

         Optional<Vector3dc> best = candidates.stream().min(Comparator.comparingDouble(sample -> {
            Vector3dc p_samplex = pt.add(sample, new Vector3d());
            Vector3dc rel = p_samplex.sub(ps, new Vector3d());
            return rel.angle(v_lerp);
         }));
         if (best.isPresent()) {
            blackboard.set(NavalAddresses.AIM_REL, new Vector3d(best.get()));
            return Status.SUCCESS;
         }
      }

      return Status.FAILURE;
   }
}
