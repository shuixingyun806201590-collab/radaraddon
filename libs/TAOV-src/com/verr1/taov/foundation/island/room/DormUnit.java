package com.verr1.taov.foundation.island.room;

import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.entities.npcs.crew.CrewProperties;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.hotel.HotelCheckOutC2S;
import com.verr1.taov.network.packets.hotel.HotelScanRoomC2S;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class DormUnit extends RoomUnit {
   public int capacity;
   public List<CrewProperties> crews = new ArrayList<>();

   @Override
   protected void writeExtra(CompoundTag tag) {
      tag.m_128405_("Capacity", this.capacity);
      ListTag crewsList = new ListTag();

      for (CrewProperties crew : this.crews) {
         crewsList.add(crew.serialize());
      }

      tag.m_128365_("Crews", crewsList);
   }

   @Override
   protected void readExtra(CompoundTag tag) {
      this.capacity = tag.m_128451_("Capacity");
      this.crews = new ArrayList<>();
      ListTag crewsList = tag.m_128437_("Crews", 10);

      for (int i = 0; i < crewsList.size(); i++) {
         this.crews.add(CrewProperties.deserialize(crewsList.m_128728_(i)));
      }
   }

   @Override
   public void updateByContext(RoomEvalContext context) {
      super.updateByContext(context);
      this.capacity = context.capacity;
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public List<AbstractWidget> buildTypeWidgets(int pcX, int baseY, BlockPos hotelPos, int roomIndex, String lang) {
      List<AbstractWidget> widgets = new ArrayList<>();
      Label capacityLabel = new Label(pcX + 8, baseY + 42, Component.m_237119_()).withShadow();
      capacityLabel.text = Component.m_237110_(lang + ".capacity", new Object[]{this.crews.size(), this.capacity});
      widgets.add(capacityLabel);
      IconButton scanRoomBtn = new IconButton(pcX + 210, baseY + 38, AllIcons.I_REFRESH);
      scanRoomBtn.setToolTip(Component.m_237115_(lang + ".scan_room"));
      scanRoomBtn.withCallback(() -> TaovNetworks.CHANNEL.sendToServer(new HotelScanRoomC2S(hotelPos, roomIndex)));
      widgets.add(scanRoomBtn);

      for (int i = 0; i < this.crews.size(); i++) {
         CrewProperties crew = this.crews.get(i);
         int rowY = baseY + 60 + i * 18;
         int crewIdx = i;
         Label crewLabel = new Label(pcX + 16, rowY + 2, Component.m_237119_()).withShadow();
         crewLabel.text = Component.m_237110_(
            lang + ".crew", new Object[]{Component.m_237115_("profession.taov_core." + crew.profession.name().toLowerCase()), crew.professionLevel}
         );
         widgets.add(crewLabel);
         IconButton checkoutBtn = new IconButton(pcX + 210, rowY, AllIcons.I_ADD);
         checkoutBtn.setToolTip(Component.m_237115_(lang + ".checkout"));
         checkoutBtn.withCallback(() -> TaovNetworks.CHANNEL.sendToServer(new HotelCheckOutC2S(hotelPos, roomIndex, crewIdx)));
         widgets.add(checkoutBtn);
      }

      return widgets;
   }
}
