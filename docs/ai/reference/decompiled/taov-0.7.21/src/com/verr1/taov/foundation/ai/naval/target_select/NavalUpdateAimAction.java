package com.verr1.taov.foundation.ai.naval.target_select;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.TaovMod;
import com.verr1.taov.foundation.ai.collision.CollisionTTC;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.naval.INavalAwareness;
import com.verr1.taov.foundation.ai.context.naval.INavalControlContext;
import com.verr1.taov.foundation.ai.context.naval.INavalParams;
import com.verr1.taov.foundation.ai.naval.NavalAddresses;
import com.verr1.taov.foundation.ai.naval.low_level.CollideContext2d;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import java.awt.Color;
import java.util.Objects;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class NavalUpdateAimAction extends Action {
   private final INavalControlContext control;
   private final INavalAwareness awareness;
   private final INavalParams params;

   public NavalUpdateAimAction(INavalControlContext control, INavalAwareness awareness, INavalParams params) {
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
      Vector3dc rt = pt.sub(ps, new Vector3d());
      Vector3dc rel_aim = (Vector3dc)blackboard.computeIfAbsent(NavalAddresses.AIM_REL, Vector3d::new);
      double d_safe = this.params.safeCollideDistance();
      double radius = this.params.cruiseMaxVelocity() / this.params.cruiseMaxAngularVelocity();
      Vector3dc p_aim = pt.add(rel_aim, new Vector3d());
      Vector3dc r_aim = p_aim.sub(ps, new Vector3d());
      if (p_aim.distance(ps) < Math.max(30.0, radius)) {
         TaovMod.LOGGER.debug("arrive, select next");
         return Status.FAILURE;
      } else {
         Vector3dc r_aim_norm = MathUtils.safeNormalize(r_aim, hs);
         double travel = r_aim.length();
         double[] minDT = CollisionTTC.minDT(r_aim_norm.negate(new Vector3d()), rt);
         double tc = Math.max(0.0, Math.min(minDT[1], travel));
         double dAtClosest = new Vector3d(rt).fma(-tc, r_aim_norm).length();
         double rejectDistance = Math.min(this.params.minDistanceToTarget(), rt.length());
         if (dAtClosest < rejectDistance) {
            TaovMod.LOGGER.debug("should reselect since may be too close: {}", rel_aim);
            return this.failure(blackboard);
         } else {
            double d_collide = CollideContext2d.collideDistance(
               this.awareness.cachedWorld(), ps, r_aim_norm, d_safe, this.params.clearanceInflate(), this.params.depthTolerant()
            );
            if (d_collide < d_safe - 1.0) {
               TaovMod.LOGGER.debug("should reselect since d_collide is small: {}", d_collide);
               return this.failure(blackboard);
            } else {
               Vector3d drive = p_aim.sub(ps, new Vector3d()).setComponent(1, 0.0);
               blackboard.set(NavalAddresses.AIM, drive);
               TaovDebugUtils.safeRenderBox(p_aim, 20.0, Objects.hash(this, 1337), Color.WHITE, 1);
               return Status.SUCCESS;
            }
         }
      }
   }

   protected Status failure(Blackboard blackboard) {
      blackboard.set(NavalAddresses.AIM, new Vector3d());
      return Status.FAILURE;
   }
}
