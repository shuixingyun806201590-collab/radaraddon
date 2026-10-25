package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.jet.JetBlockEntity;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import org.jetbrains.annotations.Nullable;

public class JetPeripheral extends AbstractAttachedPeripheral<JetBlockEntity> {
   public JetPeripheral(JetBlockEntity jet) {
      super(jet);
   }

   @Override
   public String getType() {
      return "attacker";
   }

   @Override
   public boolean equals(@Nullable IPeripheral iPeripheral) {
      return iPeripheral instanceof JetPeripheral p ? this.getTarget().m_58899_() == p.getTarget().m_58899_() : false;
   }

   @LuaFunction
   public final void setOutputThrust(double thrust) {
      this.getTarget().thrust.write(thrust);
   }

   @LuaFunction
   public final void setHorizontalTilt(double angle) {
      this.getTarget().horizontalAngle.write(angle);
   }

   @LuaFunction
   public final void setVerticalTilt(double angle) {
      this.getTarget().verticalAngle.write(angle);
   }
}
