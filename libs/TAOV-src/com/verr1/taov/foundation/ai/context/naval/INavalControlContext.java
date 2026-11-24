package com.verr1.taov.foundation.ai.context.naval;

public interface INavalControlContext {
   void setThrust(double var1);

   void setRudder(double var1);

   double actualThrust();

   double actualRudder();

   double targetThrust();

   double targetRudder();
}
