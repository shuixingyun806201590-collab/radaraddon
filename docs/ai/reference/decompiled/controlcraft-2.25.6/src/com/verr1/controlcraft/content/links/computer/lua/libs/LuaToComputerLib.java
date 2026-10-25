package com.verr1.controlcraft.content.links.computer.lua.libs;

import com.verr1.controlcraft.content.links.computer.ComputerBlockEntity;
import com.verr1.controlcraft.content.valkyrienskies.attachments.CimulinkPorts;
import com.verr1.controlcraft.foundation.cimulink.core.api.IWorldAccess;
import java.util.List;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.lib.ThreeArgFunction;
import org.luaj.vm2.lib.TwoArgFunction;
import org.valkyrienskies.core.api.ships.LoadedServerShip;

public class LuaToComputerLib extends TwoArgFunction {
   private final IWorldAccess worldAccess;

   public LuaToComputerLib(IWorldAccess worldAccess) {
      this.worldAccess = worldAccess;
   }

   public LuaValue call(LuaValue modname, LuaValue env) {
      LuaValue library = tableOf();
      library.set("set", new ThreeArgFunction() {
         public LuaValue call(LuaValue computerName, LuaValue key, LuaValue value) {
            String targetComputerName = computerName.checkjstring();
            String targetKey = key.checkjstring();
            double targetValue = value.checkdouble();
            LuaToComputerLib.this.findComputers(targetComputerName).forEach(computer -> computer.setLuaValue(targetKey, targetValue));
            return NIL;
         }
      });
      library.set("isPresent", new TwoArgFunction() {
         public LuaValue call(LuaValue computerName, LuaValue key) {
            String targetComputerName = computerName.checkjstring();
            String targetKey = key.checkjstring();
            return LuaValue.valueOf(LuaToComputerLib.this.findComputers(targetComputerName).stream().anyMatch(computer -> computer.hasLuaValue(targetKey)));
         }
      });
      library.set("clear", new TwoArgFunction() {
         public LuaValue call(LuaValue computerName, LuaValue key) {
            String targetComputerName = computerName.checkjstring();
            String targetKey = key.checkjstring();
            LuaToComputerLib.this.findComputers(targetComputerName).forEach(computer -> computer.clearLuaValue(targetKey));
            return NIL;
         }
      });
      library.set("get", new TwoArgFunction() {
         public LuaValue call(LuaValue computerName, LuaValue key) {
            String targetComputerName = computerName.checkjstring();
            String targetKey = key.checkjstring();

            for (ComputerBlockEntity computer : LuaToComputerLib.this.findComputers(targetComputerName)) {
               Double value = computer.getLuaValue(targetKey);
               if (value != null) {
                  return LuaValue.valueOf(value);
               }
            }

            return NIL;
         }
      });
      env.set("LuaToComputer", library);
      return library;
   }

   private List<ComputerBlockEntity> findComputers(String deviceName) {
      LoadedServerShip ship = this.worldAccess.loadedServerShip();
      if (ship == null) {
         return List.of();
      } else {
         CimulinkPorts ports = CimulinkPorts.get(ship);
         return ports == null ? List.of() : ports.getComputersOf(deviceName);
      }
   }
}
