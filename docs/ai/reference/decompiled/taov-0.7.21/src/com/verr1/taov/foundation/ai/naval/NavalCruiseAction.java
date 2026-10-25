package com.verr1.taov.foundation.ai.naval;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.naval.INavalAwareness;
import com.verr1.taov.foundation.ai.context.naval.INavalControlContext;
import com.verr1.taov.foundation.ai.context.naval.INavalParams;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.util.TaovMathUtils;
import java.awt.Color;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class NavalCruiseAction extends Action {
   private final INavalControlContext control;
   private final INavalAwareness awareness;
   private final INavalParams params;

   public NavalCruiseAction(INavalControlContext control, INavalAwareness awareness, INavalParams params) {
      this.control = control;
      this.awareness = awareness;
      this.params = params;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      INonNullAITarget aiTarget = this.awareness.targeter().followTarget();
      Vector3dc pt = aiTarget.position();
      Vector3dc ps = this.awareness.currentPosition();
      Vector3dc rel = (Vector3dc)blackboard.computeIfAbsent(NavalAddresses.AIM, () -> pt.sub(ps, new Vector3d()).setComponent(1, 0.0));
      if (rel.length() > 0.1) {
         Vector3dc head = this.awareness.currentFrontXZ();
         Vector3dc rel_1 = TaovMathUtils.rotateAlign(head, rel, Math.toRadians(180.0));
         Vector3dc cls = this.awareness.collisionAvoidanceControl();
         blackboard.set(NavalAddresses.CLS, new Vector3d(cls));
         double cas = MathUtils.clamp(cls.length() / 2.0, 1.0);
         Vector3dc lerp = TaovMathUtils.rotateAlign(rel_1, cls, Math.toRadians(120.0) * cas);
         TaovDebugUtils.safeRenderLine(ps, ps.fma(20.0, lerp, new Vector3d()), 3.0, this, Color.GRAY);
         blackboard.set(NavalAddresses.DRIVE, new Vector3d(lerp));
      } else {
         blackboard.set(NavalAddresses.DRIVE, new Vector3d());
      }

      return Status.RUNNING;
   }
}
