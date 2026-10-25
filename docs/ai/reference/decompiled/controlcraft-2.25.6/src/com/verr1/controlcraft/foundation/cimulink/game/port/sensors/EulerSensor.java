package com.verr1.controlcraft.foundation.cimulink.game.port.sensors;

import com.verr1.controlcraft.content.links.sensor.SensorBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import java.util.List;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class EulerSensor extends NamedComponent {
   private final SensorBlockEntity sp;

   public EulerSensor(SensorBlockEntity sp) {
      super(List.of(), List.of("roll", "pitch", "roll"));
      this.sp = sp;
   }

   @Override
   public List<Integer> propagateTo(int inputIndex) {
      return List.of();
   }

   @Override
   public void onInputChange(Integer... inputIndexes) {
   }

   @Override
   public void onPositiveEdge() {
      Quaterniondc q = this.sp.getQuaternion();
      Vector3dc e = q.getEulerAnglesYXZ(new Vector3d());
      this.updateOutput(List.of(e.y(), e.x(), e.z()));
   }
}
