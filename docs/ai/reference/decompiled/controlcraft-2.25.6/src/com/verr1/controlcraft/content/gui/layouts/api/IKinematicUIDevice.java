package com.verr1.controlcraft.content.gui.layouts.api;

import com.verr1.controlcraft.foundation.data.control.KinematicController;
import com.verr1.controlcraft.foundation.type.descriptive.TargetMode;
import org.joml.Vector3dc;

public interface IKinematicUIDevice {
   KinematicController getController();

   TargetMode getTargetMode();

   void setTargetMode(TargetMode var1);

   double getCompliance();

   void setCompliance(double var1);

   Vector3dc getSelfOffset();

   Vector3dc getCompOffset();

   void setSelfOffset(Vector3dc var1);

   void setCompOffset(Vector3dc var1);
}
