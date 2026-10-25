package com.verr1.controlcraft.content.links.computer.lua.libs;

import com.verr1.controlcraft.content.links.computer.ComputerAuthoritySnapshot;
import com.verr1.controlcraft.content.links.computer.ComputerNetworkHandler;
import com.verr1.controlcraft.content.links.computer.lua.IComputerServerContext;
import com.verr1.controlcraft.content.links.computer.lua.LuaUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;
import org.luaj.vm2.lib.ZeroArgFunction;

public class ServerNetworkLib extends TwoArgFunction {
   private final IComputerServerContext context;
   private final ComputerNetworkHandler syncManager;

   public ServerNetworkLib(IComputerServerContext context) {
      this.context = context;
      this.syncManager = context.getNetworkHandler();
   }

   public LuaValue call(LuaValue modname, LuaValue env) {
      LuaTable root = new LuaTable();
      LuaTable state = this.buildStateLibrary();
      LuaTable event = this.buildEventLibrary();
      LuaTable authority = this.buildAuthorityLibrary();
      root.set("state", state);
      root.set("event", event);
      root.set("authority", authority);
      root.set("isDirty", new OneArgFunction() {
         public LuaValue call(LuaValue slot) {
            return LuaValue.valueOf(ServerNetworkLib.this.syncManager.isStateChanged(slot.checkjstring()));
         }
      });
      root.set("peek", new OneArgFunction() {
         public LuaValue call(LuaValue slot) {
            return LuaUtils.toLuaValue(ServerNetworkLib.this.syncManager.getState(slot.checkjstring()));
         }
      });
      root.set("retrieve", new OneArgFunction() {
         public LuaValue call(LuaValue slot) {
            return LuaUtils.toLuaValue(ServerNetworkLib.this.syncManager.consumeState(slot.checkjstring()));
         }
      });
      root.set("set", new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            String slot = args.arg1().checkjstring();
            LuaValue value = args.arg(2);
            if (value.isnil()) {
               ServerNetworkLib.this.syncManager.clearState(slot);
               return LuaValue.NONE;
            } else {
               ServerNetworkLib.this.syncManager.setState(slot, LuaUtils.toJavaValue(value));
               return LuaValue.NONE;
            }
         }
      });
      root.set("clear", new OneArgFunction() {
         public LuaValue call(LuaValue slot) {
            ServerNetworkLib.this.syncManager.clearState(slot.checkjstring());
            return NIL;
         }
      });
      root.set("touch", new OneArgFunction() {
         public LuaValue call(LuaValue slot) {
            return LuaValue.valueOf(ServerNetworkLib.this.syncManager.touchState(slot.checkjstring()));
         }
      });
      root.set("setAuthority", new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            return ServerNetworkLib.this.forceAuthority(args.arg1());
         }
      });
      root.set("clearAuthority", new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            return ServerNetworkLib.this.clearForcedAuthority();
         }
      });
      root.set("getAuthority", new ZeroArgFunction() {
         public LuaValue call() {
            return ServerNetworkLib.this.toLuaAuthority(ServerNetworkLib.this.context.getServerNetworkAuthoritySnapshot());
         }
      });
      env.set("Network", root);
      return root;
   }

   private LuaTable buildStateLibrary() {
      LuaTable state = new LuaTable();
      state.set("get", new OneArgFunction() {
         public LuaValue call(LuaValue key) {
            return LuaUtils.toLuaValue(ServerNetworkLib.this.syncManager.getState(key.checkjstring()));
         }
      });
      state.set("getMany", new OneArgFunction() {
         public LuaValue call(LuaValue keys) {
            LuaTable result = new LuaTable();

            for (String key : ServerNetworkLib.this.luaArrayToStrings(keys.checktable())) {
               result.set(key, LuaUtils.toLuaValue(ServerNetworkLib.this.syncManager.getState(key)));
            }

            return result;
         }
      });
      state.set("consume", new OneArgFunction() {
         public LuaValue call(LuaValue key) {
            return LuaUtils.toLuaValue(ServerNetworkLib.this.syncManager.consumeState(key.checkjstring()));
         }
      });
      state.set("changed", new OneArgFunction() {
         public LuaValue call(LuaValue key) {
            return LuaValue.valueOf(ServerNetworkLib.this.syncManager.isStateChanged(key.checkjstring()));
         }
      });
      state.set("revision", new OneArgFunction() {
         public LuaValue call(LuaValue key) {
            return ServerNetworkLib.this.luaLong(ServerNetworkLib.this.syncManager.getStateRevision(key.checkjstring()));
         }
      });
      state.set("set", new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            String key = args.arg1().checkjstring();
            LuaValue value = args.arg(2);
            if (value.isnil()) {
               throw new LuaError("Network.state.set does not accept nil; use Network.state.clear(key)");
            } else {
               ServerNetworkLib.this.syncManager.setState(key, LuaUtils.toJavaValue(value));
               return LuaValue.NONE;
            }
         }
      });
      state.set("setMany", new OneArgFunction() {
         public LuaValue call(LuaValue values) {
            LuaTable table = values.checktable();
            LuaValue key = NIL;

            while (true) {
               Varargs next = table.next(key);
               key = next.arg1();
               if (key.isnil()) {
                  return NIL;
               }

               ServerNetworkLib.this.syncManager.setState(ServerNetworkLib.this.luaKeyToString(key), LuaUtils.toJavaValue(table.get(key)));
            }
         }
      });
      state.set("clear", new OneArgFunction() {
         public LuaValue call(LuaValue key) {
            ServerNetworkLib.this.syncManager.clearState(key.checkjstring());
            return NIL;
         }
      });
      state.set("touch", new OneArgFunction() {
         public LuaValue call(LuaValue key) {
            return LuaValue.valueOf(ServerNetworkLib.this.syncManager.touchState(key.checkjstring()));
         }
      });
      return state;
   }

   private LuaTable buildEventLibrary() {
      LuaTable event = new LuaTable();
      event.set(
         "emit",
         new VarArgFunction() {
            public Varargs invoke(Varargs args) {
               String name = args.arg1().checkjstring();
               LuaValue payload = args.arg(2);
               Object javaPayload = payload.isnil() ? null : LuaUtils.toJavaValue(payload);
               ComputerNetworkHandler.EventEntry entry = ServerNetworkLib.this.syncManager
                  .emitOutboundEvent(name, javaPayload, ServerNetworkLib.this.context.getComputerGameTick(), ComputerNetworkHandler.EventSender.server());
               LuaTable info = new LuaTable();
               info.set("state", LuaValue.valueOf("sent"));
               info.set("name", LuaValue.valueOf(name));
               info.set("seq", ServerNetworkLib.this.luaLong(entry.seq()));
               return LuaValue.varargsOf(new LuaValue[]{LuaValue.TRUE, info});
            }
         }
      );
      event.set("peek", new OneArgFunction() {
         public LuaValue call(LuaValue name) {
            return ServerNetworkLib.this.eventToLua(ServerNetworkLib.this.syncManager.peekEvent(name.checkjstring()));
         }
      });
      event.set("poll", new OneArgFunction() {
         public LuaValue call(LuaValue name) {
            return ServerNetworkLib.this.eventToLua(ServerNetworkLib.this.syncManager.pollEvent(name.checkjstring()));
         }
      });
      event.set("backlog", new OneArgFunction() {
         public LuaValue call(LuaValue name) {
            return LuaValue.valueOf(ServerNetworkLib.this.syncManager.eventBacklog(name.checkjstring()));
         }
      });
      event.set("clear", new OneArgFunction() {
         public LuaValue call(LuaValue name) {
            ServerNetworkLib.this.syncManager.clearEventQueue(name.checkjstring());
            return NIL;
         }
      });
      return event;
   }

   private LuaTable buildAuthorityLibrary() {
      LuaTable authority = new LuaTable();
      authority.set("get", new ZeroArgFunction() {
         public LuaValue call() {
            return ServerNetworkLib.this.toLuaAuthority(ServerNetworkLib.this.context.getServerNetworkAuthoritySnapshot());
         }
      });
      authority.set("force", new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            return ServerNetworkLib.this.forceAuthority(args.arg1());
         }
      });
      authority.set("clearForced", new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            return ServerNetworkLib.this.clearForcedAuthority();
         }
      });
      return authority;
   }

   private Varargs forceAuthority(LuaValue playerUuid) {
      if (playerUuid.isnil()) {
         return this.result(false, this.info("reason", "missing_uuid"));
      } else {
         try {
            UUID playerId = UUID.fromString(playerUuid.checkjstring());
            boolean ok = this.context.setForcedNetworkAuthority(playerId);
            return this.result(ok, this.authorityResult(ok ? "forced" : "denied", ok ? null : "force_failed"));
         } catch (IllegalArgumentException var4) {
            return this.result(false, this.info("state", "denied", "reason", "invalid_uuid"));
         }
      }
   }

   private Varargs clearForcedAuthority() {
      boolean ok = this.context.clearForcedNetworkAuthority();
      return this.result(ok, this.authorityResult(ok ? "released" : "denied", ok ? null : "clear_failed"));
   }

   private LuaValue toLuaAuthority(ComputerAuthoritySnapshot snapshot) {
      if (snapshot != null && snapshot.isActive()) {
         LuaTable table = new LuaTable();
         table.set("state", LuaValue.valueOf("owned"));
         table.set("mode", LuaValue.valueOf(snapshot.mode().serializedName()));
         table.set("ownerUuid", LuaValue.valueOf(snapshot.ownerId().toString()));
         table.set("leaseExpireTick", this.luaLong(snapshot.leaseExpireTick()));
         table.set("token", this.luaLong(snapshot.token()));
         return table;
      } else {
         return NIL;
      }
   }

   private LuaTable authorityResult(String state, @Nullable String reason) {
      LuaTable table = new LuaTable();
      table.set("state", LuaValue.valueOf(state));
      ComputerAuthoritySnapshot snapshot = this.context.getServerNetworkAuthoritySnapshot();
      if (snapshot != null && snapshot.isActive()) {
         table.set("mode", LuaValue.valueOf(snapshot.mode().serializedName()));
         table.set("ownerUuid", LuaValue.valueOf(snapshot.ownerId().toString()));
         table.set("leaseExpireTick", this.luaLong(snapshot.leaseExpireTick()));
         table.set("token", this.luaLong(snapshot.token()));
      }

      if (reason != null) {
         table.set("reason", LuaValue.valueOf(reason));
      }

      return table;
   }

   private LuaValue eventToLua(@Nullable ComputerNetworkHandler.EventEntry event) {
      if (event == null) {
         return NIL;
      } else {
         LuaTable table = new LuaTable();
         table.set("seq", this.luaLong(event.seq()));
         table.set("name", LuaValue.valueOf(event.name()));
         table.set("payload", LuaUtils.toLuaValue(event.payload()));
         table.set("tick", this.luaLong(event.tick()));
         LuaTable sender = new LuaTable();
         sender.set("side", LuaValue.valueOf(event.sender().side()));
         if (event.sender().ownerUuid() != null) {
            sender.set("ownerUuid", LuaValue.valueOf(event.sender().ownerUuid().toString()));
         }

         table.set("sender", sender);
         return table;
      }
   }

   private List<String> luaArrayToStrings(LuaTable table) {
      List<String> keys = new ArrayList<>();
      LuaValue key = NIL;

      while (true) {
         Varargs next = table.next(key);
         key = next.arg1();
         if (key.isnil()) {
            return keys;
         }

         keys.add(table.get(key).checkjstring());
      }
   }

   private String luaKeyToString(LuaValue key) {
      if (key.isstring()) {
         return key.checkjstring();
      } else if (key.isnumber()) {
         double number = key.checkdouble();
         long integral = (long)number;
         return (double)integral == number ? Long.toString(integral) : Double.toString(number);
      } else {
         return key.isboolean() ? Boolean.toString(key.toboolean()) : key.tojstring();
      }
   }

   private Varargs result(boolean ok, LuaTable info) {
      return LuaValue.varargsOf(new LuaValue[]{LuaValue.valueOf(ok), info});
   }

   private LuaTable info(Object... fields) {
      LuaTable table = new LuaTable();

      for (int index = 0; index + 1 < fields.length; index += 2) {
         Object key = fields[index];
         Object value = fields[index + 1];
         if (key != null && value != null) {
            table.set(String.valueOf(key), LuaUtils.toLuaValue(value));
         }
      }

      return table;
   }

   private LuaValue luaLong(long value) {
      return LuaValue.valueOf((double)value);
   }
}
