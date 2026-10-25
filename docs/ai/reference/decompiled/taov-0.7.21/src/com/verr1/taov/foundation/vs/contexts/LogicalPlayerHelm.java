package com.verr1.taov.foundation.vs.contexts;

import com.verr1.taov.blocks.player_helm.PlayerHelmControlContext;
import com.verr1.taov.blocks.player_helm.PlayerHelmControlProperty;
import org.joml.Vector3dc;

public record LogicalPlayerHelm(
   Vector3dc direction,
   double thrust,
   double pivot,
   double maxThrust,
   double maxPivot,
   PlayerHelmControlContext controlContext,
   PlayerHelmControlProperty property
) {
}
