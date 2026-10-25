package com.verr1.controlcraft.content.links.computer.lua.libs;

import com.verr1.controlcraft.content.links.computer.lua.IComputerServerContext;
import com.verr1.controlcraft.foundation.cimulink.game.PlantDiscoveryEntry;
import com.verr1.controlcraft.utils.ConstraintClusterBusResolver;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.ZeroArgFunction;

public class ServerPlantLib extends TwoArgFunction {
   private final IComputerServerContext context;

   public ServerPlantLib(IComputerServerContext context) {
      this.context = context;
   }

   public LuaValue call(LuaValue modname, LuaValue env) {
      LuaValue library = tableOf();
      library.set("list", new ZeroArgFunction() {
         public LuaValue call() {
            return ServerPlantLib.this.entriesToLua(ConstraintClusterBusResolver.allPlants(ServerPlantLib.this.context.getShipOrGroundID()));
         }
      });
      library.set(
         "find",
         new OneArgFunction() {
            public LuaValue call(LuaValue key) {
               return ServerPlantLib.this.entriesToLua(
                  ConstraintClusterBusResolver.findPlants(ServerPlantLib.this.context.getShipOrGroundID(), key.checkjstring())
               );
            }
         }
      );
      env.set("Plants", library);
      return library;
   }

   private LuaValue entriesToLua(Stream<PlantDiscoveryEntry> entries) {
      LuaValue table = tableOf();
      int index = 1;

      for (PlantDiscoveryEntry entry : entries.toList()) {
         table.set(index++, this.entryToLua(entry));
      }

      return table;
   }

   private LuaValue entryToLua(PlantDiscoveryEntry entry) {
      LuaValue table = tableOf();
      table.set("key", LuaValue.valueOf(entry.typeKey()));
      table.set("type", LuaValue.valueOf(entry.typeKey()));
      table.set("name", LuaValue.valueOf(entry.name()));
      table.set("shipId", LuaValue.valueOf((double)entry.shipId()));
      table.set("dimension", LuaValue.valueOf(entry.position().dimensionID()));
      table.set("yard", this.blockPosToLua(entry.position().pos()));
      table.set("pos", this.blockPosToLua(entry.position().pos()));
      table.set("inputs", this.listToLua(entry.inputs()));
      table.set("outputs", this.listToLua(entry.outputs()));
      table.set("metadata", this.mapToLua(entry.metadata()));
      return table;
   }

   private LuaValue blockPosToLua(BlockPos pos) {
      LuaValue table = tableOf();
      table.set("x", LuaValue.valueOf(pos.m_123341_()));
      table.set("y", LuaValue.valueOf(pos.m_123342_()));
      table.set("z", LuaValue.valueOf(pos.m_123343_()));
      return table;
   }

   private LuaValue listToLua(Collection<?> values) {
      LuaValue table = tableOf();
      int index = 1;

      for (Object value : values) {
         table.set(index++, this.toLuaValue(value));
      }

      return table;
   }

   private LuaValue mapToLua(Map<?, ?> values) {
      LuaValue table = tableOf();
      values.forEach((key, value) -> {
         if (key != null) {
            table.set(key.toString(), this.toLuaValue(value));
         }
      });
      return table;
   }

   private LuaValue toLuaValue(Object value) {
      if (value == null) {
         return NIL;
      } else if (value instanceof LuaValue) {
         return (LuaValue)value;
      } else if (value instanceof Boolean bool) {
         return LuaValue.valueOf(bool);
      } else if (value instanceof Number number) {
         return LuaValue.valueOf(number.doubleValue());
      } else if (value instanceof CharSequence text) {
         return LuaValue.valueOf(text.toString());
      } else if (value instanceof Map<?, ?> map) {
         return this.mapToLua(map);
      } else if (value instanceof Collection<?> collection) {
         return this.listToLua(collection);
      } else {
         return value.getClass().isEnum() ? LuaValue.valueOf(((Enum)value).name().toLowerCase(Locale.ROOT)) : LuaValue.valueOf(value.toString());
      }
   }
}
