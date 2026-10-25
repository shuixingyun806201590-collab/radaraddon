package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.content.links.computer.ComputerBlockEntity;
import com.verr1.controlcraft.content.links.computer.ComputerNetworkHandler;
import com.verr1.controlcraft.content.links.computer.lua.LuaNbtSerializer;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;
import org.jetbrains.annotations.Nullable;

public class ComputerClientNetworkPacket extends SimplePacketBase {
   public static final int MAX_SINGLE_PAYLOAD_BYTES = 5120;
   private static final String TAG_HAS_VALUE = "hasValue";
   private static final String TAG_VALUE = "value";
   private final BlockPos position;
   private final ComputerClientNetworkPacket.Operation operation;
   private final String key;
   private final CompoundTag payload;
   private final long authorityToken;
   private final long eventSeq;
   private final long eventTick;

   private ComputerClientNetworkPacket(
      BlockPos position, ComputerClientNetworkPacket.Operation operation, String key, CompoundTag payload, long authorityToken, long eventSeq, long eventTick
   ) {
      this.position = position;
      this.operation = operation;
      this.key = key;
      this.payload = payload == null ? new CompoundTag() : payload;
      this.authorityToken = authorityToken;
      this.eventSeq = eventSeq;
      this.eventTick = eventTick;
   }

   public static ComputerClientNetworkPacket stateSet(BlockPos position, String slot, Object value, long authorityToken) {
      CompoundTag payload = new CompoundTag();
      Tag valueTag = LuaNbtSerializer.serialize(value);
      if (valueTag != null && valueTag.m_7060_() != 0) {
         payload.m_128365_("value", valueTag);
      }

      return new ComputerClientNetworkPacket(position, ComputerClientNetworkPacket.Operation.STATE_SET, slot, payload, authorityToken, 0L, 0L);
   }

   public static ComputerClientNetworkPacket stateClear(BlockPos position, String slot, long authorityToken) {
      return new ComputerClientNetworkPacket(position, ComputerClientNetworkPacket.Operation.STATE_CLEAR, slot, new CompoundTag(), authorityToken, 0L, 0L);
   }

   public static ComputerClientNetworkPacket eventEmit(BlockPos position, String name, @Nullable Object payloadValue, long seq, long tick, long authorityToken) {
      CompoundTag payload = new CompoundTag();
      if (payloadValue != null) {
         Tag valueTag = LuaNbtSerializer.serialize(payloadValue);
         if (valueTag != null && valueTag.m_7060_() != 0) {
            payload.m_128379_("hasValue", true);
            payload.m_128365_("value", valueTag);
         }
      } else {
         payload.m_128379_("hasValue", false);
      }

      if (!payload.m_128441_("hasValue")) {
         payload.m_128379_("hasValue", false);
      }

      return new ComputerClientNetworkPacket(position, ComputerClientNetworkPacket.Operation.EVENT_EMIT, name, payload, authorityToken, seq, tick);
   }

   public ComputerClientNetworkPacket(FriendlyByteBuf buf) {
      this.position = buf.m_130135_();
      this.operation = (ComputerClientNetworkPacket.Operation)buf.m_130066_(ComputerClientNetworkPacket.Operation.class);
      this.key = buf.m_130277_();
      this.authorityToken = buf.readLong();
      this.eventSeq = buf.readLong();
      this.eventTick = buf.readLong();
      CompoundTag nbt = buf.m_130260_();
      this.payload = nbt == null ? new CompoundTag() : nbt;
   }

   public int payloadBytes() {
      return this.payload.m_263179_() + this.key.length() * 2 + 32;
   }

   public void write(FriendlyByteBuf buffer) {
      buffer.m_130064_(this.position);
      buffer.m_130068_(this.operation);
      buffer.m_130070_(this.key);
      buffer.writeLong(this.authorityToken);
      buffer.writeLong(this.eventSeq);
      buffer.writeLong(this.eventTick);
      buffer.m_130079_(this.payload);
   }

   public boolean handle(Context context) {
      context.enqueueWork(() -> {
         ServerPlayer sender = context.getSender();
         if (sender != null) {
            if (this.payloadBytes() <= 5120) {
               BlockEntityGetter.getLevelBlockEntityAt(sender.m_284548_(), this.position, ComputerBlockEntity.class).ifPresent(be -> {
                  if (be.acceptClientNetworkInput(sender, this.authorityToken)) {
                     switch (this.operation) {
                        case STATE_SET:
                           this.handleStateSet(be);
                           break;
                        case STATE_CLEAR:
                           be.getNetworkHandler().clearState(this.key);
                           break;
                        case EVENT_EMIT:
                           this.handleEventEmit(be, sender);
                     }
                  }
               });
            }
         }
      });
      return true;
   }

   private void handleStateSet(ComputerBlockEntity be) {
      Tag valueTag = this.payload.m_128423_("value");
      if (valueTag != null) {
         Object value = LuaNbtSerializer.deserialize(valueTag);
         be.getNetworkHandler().setState(this.key, value);
      }
   }

   private void handleEventEmit(ComputerBlockEntity be, ServerPlayer sender) {
      Object payloadValue = null;
      if (this.payload.m_128471_("hasValue")) {
         Tag valueTag = this.payload.m_128423_("value");
         payloadValue = valueTag == null ? null : LuaNbtSerializer.deserialize(valueTag);
      }

      be.getNetworkHandler()
         .receiveInboundEvent(this.key, this.eventSeq, payloadValue, this.eventTick, ComputerNetworkHandler.EventSender.client(sender.m_20148_()));
   }

   private static enum Operation {
      STATE_SET,
      STATE_CLEAR,
      EVENT_EMIT;
   }
}
