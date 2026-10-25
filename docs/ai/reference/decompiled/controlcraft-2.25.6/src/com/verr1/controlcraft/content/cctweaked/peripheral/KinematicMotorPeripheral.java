package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.motor.AbstractKinematicMotor;
import com.verr1.controlcraft.utils.CCUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3dc;

public class KinematicMotorPeripheral extends AbstractAttachedPeripheral<AbstractKinematicMotor> {
   public KinematicMotorPeripheral(AbstractKinematicMotor servoMotorBlockEntity) {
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
   public void setTargetAngle(double angle) {
      this.getTarget().getController().setTarget(angle);
   }

   @LuaFunction
   public final double getTargetAngle() {
      return this.getTarget().getController().getTarget();
   }

   @LuaFunction
   public final double getControlTarget() {
      return this.getTarget().getController().getControlTarget();
   }

   @LuaFunction
   public final void setControlTarget(double target) {
      this.getTarget().getController().setControlTarget(target);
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
   public final List<List<Double>> getRelative() {
      Matrix3dc own = this.getTarget().readSelf().rotationMatrix();
      Matrix3dc asm = this.getTarget().readComp().rotationMatrix();
      return CCUtils.dumpMat3(VSMathUtils.get_yc2xc(own, asm));
   }

   @LuaFunction
   public final void setIsForcingAngle(boolean isAdjustingAngle) {
      this.getTarget().setMode(isAdjustingAngle);
   }
}
