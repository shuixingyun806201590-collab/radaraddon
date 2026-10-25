package com.verr1.taov.foundation.ai.naval._old;

import com.verr1.taov.blocks.cannon_control.big_cannon.TargetStatus;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.naval.v1.INavalCruiseContext;
import com.verr1.taov.foundation.ai.pathing.astart.AstarCoroutineV1;
import com.verr1.taov.foundation.ai.pathing.astart.IAstarCoroutine;
import com.verr1.taov.foundation.ai.pathing.data.AstarResultV1;
import com.verr1.taov.unstable.ai.core.Address;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import com.verr1.taov.unstable.pathing.path.IPath;
import org.joml.Vector3dc;

public class RandPathAction extends Action {
   public static final Address<IPath> LATEST_PATH = new Address<>("naval.rand_path.latest_path", IPath.class);
   public static final Address<IAstarCoroutine> AS_STATE = new Address<>("naval.rand_path.search_state", IAstarCoroutine.class);
   public static final int AS_MAX_SEARCH_GRIDS = 2048;
   public static final int AS_MAX_SEARCH_EPOC = 64;
   final INavalCruiseContext context;

   public RandPathAction(INavalCruiseContext context) {
      this.context = context;
   }

   @Override
   protected Status perform(Blackboard blackboard) {
      Vector3dc selfPosition = this.context.position();
      INonNullAITarget target = this.context.target();
      if (target.status() == TargetStatus.NO_TARGET) {
         return Status.SUCCESS;
      } else {
         Vector3dc targetPosition = target.position();
         int gs = 4;
         int yLevel = (int)(selfPosition.y() + 2.0);
         IAstarCoroutine coroutine = blackboard.computeIfAbsent(
            AS_STATE,
            () -> AstarCoroutineV1.create(this.context.cachedWorld(), gs, (int)this.context.clearanceInflate(), (int)this.context.depthTolerant())
                  .startSearch(selfPosition.x(), selfPosition.z(), targetPosition.x(), targetPosition.z())
         );
         AstarResultV1 result = coroutine.resume(64);
         if (coroutine.count() > 32) {
            blackboard.remove(AS_STATE);
            return Status.FAILURE;
         } else if (result.status() == com.verr1.taov.foundation.ai.pathing.astart.Status.IN_PROGRESS) {
            return Status.RUNNING;
         } else if (!result.found()) {
            blackboard.remove(AS_STATE);
            return Status.FAILURE;
         } else {
            IPath path = result.toPathOrThrow(gs, yLevel);
            blackboard.set(LATEST_PATH, path);
            blackboard.remove(AS_STATE);
            return Status.SUCCESS;
         }
      }
   }
}
