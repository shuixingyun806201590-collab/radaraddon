package com.verr1.controlcraft.foundation.network.packets.specific.tweak;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.content.compact.tweak.TweakControllerServerRecorder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public class TweakControllerFullAxisPacket extends SimplePacketBase {
   private final float[] fullAxis;

   public TweakControllerFullAxisPacket(float[] fullAxis) {
      this.fullAxis = fullAxis;
   }

   public TweakControllerFullAxisPacket(FriendlyByteBuf buf) {
      this.fullAxis = new float[buf.readInt()];

      for (int i = 0; i < this.fullAxis.length; i++) {
         this.fullAxis[i] = buf.readFloat();
      }
   }

   public void write(FriendlyByteBuf buf) {
      buf.writeInt(this.fullAxis.length);

      for (float f : this.fullAxis) {
         buf.writeFloat(f);
      }
   }

   public boolean handle(Context context) {
      context.enqueueWork(() -> {
         ServerPlayer sender = context.getSender();
         if (sender != null) {
            UUID uuid = sender.m_20148_();
            List<Double> doubleValues = new ArrayList<>();

            for (float fullAxi : this.fullAxis) {
               doubleValues.add((double)fullAxi);
            }

            TweakControllerServerRecorder.receiveAxis(uuid, doubleValues);
         }
      });
      return true;
   }
}
