package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.transmitter.PeripheralProxyBlockEntity;
import dan200.computercraft.api.lua.IArguments;
import dan200.computercraft.api.lua.ILuaContext;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.lua.MethodResult;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.concurrent.ExecutionException;
import org.jetbrains.annotations.Nullable;

public class TransmitterPeripheral extends AbstractAttachedPeripheral<PeripheralProxyBlockEntity> {
   public TransmitterPeripheral(PeripheralProxyBlockEntity peripheralProxyBlockEntity) {
      super(peripheralProxyBlockEntity);
   }

   @Override
   public boolean equals(@Nullable IPeripheral iPeripheral) {
      return iPeripheral instanceof TransmitterPeripheral p ? this.getTarget().m_58899_() == p.getTarget().m_58899_() : false;
   }

   @Override
   public String getType() {
      return "transmitter";
   }

   @LuaFunction
   public final MethodResult callRemote(IComputerAccess access, ILuaContext context, IArguments arguments) throws LuaException {
      String remoteName = arguments.getString(0);
      String methodName = arguments.getString(1);

      try {
         return this.getTarget().callRemote(access, context, remoteName, methodName, arguments.drop(2));
      } catch (ExecutionException var7) {
         ControlCraft.LOGGER.error("Error while calling remote method", var7);
         return MethodResult.of("Error while calling remote method");
      }
   }

   @LuaFunction
   public final MethodResult callRemoteAsync(IComputerAccess access, ILuaContext context, IArguments arguments) throws LuaException {
      String slotName = arguments.getString(0);
      String remoteName = arguments.getString(1);
      String methodName = arguments.getString(2);

      try {
         return this.getTarget().callRemoteAsync(access, context, slotName, remoteName, methodName, arguments.drop(3));
      } catch (ExecutionException var8) {
         ControlCraft.LOGGER.error("Error while calling remote method", var8);
         return MethodResult.of("Error while calling remote method");
      }
   }

   @LuaFunction
   public void setProtocol(long p) {
      this.getTarget().setProtocol(p);
   }
}
