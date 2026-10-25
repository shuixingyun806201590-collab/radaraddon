package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.flap.CompactFlapBlockEntity;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import org.jetbrains.annotations.Nullable;

public class CompactFlapPeripheral extends AbstractAttachedPeripheral<CompactFlapBlockEntity> {
   public CompactFlapPeripheral(CompactFlapBlockEntity flapBearingBlockEntity) {
      super(flapBearingBlockEntity);
   }

   @Override
   public boolean equals(@Nullable IPeripheral iPeripheral) {
      return iPeripheral instanceof CompactFlapPeripheral p ? this.getTarget().m_58899_() == p.getTarget().m_58899_() : false;
   }

   @Override
   public String getType() {
      return "compact_flap";
   }

   @LuaFunction
   public final double getAngle() {
      return this.getTarget().angle.read();
   }

   @LuaFunction
   public final void setAngle(double angle) {
      this.getTarget().setAngle(angle);
   }

   @LuaFunction
   public final double getTilt() {
      return this.getTarget().tilt();
   }

   @LuaFunction
   public final void setTilt(double tilt) {
      this.getTarget().setTilt(tilt);
   }
}
