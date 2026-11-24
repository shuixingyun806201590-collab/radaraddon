package com.verr1.taov.foundation.ai.naval.target_select;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.ai.collision.CollisionTTC;
import com.verr1.taov.foundation.ai.context.naval.INavalAwareness;
import com.verr1.taov.foundation.ai.context.naval.INavalControlContext;
import com.verr1.taov.foundation.ai.context.naval.INavalParams;
import com.verr1.taov.foundation.ai.naval.NavalAddresses;
import com.verr1.taov.foundation.ai.naval.low_level.CollideContext2d;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class NavalPatrolWanderAction extends Action {
   private static final int ATTEMPTS = 24;
   private final INavalControlContext control;
   private final INavalAwareness awareness;
   private final INavalParams params;

   public NavalPatrolWanderAction(INavalControlContext control, INavalAwareness awareness, INavalParams params) {
      this.control = control;
      this.awareness = awareness;
      this.params = params;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      Vector3d center = blackboard.get(NavalAddresses.PATROL_CENTER);
      if (center == null) {
         return Status.FAILURE;
      } else {
         Vector3dc ps = this.awareness.currentPosition();
         Vector3dc pt = new Vector3d(center).setComponent(1, ps.y());
         Vector3dc rt = pt.sub(ps, new Vector3d());
         double rm = this.params.minDistanceToTarget() * 0.5;
         double d_collide = this.params.safeCollideDistance();
         double rMin = this.params.tryMinDistanceToTarget();
         double rMax = rMin + 100.0;

         for (int i = 0; i < 24; i++) {
            double r0 = rMin + Math.random() * Math.max(0.0, rMax - rMin);
            double rot = Math.random() * Math.PI * 2.0;
            Vector3dc dir_s = new Vector3d(Math.cos(rot), 0.0, Math.sin(rot));
            Vector3dc p_sample = pt.fma(r0, dir_s, new Vector3d());
            Vector3dc dir_sample = p_sample.sub(ps, new Vector3d()).setComponent(1, 0.0);
            double travel = dir_sample.length();
            if (!(travel < 50.0)) {
               Vector3dc dir_norm = MathUtils.safeNormalize(dir_sample, new Vector3d(0.0, 0.0, 1.0));
               double[] minDT = CollisionTTC.minDT(dir_norm.negate(new Vector3d()), rt);
               double tc = Math.max(0.0, Math.min(minDT[1], travel));
               double dAtClosest = new Vector3d(rt).fma(-tc, dir_norm).length();
               if (!(dAtClosest < Math.min(rm, rt.length()))) {
                  double collideDist = CollideContext2d.collideDistance(
                     this.awareness.cachedWorld(), ps, dir_norm, d_collide, this.params.clearanceInflate(), this.params.depthTolerant()
                  );
                  if (!(collideDist < d_collide - 1.0)) {
                     blackboard.set(NavalAddresses.AIM_REL, p_sample.sub(pt, new Vector3d()));
                     return Status.SUCCESS;
                  }
               }
            }
         }

         return Status.FAILURE;
      }
   }
}
