package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.motor.AbstractDynamicMotor;
import com.verr1.controlcraft.utils.CCUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3dc;

public class DynamicMotorPeripheral extends AbstractAttachedPeripheral<AbstractDynamicMotor> {
   public DynamicMotorPeripheral(AbstractDynamicMotor servoMotorBlockEntity) {
      super(servoMotorBlockEntity);
   }

   @Override
   public String getType() {
      return "servo";
   }

   @Override
   public boolean equals(@Nullable IPeripheral iPeripheral) {
      return iPeripheral instanceof DynamicMotorPeripheral p ? this.getTarget().m_58899_() == p.getTarget().m_58899_() : false;
   }

   @LuaFunction
   public void setPID(double p, double i, double d) {
      this.getTarget().getController().setPID(p, i, d);
   }

   @LuaFunction
   public void setTargetValue(double angle) {
      this.getTarget().getController().setTarget(angle);
   }

   @LuaFunction
   public final double getTargetValue() {
      return this.getTarget().getController().getTarget();
   }

   @LuaFunction
   public final Map<String, Map<String, Object>> getPhysics() {
      Map<String, Object> own = this.getTarget().readSelf().toLua();
      Map<String, Object> asm = this.getTarget().readComp().toLua();
      return Map.of("servomotor", own, "companion", asm);
   }

   @LuaFunction
   public final double getAngle() {
      return this.getTarget().getServoAngle();
   }

   @LuaFunction
   public final double getAngularVelocity() {
      return this.getTarget().getServoAngularVelocity();
   }

   @LuaFunction
   public final double getCurrentValue() {
      return this.getTarget().getController().getValue();
   }

   @LuaFunction
   public final List<List<Double>> getRelative() {
      Matrix3dc own = this.getTarget().readSelf().rotationMatrix();
      Matrix3dc asm = this.getTarget().readComp().rotationMatrix();
      return CCUtils.dumpMat3(VSMathUtils.get_yc2xc(own, asm));
   }

   @LuaFunction
   public final void setOutputTorque(double scale) {
      this.getTarget().setOutputTorque(scale);
   }

   @LuaFunction
   public final void setIsAdjustingAngle(boolean isAdjustingAngle) {
      this.getTarget().setMode(isAdjustingAngle);
   }

   @LuaFunction(
      mainThread = true
   )
   public final void lock() {
      this.getTarget().tryLock();
   }

   @LuaFunction(
      mainThread = true
   )
   public final void unlock() {
      this.getTarget().tryUnlock();
   }

   @LuaFunction
   public final boolean isLocked() {
      return this.getTarget().isLocked();
   }
}
