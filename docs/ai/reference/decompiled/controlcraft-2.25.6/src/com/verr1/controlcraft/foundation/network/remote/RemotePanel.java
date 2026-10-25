package com.verr1.controlcraft.foundation.network.remote;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.packets.specific.RemotePacket;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

public class RemotePanel {
   private final Map<NetworkKey, RemotePort<?>> responses = new HashMap<>();

   public void request(Object input, BlockPos boundPos, NetworkKey key) {
      if (this.responses.containsKey(key)) {
         CompoundTag tag = this.responses.get(key).serialize(input);
         CompoundTag keyTag = key.serialize();
         CompoundTag total = new CompoundTag();
         total.m_128365_("key", keyTag);
         total.m_128365_("data", tag);
         ControlCraftPackets.getChannel().sendToServer(new RemotePacket(boundPos, total));
      }
   }

   public void receive(CompoundTag tag, ServerPlayer sender) {
      if (sender != null) {
         NetworkKey key = NetworkKey.deserialize(tag.m_128469_("key"));
         if (key.permissionLevel() <= ControlCraftServer.INSTANCE.m_129944_(sender.m_36316_())) {
            RemotePort<?> port = this.responses.get(key);
            if (port != null) {
               Object input = port.deserialize(tag.m_128469_("data"));
               if (input != null) {
                  port.accept(sender, input);
               }
            }
         }
      }
   }

   public <T> void register(NetworkKey key, RemotePort<T> port) {
      this.responses.put(key, port);
   }

   public <T> void registerUnit(NetworkKey key, Runnable task) {
      this.register(key, RemotePort.of(Double.class, $ -> task.run(), SerializeUtils.DOUBLE));
   }

   public <T> void registerUnitWithSender(NetworkKey key, Consumer<ServerPlayer> task) {
      this.register(key, RemotePort.of(Double.class, (player, $) -> task.accept(player), SerializeUtils.DOUBLE));
   }
}
