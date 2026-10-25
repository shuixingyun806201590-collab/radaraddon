package com.verr1.taov.blocks.hotel;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.foundation.island.room.RoomUnit;
import com.verr1.taov.foundation.ui.screens.PagedComponent;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.hotel.HotelRemoveRoomC2S;
import com.verr1.taov.network.packets.hotel.HotelScanAllC2S;
import com.verr1.taov.util.TaovGUIUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class HotelScreen extends AbstractSimiScreen {
   public static final String LANG = "screen.taov_core.hotel";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("minecraft", "textures/map/map_background.png");
   private final BlockPos pos;
   private List<RoomUnit> rooms;
   private HotelScreenTransfer transfer;
   private PagedComponent pagedComponent;

   public HotelScreen(BlockPos pos, List<RoomUnit> rooms, HotelScreenTransfer transfer) {
      super(Component.m_237115_("screen.taov_core.hotel.title"));
      this.pos = pos;
      this.transfer = transfer;
      this.rooms = new ArrayList<>(rooms);
   }

   public void refresh(List<RoomUnit> newRooms, HotelScreenTransfer newTransfer) {
      this.rooms = new ArrayList<>(newRooms);
      this.transfer = newTransfer;
      this.m_232761_();
   }

   protected void m_7856_() {
      this.setWindowSize(420, 300);
      super.m_7856_();
      int x = this.guiLeft;
      int y = this.guiTop;
      int pcX = x + 20;
      int pcY = y + 50;
      int pcW = 250;
      int pcH = 220;
      this.pagedComponent = new PagedComponent();
      if (this.rooms.isEmpty()) {
         this.pagedComponent.addPage(List.of());
      } else {
         for (int roomIndex = 0; roomIndex < this.rooms.size(); roomIndex++) {
            RoomUnit room = this.rooms.get(roomIndex);
            List<AbstractWidget> widgets = new ArrayList<>();
            int baseY = pcY + 4;
            Label statsLabel = new Label(pcX + 8, baseY + 14, Component.m_237119_()).withShadow();
            statsLabel.text = Component.m_237110_(
               "screen.taov_core.hotel.room_stats",
               new Object[]{(int)room.area, Component.m_237115_(room.isBroken ? "screen.taov_core.hotel.broken" : "screen.taov_core.hotel.sealed")}
            );
            widgets.add(statsLabel);
            Label qualityLabel = new Label(pcX + 8, baseY + 28, Component.m_237119_()).withShadow();
            qualityLabel.text = Component.m_237110_(
               "screen.taov_core.hotel.room_quality", new Object[]{String.format("%.1f", room.comfortableness), String.format("%.1f", room.luxuriness)}
            );
            widgets.add(qualityLabel);
            widgets.addAll(room.buildTypeWidgets(pcX, baseY, this.pos, roomIndex, "screen.taov_core.hotel"));
            this.pagedComponent.addPage(widgets);
         }
      }

      this.pagedComponent.init(pcX, pcY, pcW, pcH, x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      }, x$0 -> this.m_169411_(x$0));
      IconButton scanAllBtn = new IconButton(x + 370, y + 29, AllIcons.I_REFRESH);
      scanAllBtn.setToolTip(Component.m_237115_("screen.taov_core.hotel.scan_all"));
      scanAllBtn.withCallback(() -> TaovNetworks.CHANNEL.sendToServer(new HotelScanAllC2S(this.pos)));
      this.m_142416_(scanAllBtn);
      if (!this.rooms.isEmpty()) {
         IconButton removeRoomBtn = new IconButton(x + 348, y + 29, AllIcons.I_TRASH);
         removeRoomBtn.setToolTip(Component.m_237115_("screen.taov_core.hotel.remove_room"));
         removeRoomBtn.withCallback(() -> TaovNetworks.CHANNEL.sendToServer(new HotelRemoveRoomC2S(this.pos, this.pagedComponent.getCurrentPage())));
         this.m_142416_(removeRoomBtn);
      }
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      int w = this.windowWidth;
      TaovGUIUtil.drawGraph(BACKGROUND, g, x, y, x + w, y + this.windowHeight);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.hotel.title"), x + 20, y + 20, 723723, false);
      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.hotel.maxRoom", new Object[]{this.transfer.maxRooms()}), x + 250, y + 20, 723723, false);
      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.hotel.room_count", new Object[]{this.rooms.size()}), x + 20, y + 36, 723723, false);
      this.pagedComponent.render(g, mouseX, mouseY, partialTicks);
   }

   public boolean m_7043_() {
      return false;
   }
}
