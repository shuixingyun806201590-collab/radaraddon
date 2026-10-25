package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.propeller.PropellerControllerBlockEntity;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import org.jetbrains.annotations.Nullable;

public class PropellerControllerPeripheral extends AbstractAttachedPeripheral<PropellerControllerBlockEntity> {
   public PropellerControllerPeripheral(PropellerControllerBlockEntity controllerBlockEntity) {
      super(controllerBlockEntity);
   }

   @Override
   public String getType() {
      return "PropellerController";
   }

   @Override
   public boolean equals(@Nullable IPeripheral iPeripheral) {
      return iPeripheral instanceof PropellerControllerPeripheral p ? this.getTarget().m_58899_() == p.getTarget().m_58899_() : false;
   }

   @LuaFunction
   public final void setTargetSpeed(double speed) {
      this.getTarget().setTargetSpeed(speed);
   }

   @LuaFunction
   public final double getTargetSpeed() {
      return this.getTarget().getTargetSpeed();
   }
}
