package com.verr1.controlcraft.content.links.computer.lua.libs;

import com.verr1.controlcraft.content.links.computer.ComputerAuthorityMode;
import com.verr1.controlcraft.content.links.computer.ComputerAuthoritySnapshot;
import com.verr1.controlcraft.content.links.computer.ComputerNetworkHandler;
import com.verr1.controlcraft.content.links.computer.lua.IComputerClientContext;
import com.verr1.controlcraft.content.links.computer.lua.LuaUtils;
import com.verr1.controlcraft.foundation.network.packets.specific.ComputerClientNetworkPacket;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import org.jetbrains.annotations.Nullable;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.OneArgFunction;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;
import org.luaj.vm2.lib.ZeroArgFunction;

public class ClientNetworkLib extends TwoArgFunction {
   private final IComputerClientContext context;
   private final ComputerNetworkHandler syncManager;

   public ClientNetworkLib(IComputerClientContext context) {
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
            return LuaValue.valueOf(ClientNetworkLib.this.syncManager.isStateChanged(slot.checkjstring()));
         }
      });
      root.set("peek", new OneArgFunction() {
         public LuaValue call(LuaValue slot) {
            return LuaUtils.toLuaValue(ClientNetworkLib.this.syncManager.getState(slot.checkjstring()));
         }
      });
      root.set("retrieve", new OneArgFunction() {
         public LuaValue call(LuaValue slot) {
            return LuaUtils.toLuaValue(ClientNetworkLib.this.syncManager.consumeState(slot.checkjstring()));
         }
      });
      root.set(
         "send",
         new VarArgFunction() {
            public Varargs invoke(Varargs args) {
               String slot = args.arg1().checkjstring();
               LuaValue value = args.arg(2);
               return value.isnil()
                  ? ClientNetworkLib.this.dispatchPacket(
                     ComputerClientNetworkPacket.stateClear(
                        ClientNetworkLib.this.context.m_58899_(), slot, ClientNetworkLib.this.context.currentClientNetworkAuthorityToken()
                     ),
                     "state_clear",
                     slot,
                     null
                  )
                  : ClientNetworkLib.this.dispatchPacket(
                     ComputerClientNetworkPacket.stateSet(
                        ClientNetworkLib.this.context.m_58899_(),
                        slot,
                        LuaUtils.toJavaValue(value),
                        ClientNetworkLib.this.context.currentClientNetworkAuthorityToken()
                     ),
                     "state_set",
                     slot,
                     null
                  );
            }
         }
      );
      root.set(
         "clear",
         new VarArgFunction() {
            public Varargs invoke(Varargs args) {
               String slot = args.arg1().checkjstring();
               return ClientNetworkLib.this.dispatchPacket(
                  ComputerClientNetworkPacket.stateClear(
                     ClientNetworkLib.this.context.m_58899_(), slot, ClientNetworkLib.this.context.currentClientNetworkAuthorityToken()
                  ),
                  "state_clear",
                  slot,
                  null
               );
            }
         }
      );
      root.set("canSend", new ZeroArgFunction() {
         public LuaValue call() {
            return LuaValue.valueOf(ClientNetworkLib.this.context.canClientSendNetwork());
         }
      });
      root.set("requestAuthority", new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            return ClientNetworkLib.this.requestAuthority();
         }
      });
      root.set("releaseAuthority", new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            return ClientNetworkLib.this.releaseAuthority();
         }
      });
      root.set("getAuthority", new ZeroArgFunction() {
         public LuaValue call() {
            return ClientNetworkLib.this.authorityInfoOrNil();
         }
      });
      env.set("Network", root);
      return root;
   }

   private LuaTable buildStateLibrary() {
      LuaTable state = new LuaTable();
      state.set("get", new OneArgFunction() {
         public LuaValue call(LuaValue key) {
            return LuaUtils.toLuaValue(ClientNetworkLib.this.syncManager.getState(key.checkjstring()));
         }
      });
      state.set("getMany", new OneArgFunction() {
         public LuaValue call(LuaValue keys) {
            LuaTable result = new LuaTable();

            for (String key : ClientNetworkLib.this.luaArrayToStrings(keys.checktable())) {
               result.set(key, LuaUtils.toLuaValue(ClientNetworkLib.this.syncManager.getState(key)));
            }

            return result;
         }
      });
      state.set("consume", new OneArgFunction() {
         public LuaValue call(LuaValue key) {
            return LuaUtils.toLuaValue(ClientNetworkLib.this.syncManager.consumeState(key.checkjstring()));
         }
      });
      state.set("changed", new OneArgFunction() {
         public LuaValue call(LuaValue key) {
            return LuaValue.valueOf(ClientNetworkLib.this.syncManager.isStateChanged(key.checkjstring()));
         }
      });
      state.set("revision", new OneArgFunction() {
         public LuaValue call(LuaValue key) {
            return ClientNetworkLib.this.luaLong(ClientNetworkLib.this.syncManager.getStateRevision(key.checkjstring()));
         }
      });
      state.set(
         "send",
         new VarArgFunction() {
            public Varargs invoke(Varargs args) {
               String key = args.arg1().checkjstring();
               LuaValue value = args.arg(2);
               return value.isnil()
                  ? ClientNetworkLib.this.result(false, ClientNetworkLib.this.info("reason", "invalid_nil", "key", key, "hint", "use Network.state.clear(key)"))
                  : ClientNetworkLib.this.dispatchPacket(
                     ComputerClientNetworkPacket.stateSet(
                        ClientNetworkLib.this.context.m_58899_(),
                        key,
                        LuaUtils.toJavaValue(value),
                        ClientNetworkLib.this.context.currentClientNetworkAuthorityToken()
                     ),
                     "state_set",
                     key,
                     null
                  );
            }
         }
      );
      state.set(
         "sendMany",
         new VarArgFunction() {
            public Varargs invoke(Varargs args) {
               Map<String, Object> values = ClientNetworkLib.this.luaObjectTable(args.arg1().checktable());
               List<ComputerClientNetworkPacket> packets = new ArrayList<>(values.size());

               for (Entry<String, Object> entry : values.entrySet()) {
                  packets.add(
                     ComputerClientNetworkPacket.stateSet(
                        ClientNetworkLib.this.context.m_58899_(),
                        entry.getKey(),
                        entry.getValue(),
                        ClientNetworkLib.this.context.currentClientNetworkAuthorityToken()
                     )
                  );
               }

               return ClientNetworkLib.this.dispatchPackets(packets, "state_set_many", values.size());
            }
         }
      );
      state.set(
         "clear",
         new VarArgFunction() {
            public Varargs invoke(Varargs args) {
               String key = args.arg1().checkjstring();
               return ClientNetworkLib.this.dispatchPacket(
                  ComputerClientNetworkPacket.stateClear(
                     ClientNetworkLib.this.context.m_58899_(), key, ClientNetworkLib.this.context.currentClientNetworkAuthorityToken()
                  ),
                  "state_clear",
                  key,
                  null
               );
            }
         }
      );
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
               long seq = ClientNetworkLib.this.syncManager.nextOutboundEventSeq(name);
               return ClientNetworkLib.this.dispatchPacket(
                  ComputerClientNetworkPacket.eventEmit(
                     ClientNetworkLib.this.context.m_58899_(),
                     name,
                     javaPayload,
                     seq,
                     ClientNetworkLib.this.context.getComputerGameTick(),
                     ClientNetworkLib.this.context.currentClientNetworkAuthorityToken()
                  ),
                  "event_emit",
                  name,
                  seq
               );
            }
         }
      );
      event.set("peek", new OneArgFunction() {
         public LuaValue call(LuaValue name) {
            return ClientNetworkLib.this.eventToLua(ClientNetworkLib.this.syncManager.peekEvent(name.checkjstring()));
         }
      });
      event.set("poll", new OneArgFunction() {
         public LuaValue call(LuaValue name) {
            return ClientNetworkLib.this.eventToLua(ClientNetworkLib.this.syncManager.pollEvent(name.checkjstring()));
         }
      });
      event.set("backlog", new OneArgFunction() {
         public LuaValue call(LuaValue name) {
            return LuaValue.valueOf(ClientNetworkLib.this.syncManager.eventBacklog(name.checkjstring()));
         }
      });
      event.set("clear", new OneArgFunction() {
         public LuaValue call(LuaValue name) {
            ClientNetworkLib.this.syncManager.clearEventQueue(name.checkjstring());
            return NIL;
         }
      });
      return event;
   }

   private LuaTable buildAuthorityLibrary() {
      LuaTable authority = new LuaTable();
      authority.set("canSend", new ZeroArgFunction() {
         public LuaValue call() {
            return LuaValue.valueOf(ClientNetworkLib.this.context.canClientSendNetwork());
         }
      });
      authority.set("request", new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            return ClientNetworkLib.this.requestAuthority();
         }
      });
      authority.set("release", new VarArgFunction() {
         public Varargs invoke(Varargs args) {
            return ClientNetworkLib.this.releaseAuthority();
         }
      });
      authority.set("get", new ZeroArgFunction() {
         public LuaValue call() {
            return ClientNetworkLib.this.authorityInfoOrNil();
         }
      });
      return authority;
   }

   private Varargs requestAuthority() {
      if (this.context.canClientSendNetwork()) {
         return this.result(true, this.authorityInfo("owned", null));
      } else {
         ComputerAuthoritySnapshot snapshot = this.context.getClientNetworkAuthoritySnapshot();
         if (snapshot != null && snapshot.isActive()) {
            return this.result(false, this.authorityInfo("denied", snapshot.mode() == ComputerAuthorityMode.FORCED ? "forced_owner" : "leased_by_other"));
         } else {
            long cooldown = this.context.getClientNetworkAuthorityRequestCooldownTicks();
            if (cooldown > 0L) {
               LuaTable info = this.authorityInfo("cooldown", "request_cooldown");
               info.set("retryInTicks", this.luaLong(cooldown));
               return this.result(false, info);
            } else if (this.context.requestClientNetworkAuthority()) {
               LuaTable info = this.authorityInfo("requested", null);
               info.set("retryInTicks", this.luaLong(this.context.getClientNetworkAuthorityRequestCooldownTicks()));
               return this.result(true, info);
            } else {
               return this.result(false, this.info("state", "denied", "reason", "request_failed"));
            }
         }
      }
   }

   private Varargs releaseAuthority() {
      ComputerAuthoritySnapshot snapshot = this.context.getClientNetworkAuthoritySnapshot();
      if (snapshot != null && snapshot.isActive()) {
         if (snapshot.mode() != ComputerAuthorityMode.LEASED) {
            return this.result(false, this.info("state", "denied", "reason", "not_leased"));
         } else if (!this.context.canClientSendNetwork()) {
            return this.result(false, this.info("state", "denied", "reason", "not_owner"));
         } else {
            return this.context.releaseClientNetworkAuthority()
               ? this.result(true, this.info("state", "released", "mode", snapshot.mode().serializedName()))
               : this.result(false, this.info("state", "denied", "reason", "release_failed"));
         }
      } else {
         return this.result(false, this.info("state", "denied", "reason", "not_owned"));
      }
   }

   private Varargs dispatchPackets(List<ComputerClientNetworkPacket> packets, String action, int count) {
      if (packets.isEmpty()) {
         return this.result(true, this.info("action", action, "count", 0));
      } else {
         for (ComputerClientNetworkPacket packet : packets) {
            if (packet.payloadBytes() > 5120) {
               return this.result(false, this.info("action", action, "reason", "payload_too_large", "count", count, "maxBytes", 5120));
            }
         }

         if (this.context.canClientSendNetwork()) {
            packets.forEach(packetx -> ControlCraftPackets.getChannel().sendToServer(packetx));
            return this.result(true, this.info("action", action, "count", count, "state", "owned"));
         } else {
            return this.failForMissingAuthority(action, null, null, count);
         }
      }
   }

   private Varargs dispatchPacket(ComputerClientNetworkPacket packet, String action, @Nullable String key, @Nullable Long seq) {
      if (packet.payloadBytes() > 5120) {
         LuaTable info = this.info("action", action, "reason", "payload_too_large", "maxBytes", 5120);
         if (key != null) {
            info.set("key", LuaValue.valueOf(key));
         }

         if (seq != null) {
            info.set("seq", this.luaLong(seq));
         }

         return this.result(false, info);
      } else if (this.context.canClientSendNetwork()) {
         ControlCraftPackets.getChannel().sendToServer(packet);
         LuaTable infox = this.info("action", action, "state", "owned");
         if (key != null) {
            infox.set("key", LuaValue.valueOf(key));
         }

         if (seq != null) {
            infox.set("seq", this.luaLong(seq));
         }

         return this.result(true, infox);
      } else {
         return this.failForMissingAuthority(action, key, seq, null);
      }
   }

   private Varargs failForMissingAuthority(String action, @Nullable String key, @Nullable Long seq, @Nullable Integer count) {
      ComputerAuthoritySnapshot snapshot = this.context.getClientNetworkAuthoritySnapshot();
      if (snapshot != null && snapshot.isActive()) {
         LuaTable info = this.authorityInfo("denied", snapshot.mode() == ComputerAuthorityMode.FORCED ? "forced_owner" : "leased_by_other");
         info.set("action", LuaValue.valueOf(action));
         if (key != null) {
            info.set("key", LuaValue.valueOf(key));
         }

         if (seq != null) {
            info.set("seq", this.luaLong(seq));
         }

         if (count != null) {
            info.set("count", LuaValue.valueOf(count));
         }

         return this.result(false, info);
      } else {
         long cooldown = this.context.getClientNetworkAuthorityRequestCooldownTicks();
         if (cooldown > 0L) {
            LuaTable infox = this.info("action", action, "reason", "awaiting_authority", "state", "cooldown");
            infox.set("retryInTicks", this.luaLong(cooldown));
            if (key != null) {
               infox.set("key", LuaValue.valueOf(key));
            }

            if (seq != null) {
               infox.set("seq", this.luaLong(seq));
            }

            if (count != null) {
               infox.set("count", LuaValue.valueOf(count));
            }

            return this.result(false, infox);
         } else if (this.context.requestClientNetworkAuthority()) {
            LuaTable infoxx = this.info("action", action, "reason", "awaiting_authority", "state", "requested");
            infoxx.set("retryInTicks", this.luaLong(this.context.getClientNetworkAuthorityRequestCooldownTicks()));
            if (key != null) {
               infoxx.set("key", LuaValue.valueOf(key));
            }

            if (seq != null) {
               infoxx.set("seq", this.luaLong(seq));
            }

            if (count != null) {
               infoxx.set("count", LuaValue.valueOf(count));
            }

            return this.result(false, infoxx);
         } else {
            LuaTable infoxxx = this.info("action", action, "reason", "denied", "state", "denied");
            if (key != null) {
               infoxxx.set("key", LuaValue.valueOf(key));
            }

            if (seq != null) {
               infoxxx.set("seq", this.luaLong(seq));
            }

            if (count != null) {
               infoxxx.set("count", LuaValue.valueOf(count));
            }

            return this.result(false, infoxxx);
         }
      }
   }

   private LuaValue authorityInfoOrNil() {
      ComputerAuthoritySnapshot snapshot = this.context.getClientNetworkAuthoritySnapshot();
      long cooldown = this.context.getClientNetworkAuthorityRequestCooldownTicks();
      if ((snapshot == null || !snapshot.isActive()) && cooldown <= 0L) {
         return NIL;
      } else if (snapshot != null && snapshot.isActive()) {
         return this.authorityInfo(
            this.context.canClientSendNetwork() ? "owned" : "denied",
            this.context.canClientSendNetwork() ? null : (snapshot.mode() == ComputerAuthorityMode.FORCED ? "forced_owner" : "leased_by_other")
         );
      } else {
         LuaTable info = this.info("state", "requested");
         info.set("retryInTicks", this.luaLong(cooldown));
         return info;
      }
   }

   private LuaTable authorityInfo(String state, @Nullable String reason) {
      LuaTable table = new LuaTable();
      table.set("state", LuaValue.valueOf(state));
      ComputerAuthoritySnapshot snapshot = this.context.getClientNetworkAuthoritySnapshot();
      if (snapshot != null && snapshot.isActive()) {
         table.set("mode", LuaValue.valueOf(snapshot.mode().serializedName()));
         table.set("ownerUuid", LuaValue.valueOf(snapshot.ownerId().toString()));
         table.set("leaseExpireTick", this.luaLong(snapshot.leaseExpireTick()));
         table.set("token", this.luaLong(snapshot.token()));
         table.set("isSelf", LuaValue.valueOf(this.context.canClientSendNetwork()));
      }

      long cooldown = this.context.getClientNetworkAuthorityRequestCooldownTicks();
      if (cooldown > 0L) {
         table.set("retryInTicks", this.luaLong(cooldown));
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

   private Map<String, Object> luaObjectTable(LuaTable table) {
      Map<String, Object> values = new LinkedHashMap<>();
      LuaValue key = NIL;

      while (true) {
         Varargs next = table.next(key);
         key = next.arg1();
         if (key.isnil()) {
            return values;
         }

         values.put(this.luaKeyToString(key), LuaUtils.toJavaValue(table.get(key)));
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
