package com.verr1.taov.blocks.rocket_rack.hellfire;

import java.util.Optional;
import org.joml.Vector3dc;

public interface LockProvider {
   long lockedShip();

   Optional<Vector3dc> actualLock();

   Optional<Vector3dc> computeLock();

   Vector3dc lockVelocity();

   float coneRate();

   double inaccurate();
}
