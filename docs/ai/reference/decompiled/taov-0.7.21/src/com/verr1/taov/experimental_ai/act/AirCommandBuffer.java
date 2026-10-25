package com.verr1.taov.experimental_ai.act;

import org.joml.Vector3d;
import org.joml.Vector3dc;

public class AirCommandBuffer {
   private Boolean manual;
   private Vector3d targetDirection;
   private Double speed;
   private Double yawOmega;
   private Double pitchOmega;
   private Double rollOmega;

   public void clear() {
      this.manual = null;
      this.targetDirection = null;
      this.speed = null;
      this.yawOmega = null;
      this.pitchOmega = null;
      this.rollOmega = null;
   }

   public AirCommandBuffer setManual(Boolean manual) {
      this.manual = manual;
      return this;
   }

   public AirCommandBuffer setTargetDirection(Vector3dc targetDirection) {
      this.targetDirection = targetDirection == null ? null : new Vector3d(targetDirection);
      return this;
   }

   public AirCommandBuffer setSpeed(Double speed) {
      this.speed = speed;
      return this;
   }

   public AirCommandBuffer setYawOmega(Double yawOmega) {
      this.yawOmega = yawOmega;
      return this;
   }

   public AirCommandBuffer setPitchOmega(Double pitchOmega) {
      this.pitchOmega = pitchOmega;
      return this;
   }

   public AirCommandBuffer setRollOmega(Double rollOmega) {
      this.rollOmega = rollOmega;
      return this;
   }

   public Boolean manual() {
      return this.manual;
   }

   public Vector3dc targetDirection() {
      return this.targetDirection;
   }

   public Double speed() {
      return this.speed;
   }

   public Double yawOmega() {
      return this.yawOmega;
   }

   public Double pitchOmega() {
      return this.pitchOmega;
   }

   public Double rollOmega() {
      return this.rollOmega;
   }
}
