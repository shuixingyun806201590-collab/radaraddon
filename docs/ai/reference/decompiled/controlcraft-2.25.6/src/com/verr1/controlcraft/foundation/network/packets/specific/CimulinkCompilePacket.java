package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.CircuitNbt;
import com.verr1.controlcraft.foundation.cimulink.game.circuit.CircuitWorldBuilder;
import com.verr1.controlcraft.registry.ControlCraftItems;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.NetworkEvent.Context;

public class CimulinkCompilePacket extends SimplePacketBase {
   private final BlockPos sel0;
   private final BlockPos sel1;

   public CimulinkCompilePacket(BlockPos sel0, BlockPos sel1) {
      this.sel0 = sel0;
      this.sel1 = sel1;
   }

   public CimulinkCompilePacket(FriendlyByteBuf buffer) {
      this.sel0 = buffer.m_130135_();
      this.sel1 = buffer.m_130135_();
   }

   public void write(FriendlyByteBuf buffer) {
      buffer.m_130064_(this.sel0);
      buffer.m_130064_(this.sel1);
   }

   public boolean handle(Context context) {
      context.enqueueWork(
         () -> {
            ServerPlayer player = context.getSender();
            if (player != null) {
               ServerLevel level = player.m_284548_();

               try {
                  CircuitNbt nbt = CircuitWorldBuilder.compile(level, this.sel0, this.sel1);
                  CompoundTag tag = new CompoundTag();
                  tag.m_128365_("circuitNbt", nbt.serialize());
                  tag.m_128365_("sel0", SerializeUtils.BLOCK_POS.serialize(this.sel0));
                  tag.m_128365_("sel1", SerializeUtils.BLOCK_POS.serialize(this.sel1));
                  ItemStack compiledCircuit = new ItemStack(ControlCraftItems.CIRCUIT_COMPILER);
                  compiledCircuit.m_41751_(tag);
                  if (player.m_150109_().m_36054_(compiledCircuit)) {
                     player.f_36095_.m_38946_();
                  } else {
                     player.m_36176_(compiledCircuit, false);
                  }

                  player.m_213846_(
                     Component.m_237113_("Compilation Done With Size: " + tag.m_263179_() + " Bytes").m_130938_(s -> s.m_131140_(ChatFormatting.GREEN))
                  );
               } catch (Exception var7) {
                  player.m_213846_(Component.m_237113_("Compilation Fail With Exception: ").m_130938_(s -> s.m_131140_(ChatFormatting.RED).m_131136_(true)));
                  player.m_213846_(Component.m_237113_(var7.getMessage()).m_130938_(s -> s.m_131140_(ChatFormatting.RED)));
               }
            }
         }
      );
      return true;
   }
}
