package com.verr1.controlcraft.foundation.cimulink.game.port.sensors;

import com.verr1.controlcraft.content.links.sensor.SensorBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import java.util.List;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class VelocitySensor extends NamedComponent implements ITransformable {
   private boolean transformToLocal = false;
   private final SensorBlockEntity sp;

   public VelocitySensor(SensorBlockEntity sp) {
      super(List.of(), List.of("vx", "vy", "vz"));
      this.sp = sp;
   }

   @Override
   public void setLocal(boolean transformToLocal) {
      this.transformToLocal = transformToLocal;
   }

   @Override
   public boolean local() {
      return this.transformToLocal;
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
      Matrix3dc transform = (Matrix3dc)(this.transformToLocal ? this.sp.getTw2s() : new Matrix3d());
      Vector3dc velocity = transform.transform(this.sp.getSensorVelocity(), new Vector3d());
      this.updateOutput(List.of(velocity.x(), velocity.y(), velocity.z()));
   }
}
