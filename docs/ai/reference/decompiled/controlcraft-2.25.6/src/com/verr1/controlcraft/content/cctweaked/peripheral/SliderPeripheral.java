package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.slider.DynamicSliderBlockEntity;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

public class SliderPeripheral extends AbstractAttachedPeripheral<DynamicSliderBlockEntity> {
   public SliderPeripheral(DynamicSliderBlockEntity slider) {
      super(slider);
   }

   @Override
   public String getType() {
      return "slider";
   }

   @Override
   public boolean equals(@Nullable IPeripheral iPeripheral) {
      return iPeripheral instanceof SliderPeripheral p ? this.getTarget().m_58899_() == p.getTarget().m_58899_() : false;
   }

   @LuaFunction
   public final void setOutputForce(double scale) {
      this.getTarget().setOutputForce(scale);
   }

   @LuaFunction
   public final void setPID(double p, double i, double d) {
      this.getTarget().getController().setPID(p, i, d);
   }

   @LuaFunction
   public final double getDistance() {
      return this.getTarget().getSlideDistance();
   }

   @LuaFunction
   public final double getCurrentValue() {
      return this.getTarget().getController().getValue();
   }

   @LuaFunction
   public final double getTargetValue() {
      return this.getTarget().getController().getTarget();
   }

   @LuaFunction
   public final void setTargetValue(double target) {
      this.getTarget().getController().setTarget(target);
   }

   @LuaFunction
   public final Map<String, Map<String, Object>> getPhysics() {
      Map<String, Object> own = this.getTarget().readSelf().toLua();
      Map<String, Object> asm = this.getTarget().readComp().toLua();
      return Map.of("slider", own, "companion", asm);
   }

   @LuaFunction
   public final void lock() {
      this.getTarget().tryLock();
   }

   @LuaFunction
   public final void unlock() {
      this.getTarget().tryUnlock();
   }

   @LuaFunction
   public final boolean isLocked() {
      return this.getTarget().isLocked();
   }
}
