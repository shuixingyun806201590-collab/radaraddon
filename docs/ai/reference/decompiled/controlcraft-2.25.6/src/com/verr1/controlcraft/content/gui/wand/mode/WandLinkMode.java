package com.verr1.controlcraft.content.gui.wand.mode;

import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractDualSelectionMode;
import com.verr1.controlcraft.foundation.api.IWandMode;
import com.verr1.controlcraft.foundation.data.WandSelection;
import com.verr1.controlcraft.foundation.data.links.BlockPort;
import com.verr1.controlcraft.foundation.data.links.ClientViewContext;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.foundation.managers.render.CimulinkRenderCenter;
import com.verr1.controlcraft.foundation.network.packets.specific.CimulinkLinkPacket;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MathUtils;
import java.awt.Color;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.Nullable;

public class WandLinkMode extends WandAbstractDualSelectionMode {
   public static final String ID = "wand_link_mode";
   public static WandLinkMode instance;

   public static void createInstance() {
      instance = new WandLinkMode();
   }

   @Override
   public IWandMode getInstance() {
      return instance;
   }

   @Nullable
   public static ClientViewContext computeContext(WandSelection ws) {
      return Minecraft.m_91087_().f_91073_ == null
         ? null
         : CimulinkRenderCenter.computeContextUntransformed(ws.pos(), ws.location(), Minecraft.m_91087_().f_91073_);
   }

   @Override
   public void tick() {
      this.tickSelected(this.x, "x_sel");
      this.tickSelected(this.y, "y_sel");
   }

   public static List<MutableComponent> makeHoverTip(ClientViewContext cvc) {
      MutableComponent in = Component.m_237113_(cvc.portName()).m_130938_(s -> s.m_131140_(ChatFormatting.GREEN));
      MutableComponent port = Component.m_237113_("Port: ").m_130938_(s -> s.m_131136_(true).m_131140_(ChatFormatting.DARK_AQUA));
      MutableComponent placeHolder = Component.m_237113_("");
      return List.of(placeHolder, placeHolder, port.m_7220_(in));
   }

   public void tickSelected(WandSelection sel, String slot) {
      if (!sel.equals(WandSelection.NULL)) {
         ClientViewContext cvc = computeContext(sel);
         if (cvc != null) {
            Color c = cvc.isInput() ? Color.GREEN.darker() : Color.RED.darker();
            ClientOutliner.drawOutline(
               ValkyrienSkies.toMinecraft(MathUtils.centerWithRadius(ValkyrienSkies.toJOML(cvc.portPos()), 0.05)), c.getRGB(), slot, 0.4, 0.0625
            );
         }
      }
   }

   @Override
   public String getID() {
      return "wand_link_mode";
   }

   @Override
   protected void confirm(WandSelection x, WandSelection y) {
      if (x != WandSelection.NULL && y != WandSelection.NULL) {
         ClientViewContext xc = computeContext(x);
         ClientViewContext yc = computeContext(y);
         if (xc != null && yc != null) {
            if (xc.isInput() == yc.isInput()) {
               Optional.ofNullable(Minecraft.m_91087_().f_91074_)
                  .ifPresent(px -> px.m_213846_(Component.m_237113_("can not link 2 input/output port together")));
            }

            BlockPort xp = xc.toPort(Minecraft.m_91087_().f_91073_);
            BlockPort yp = yc.toPort(Minecraft.m_91087_().f_91073_);
            CimulinkLinkPacket p = xc.isInput() ? new CimulinkLinkPacket(xp, yp) : new CimulinkLinkPacket(yp, xp);
            ControlCraftPackets.getChannel().sendToServer(p);
         }
      }
   }
}
