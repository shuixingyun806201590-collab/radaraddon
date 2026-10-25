package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.flap.FlapBearingBlockEntity;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import org.jetbrains.annotations.Nullable;

public class FlapBearingPeripheral extends AbstractAttachedPeripheral<FlapBearingBlockEntity> {
   public FlapBearingPeripheral(FlapBearingBlockEntity flapBearingBlockEntity) {
      super(flapBearingBlockEntity);
   }

   @Override
   public boolean equals(@Nullable IPeripheral iPeripheral) {
      return iPeripheral instanceof FlapBearingPeripheral p ? this.getTarget().m_58899_() == p.getTarget().m_58899_() : false;
   }

   @Override
   public String getType() {
      return "WingController";
   }

   @LuaFunction
   public final double getAngle() {
      return this.getTarget().getAngle();
   }

   @LuaFunction
   public final void assembleNextTick() {
      ControlCraftServer.SERVER_EXECUTOR.executeLater(() -> this.getTarget().assemble(), 1);
   }

   @LuaFunction
   public final void disassembleNextTick() {
      ControlCraftServer.SERVER_EXECUTOR.executeLater(() -> this.getTarget().disassemble(), 1);
   }

   @LuaFunction
   public final void setAngle(double angle) {
      this.getTarget().setAngle((float)angle);
   }
}
