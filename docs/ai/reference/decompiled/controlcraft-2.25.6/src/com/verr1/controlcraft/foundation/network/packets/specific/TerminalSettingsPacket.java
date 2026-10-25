package com.verr1.controlcraft.foundation.network.packets.specific;

import com.simibubi.create.foundation.networking.SimplePacketBase;
import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.terminal.TerminalBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.data.terminal.TerminalRowSetting;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent.Context;

public class TerminalSettingsPacket extends SimplePacketBase {
   private final BlockPos pos;
   private final int size;
   private final List<TerminalRowSetting> data = new ArrayList<>();

   public TerminalSettingsPacket(List<TerminalRowSetting> rowSettings, BlockPos pos) {
      this.data.addAll(rowSettings);
      this.size = rowSettings.size();
      this.pos = pos;
   }

   public TerminalSettingsPacket(FriendlyByteBuf buf) {
      this.pos = buf.m_130135_();
      this.size = buf.readInt();

      for (int i = 0; i < this.size; i++) {
         boolean enabled = buf.readBoolean();
         Couple<Double> minMax = Couple.create(buf.readDouble(), buf.readDouble());
         boolean isReversed = buf.readBoolean();
         this.data.add(new TerminalRowSetting(minMax, enabled, isReversed));
      }
   }

   public void write(FriendlyByteBuf buffer) {
      buffer.m_130064_(this.pos);
      buffer.writeInt(this.size);

      for (int i = 0; i < this.size; i++) {
         buffer.writeBoolean(this.data.get(i).enabled());
         buffer.writeDouble((Double)this.data.get(i).min_max().get(true));
         buffer.writeDouble((Double)this.data.get(i).min_max().get(false));
         buffer.writeBoolean(this.data.get(i).isReversed());
      }
   }

   public boolean handle(Context context) {
      context.enqueueWork(
         () -> Optional.ofNullable(context.getSender())
               .<ServerLevel>map(ServerPlayer::m_284548_)
               .flatMap(level -> BlockEntityGetter.getLevelBlockEntityAt(level, this.pos, TerminalBlockEntity.class))
               .ifPresent(terminal -> {
                  terminal.setMinMax(this.data.stream().map(TerminalRowSetting::min_max).toList());
                  terminal.setEnabled(this.data.stream().map(TerminalRowSetting::enabled).toList());
                  terminal.setReversed(this.data.stream().map(TerminalRowSetting::isReversed).toList());
                  ControlCraftServer.SERVER_EXECUTOR.executeLater(terminal::setFrequency, 10);
               })
      );
      return true;
   }
}
