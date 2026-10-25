package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.foundation.input.ControlChairAxis;
import com.verr1.controlcraft.foundation.input.ControlChairInputDelta;
import com.verr1.controlcraft.foundation.input.ControlChairInputServerWorker;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public class ControlChairInputPacket extends SimplePacketBase {
   private final long sequence;
   private final boolean fullSnapshot;
   private final boolean acceptingInput;
   private final boolean thirdPersonView;
   private final float viewYaw;
   private final float viewPitch;
   private final int axisMask;
   private final float[] axisValues;
   private final long pressedButtonsMask;
   private final long releasedButtonsMask;
   private final boolean hasHeldButtonsMask;
   private final long heldButtonsMask;

   public ControlChairInputPacket(ControlChairInputDelta delta) {
      this.sequence = delta.sequence();
      this.fullSnapshot = delta.isFullSnapshot();
      this.acceptingInput = delta.acceptingInput();
      this.thirdPersonView = delta.thirdPersonView();
      this.viewYaw = (float)delta.viewYaw();
      this.viewPitch = (float)delta.viewPitch();
      int localAxisMask = 0;
      int updateCount = 0;

      for (ControlChairAxis axis : ControlChairAxis.VALUES) {
         if (delta.axisUpdates().containsKey(axis)) {
            localAxisMask |= 1 << axis.ordinal();
            updateCount++;
         }
      }

      this.axisMask = localAxisMask;
      this.axisValues = new float[updateCount];
      int writeIndex = 0;

      for (ControlChairAxis axisx : ControlChairAxis.VALUES) {
         Double value = delta.axisUpdates().get(axisx);
         if (value != null) {
            this.axisValues[writeIndex++] = value.floatValue();
         }
      }

      this.pressedButtonsMask = delta.pressedButtonsMask();
      this.releasedButtonsMask = delta.releasedButtonsMask();
      this.hasHeldButtonsMask = delta.heldButtonsMask() != null;
      this.heldButtonsMask = delta.heldButtonsMask() == null ? 0L : delta.heldButtonsMask();
   }

   public ControlChairInputPacket(FriendlyByteBuf buf) {
      this.sequence = buf.m_130258_();
      this.fullSnapshot = buf.readBoolean();
      this.acceptingInput = buf.readBoolean();
      this.thirdPersonView = buf.readBoolean();
      this.viewYaw = buf.readFloat();
      this.viewPitch = buf.readFloat();
      this.axisMask = buf.m_130242_();
      this.axisValues = new float[Integer.bitCount(this.axisMask)];

      for (int i = 0; i < this.axisValues.length; i++) {
         this.axisValues[i] = buf.readFloat();
      }

      this.pressedButtonsMask = buf.readLong();
      this.releasedButtonsMask = buf.readLong();
      this.hasHeldButtonsMask = buf.readBoolean();
      this.heldButtonsMask = this.hasHeldButtonsMask ? buf.readLong() : 0L;
   }

   public void write(FriendlyByteBuf buf) {
      buf.m_130103_(this.sequence);
      buf.writeBoolean(this.fullSnapshot);
      buf.writeBoolean(this.acceptingInput);
      buf.writeBoolean(this.thirdPersonView);
      buf.writeFloat(this.viewYaw);
      buf.writeFloat(this.viewPitch);
      buf.m_130130_(this.axisMask);

      for (float axisValue : this.axisValues) {
         buf.writeFloat(axisValue);
      }

      buf.writeLong(this.pressedButtonsMask);
      buf.writeLong(this.releasedButtonsMask);
      buf.writeBoolean(this.hasHeldButtonsMask);
      if (this.hasHeldButtonsMask) {
         buf.writeLong(this.heldButtonsMask);
      }
   }

   public boolean handle(Context context) {
      ServerPlayer sender = context.getSender();
      if (sender == null) {
         return true;
      } else {
         ControlChairInputServerWorker.submit(sender.m_20148_(), this.toDelta());
         return true;
      }
   }

   private ControlChairInputDelta toDelta() {
      ControlChairInputDelta.Builder builder = ControlChairInputDelta.builder(this.sequence)
         .acceptingInput(this.acceptingInput)
         .thirdPersonView(this.thirdPersonView)
         .viewAngles((double)this.viewYaw, (double)this.viewPitch);
      if (this.fullSnapshot) {
         builder.fullSnapshot();
      }

      int readIndex = 0;

      for (ControlChairAxis axis : ControlChairAxis.VALUES) {
         if ((this.axisMask & 1 << axis.ordinal()) != 0) {
            builder.axis(axis, (double)this.axisValues[readIndex++]);
         }
      }

      builder.pressedButtonsMask(this.pressedButtonsMask);
      builder.releasedButtonsMask(this.releasedButtonsMask);
      if (this.hasHeldButtonsMask) {
         builder.heldButtonsMask(this.heldButtonsMask);
      }

      return builder.build();
   }
}
