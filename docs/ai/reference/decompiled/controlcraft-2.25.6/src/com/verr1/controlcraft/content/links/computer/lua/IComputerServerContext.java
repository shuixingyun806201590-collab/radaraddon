package com.verr1.controlcraft.content.links.computer.lua;

import com.verr1.controlcraft.content.links.computer.ComputerAuthoritySnapshot;
import com.verr1.controlcraft.content.links.computer.ComputerBusHandler;
import com.verr1.controlcraft.content.links.computer.ComputerNetworkHandler;
import java.util.UUID;
import org.luaj.vm2.LuaError;

public interface IComputerServerContext extends IComputerCommonContext {
   void onError(LuaError var1);

   ComputerBusHandler getCimulinkBus();

   ComputerNetworkHandler getNetworkHandler();

   boolean setForcedNetworkAuthority(UUID var1);

   boolean clearForcedNetworkAuthority();

   ComputerAuthoritySnapshot getServerNetworkAuthoritySnapshot();

   long getShipOrGroundID();

   long getComputerGameTick();
}
