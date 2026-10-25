package com.verr1.taov.foundation.ai.context.naval;

import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;

public interface INavalTargeter {
   INonNullAITarget followTarget();

   void setTargetShip(ServerShip var1);

   void setWaypoint(Vector3dc var1);
}
