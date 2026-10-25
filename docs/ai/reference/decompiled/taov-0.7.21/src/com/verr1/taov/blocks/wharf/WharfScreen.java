package com.verr1.taov.blocks.wharf;

import com.simibubi.create.foundation.gui.AbstractSimiScreen;
import com.simibubi.create.foundation.gui.widget.Label;
import com.verr1.taov.foundation.ui.screens.PagedComponent;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.wharf.WharfCatchShipBackC2S;
import com.verr1.taov.network.packets.wharf.WharfSetHarborC2S;
import com.verr1.taov.network.packets.wharf.WharfSetStaticC2S;
import com.verr1.taov.util.TaovGUIUtil;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class WharfScreen extends AbstractSimiScreen {
   public static final String LANG = "screen.taov_core.wharf";
   private static final ResourceLocation BACKGROUND = new ResourceLocation("minecraft", "textures/map/map_background.png");
   private final BlockPos pos;
   private List<WharfShipEntry> entries;
   private PagedComponent pagedComponent;

   public WharfScreen(BlockPos pos, List<WharfShipEntry> entries) {
      super(Component.m_237115_("screen.taov_core.wharf.title"));
      this.pos = pos;
      this.entries = new ArrayList<>(entries);
   }

   public void refresh(List<WharfShipEntry> entries) {
      this.entries = new ArrayList<>(entries);
      this.m_232761_();
   }

   protected void m_7856_() {
      this.setWindowSize(320, 230);
      super.m_7856_();
      int pcX = this.guiLeft + 20;
      int pcY = this.guiTop + 30;
      int pcW = this.windowWidth - 40;
      int pcH = 190;
      this.pagedComponent = new PagedComponent();
      if (this.entries.isEmpty()) {
         this.pagedComponent.addPage(List.of());
      } else {
         for (WharfShipEntry entry : this.entries) {
            long shipId = entry.data().shipId;
            List<AbstractWidget> widgets = new ArrayList<>();
            int lx = pcX + 4;
            int ly = pcY + 4;
            Label idLbl = new Label(lx, ly, Component.m_237119_()).withShadow();
            idLbl.text = Component.m_237110_("screen.taov_core.wharf.ship_id", new Object[]{shipId});
            widgets.add(idLbl);
            ly += 12;
            Label nameLbl = new Label(lx, ly, Component.m_237119_()).withShadow();
            nameLbl.text = Component.m_237110_("screen.taov_core.wharf.ship_name", new Object[]{entry.data().displayName});
            widgets.add(nameLbl);
            ly += 12;
            Label posLbl = new Label(lx, ly, Component.m_237119_()).withShadow();
            posLbl.text = entry.loaded()
               ? Component.m_237110_(
                  "screen.taov_core.wharf.ship_pos", new Object[]{(int)entry.shipPos().f_82479_, (int)entry.shipPos().f_82480_, (int)entry.shipPos().f_82481_}
               )
               : Component.m_237115_("screen.taov_core.wharf.ship_pos_unknown");
            widgets.add(posLbl);
            ly += 12;
            if (entry.data().hasHarbor) {
               Label harborLbl = new Label(lx, ly, Component.m_237119_()).withShadow();
               harborLbl.text = Component.m_237110_(
                  "screen.taov_core.wharf.harbor_pos",
                  new Object[]{entry.data().harborPos.m_123341_(), entry.data().harborPos.m_123342_(), entry.data().harborPos.m_123343_()}
               );
               widgets.add(harborLbl);
               ly += 12;
            }

            ly += 4;
            Button setHarborBtn = Button.m_253074_(
                  Component.m_237115_("screen.taov_core.wharf.set_harbor"), btn -> TaovNetworks.CHANNEL.sendToServer(new WharfSetHarborC2S(this.pos, shipId))
               )
               .m_252987_(lx, ly, 130, 20)
               .m_253136_();
            widgets.add(setHarborBtn);
            ly += 24;
            Button catchBackBtn = Button.m_253074_(
                  Component.m_237115_("screen.taov_core.wharf.catch_back"),
                  btn -> TaovNetworks.CHANNEL.sendToServer(new WharfCatchShipBackC2S(this.pos, shipId))
               )
               .m_252987_(lx, ly, 130, 20)
               .m_253136_();
            widgets.add(catchBackBtn);
            ly += 24;
            Button setStaticBtn = Button.m_253074_(
                  Component.m_237115_("screen.taov_core.wharf" + (entry.isStatic() ? ".unset_static" : ".set_static")),
                  btn -> TaovNetworks.CHANNEL.sendToServer(new WharfSetStaticC2S(this.pos, shipId, !entry.isStatic()))
               )
               .m_252987_(lx, ly, 130, 20)
               .m_253136_();
            setStaticBtn.f_93623_ = entry.loaded();
            widgets.add(setStaticBtn);
            this.pagedComponent.addPage(widgets);
         }
      }

      this.pagedComponent.init(pcX, pcY, pcW, pcH, x$0 -> {
         AbstractWidget var10000 = (AbstractWidget)this.m_142416_(x$0);
      }, x$0 -> this.m_169411_(x$0));
   }

   protected void renderWindow(GuiGraphics g, int mouseX, int mouseY, float partialTicks) {
      int x = this.guiLeft;
      int y = this.guiTop;
      TaovGUIUtil.drawGraph(BACKGROUND, g, x, y, x + this.windowWidth, y + this.windowHeight);
      g.m_280614_(this.f_96547_, Component.m_237115_("screen.taov_core.wharf.title"), x + 20, y + 12, 723723, false);
      g.m_280614_(this.f_96547_, Component.m_237110_("screen.taov_core.wharf.count", new Object[]{this.entries.size()}), x + 200, y + 12, 3355443, false);
      this.pagedComponent.render(g, mouseX, mouseY, partialTicks);
   }

   public boolean m_7043_() {
      return false;
   }
}
