package com.verr1.taov.foundation.ai.context.air;

import org.joml.Vector3dc;

public interface IAirControlContext {
   void setManual(boolean var1);

   void overrideTargetDirection(Vector3dc var1);

   void overrideTargetDirectionX(double var1);

   void overrideTargetDirectionY(double var1);

   void overrideTargetDirectionZ(double var1);

   void rollManual(double var1);

   void yawManual(double var1);

   void pitchManual(double var1);

   void setSpeed(double var1);

   Vector3dc currentDirection();
}
