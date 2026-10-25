package com.verr1.taov.foundation.client;

import com.simibubi.create.AllKeys;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsScreen;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour.ValueSettings;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.MachineGunValueSettingsPacket;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public class MachineGunValueSettingsScreen extends ValueSettingsScreen {
   private final BlockPos machineGunPos;
   private final boolean horizontal;

   public MachineGunValueSettingsScreen(
      BlockPos pos, ValueSettingsBoard board, ValueSettings valueSettings, Consumer<ValueSettings> onHover, boolean horizontal
   ) {
      super(pos, board, valueSettings, onHover);
      this.machineGunPos = pos;
      this.horizontal = horizontal;
   }

   protected void saveAndClose(double mouseX, double mouseY) {
      ValueSettings closest = this.getClosestCoordinate((int)mouseX, (int)mouseY);
      TaovNetworks.CHANNEL
         .sendToServer(
            new MachineGunValueSettingsPacket(this.machineGunPos, closest.row(), closest.value(), null, Direction.UP, AllKeys.ctrlDown(), this.horizontal)
         );
      this.m_7379_();
   }
}
