package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.kinetic.resistor.KineticResistorBlockEntity;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import org.jetbrains.annotations.Nullable;

public class KineticResistorPeripheral extends AbstractAttachedPeripheral<KineticResistorBlockEntity> {
   public KineticResistorPeripheral(KineticResistorBlockEntity target) {
      super(target);
   }

   @Override
   public String getType() {
      return "resistor";
   }

   @Override
   public boolean equals(@Nullable IPeripheral iPeripheral) {
      return iPeripheral instanceof KineticResistorPeripheral p ? this.getTarget().m_58899_() == p.getTarget().m_58899_() : false;
   }

   @LuaFunction
   public final double getRatio() {
      return this.getTarget().ratio();
   }

   @LuaFunction(
      mainThread = true
   )
   public final void setRatio(double ratio) {
      this.getTarget().setRatio(ratio);
   }
}
