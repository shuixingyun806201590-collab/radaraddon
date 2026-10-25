package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.content.links.computer.ComputerBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkEvent.Context;

public class ComputerSyncPacket extends SimplePacketBase {
   private final BlockPos position;
   private final CompoundTag nbt;

   public ComputerSyncPacket(BlockPos position, CompoundTag nbt) {
      this.nbt = nbt;
      this.position = position;
   }

   public ComputerSyncPacket(FriendlyByteBuf buf) {
      this.nbt = buf.m_130260_();
      this.position = buf.m_130135_();
   }

   public void write(FriendlyByteBuf buffer) {
      buffer.m_130079_(this.nbt);
      buffer.m_130064_(this.position);
   }

   @OnlyIn(Dist.CLIENT)
   public boolean handle(Context context) {
      context.enqueueWork(
         () -> Optional.ofNullable(Minecraft.m_91087_().f_91073_)
               .flatMap(level -> BlockEntityGetter.getLevelBlockEntityAt(level, this.position, ComputerBlockEntity.class))
               .ifPresent(be -> be.receivePatchedData(this.nbt))
      );
      return true;
   }
}
