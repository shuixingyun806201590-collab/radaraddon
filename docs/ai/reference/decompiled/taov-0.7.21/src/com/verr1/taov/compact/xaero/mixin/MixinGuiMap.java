package com.verr1.taov.compact.xaero.mixin;

import com.verr1.taov.compact.xaero.ClientBattleCache;
import com.verr1.taov.compact.xaero.ClientFactionCache;
import com.verr1.taov.compact.xaero.ClientFleetCache;
import com.verr1.taov.compact.xaero.XaeroMapRenderUtils;
import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.worldmap.BattleRenderEntry;
import com.verr1.taov.network.packets.worldmap.FactionRenderEntry;
import com.verr1.taov.network.packets.worldmap.FleetRenderEntry;
import com.verr1.taov.network.packets.worldmap.WorldMapCheckBattleC2S;
import com.verr1.taov.network.packets.worldmap.WorldMapCheckFleetC2S;
import com.verr1.taov.network.packets.worldmap.WorldMapCheckIslandC2S;
import com.verr1.taov.util.TaovNameUtils;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xaero.map.gui.GuiMap;
import xaero.map.gui.IRightClickableElement;
import xaero.map.gui.ScreenBase;
import xaero.map.gui.dropdown.rightclick.RightClickOption;

@Mixin(
   value = {GuiMap.class},
   remap = false
)
public abstract class MixinGuiMap extends ScreenBase implements IRightClickableElement {
   private static final ResourceLocation FLEET_ICON = new ResourceLocation("taov_core", "textures/gui/icon_fleet.png");
   private static final int METROPOLITAN_LINE_GAP = 10;
   @Shadow
   private int rightClickX;
   @Shadow
   private int rightClickY;
   @Shadow
   private int rightClickZ;
   @Shadow
   private double cameraX;
   @Shadow
   private double cameraZ;
   @Shadow
   private double scale;

   protected MixinGuiMap(Screen parent, Screen escape, Component titleIn) {
      super(parent, escape, titleIn);
   }

   @Inject(
      method = {"getRightClickOptions"},
      at = {@At("RETURN")}
   )
   private void addHighlightOption(CallbackInfoReturnable<ArrayList<RightClickOption>> cir) {
      LocalPlayer player = Minecraft.m_91087_().f_91074_;
      if (player != null) {
         final BlockPos clickedPos = new BlockPos(this.rightClickX, this.rightClickY, this.rightClickZ);
         ArrayList<RightClickOption> options = (ArrayList<RightClickOption>)cir.getReturnValue();
         options.add(new RightClickOption("taov_core.gui.xaero_right_click_open_island", options.size(), this) {
            public void onAction(Screen screen) {
               TaovNetworks.CHANNEL.sendToServer(new WorldMapCheckIslandC2S(clickedPos));
            }
         });
         options.add(new RightClickOption("taov_core.gui.xaero_right_click_open_battle", options.size(), this) {
            public void onAction(Screen screen) {
               TaovNetworks.CHANNEL.sendToServer(new WorldMapCheckBattleC2S(clickedPos));
            }
         });
         options.add(new RightClickOption("taov_core.gui.xaero_right_click_open_fleet", options.size(), this) {
            public void onAction(Screen screen) {
               TaovNetworks.CHANNEL.sendToServer(new WorldMapCheckFleetC2S(clickedPos));
            }
         });
      }
   }

   @Inject(
      method = {"render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"},
      at = {@At("TAIL")},
      remap = true
   )
   private void renderBattleOverlay(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
      double cx = (double)this.f_96543_ / 2.0;
      double cy = (double)this.f_96544_ / 2.0;
      double guiScale = Minecraft.m_91087_().m_91268_().m_85449_();
      double logicalScale = this.scale / guiScale;

      for (BattleRenderEntry entry : ClientBattleCache.getAll()) {
         double screenX = cx + ((double)entry.posX() - this.cameraX) * logicalScale;
         double screenY = cy + ((double)entry.posZ() - this.cameraZ) * logicalScale;
         double screenRadius = (double)entry.range() * logicalScale;
         if (!(screenX + screenRadius < 0.0)
            && !(screenX - screenRadius > (double)this.f_96543_)
            && !(screenY + screenRadius < 0.0)
            && !(screenY - screenRadius > (double)this.f_96544_)) {
            XaeroMapRenderUtils.drawFilledRect(
               guiGraphics, screenX - screenRadius, screenY - screenRadius, screenX + screenRadius, screenY + screenRadius, 636636485
            );
            XaeroMapRenderUtils.drawRectOutline(
               guiGraphics,
               screenX - screenRadius,
               screenY - screenRadius,
               screenX + screenRadius,
               screenY + screenRadius,
               Math.max(0.5, screenRadius * 0.02),
               -857864441
            );
            if (screenRadius > 20.0) {
               Component label = buildLabel(entry);
               int textX = (int)screenX - Minecraft.m_91087_().f_91062_.m_92852_(label) / 2;
               int textY = (int)screenY - 4;
               guiGraphics.m_280614_(Minecraft.m_91087_().f_91062_, label, textX + 1, textY + 1, Integer.MIN_VALUE, false);
               guiGraphics.m_280614_(Minecraft.m_91087_().f_91062_, label, textX, textY, -8892, false);
               guiGraphics.m_280614_(
                  Minecraft.m_91087_().f_91062_,
                  Component.m_237115_("minimap.taov_core.battle.type." + entry.battleType().name().toLowerCase()),
                  textX,
                  textY + 12,
                  -8892,
                  false
               );
            }
         }
      }

      for (FleetRenderEntry entryx : ClientFleetCache.getAll()) {
         double screenX = cx + ((double)entryx.posX() - this.cameraX) * logicalScale;
         double screenY = cy + ((double)entryx.posZ() - this.cameraZ) * logicalScale;
         double screenRadius = (double)entryx.range() * logicalScale;
         if (!(screenX + screenRadius < 0.0)
            && !(screenX - screenRadius > (double)this.f_96543_)
            && !(screenY + screenRadius < 0.0)
            && !(screenY - screenRadius > (double)this.f_96544_)) {
            double half = screenRadius * 0.2;
            XaeroMapRenderUtils.drawTexturedRect(guiGraphics, FLEET_ICON, screenX - half, screenY - half, screenX + half, screenY + half, 0.75F);
         }
      }

      for (FactionRenderEntry faction : ClientFactionCache.getAll()) {
         int lineColor = XaeroMapRenderUtils.factionColor(faction.factionId(), 153);
         int textColor = XaeroMapRenderUtils.factionColor(faction.factionId(), 255);
         BlockPos capitalPos = BlockPos.m_122022_(faction.factionId());
         double capitalX = cx + ((double)capitalPos.m_123341_() - this.cameraX) * logicalScale;
         double capitalZ = cy + ((double)capitalPos.m_123343_() - this.cameraZ) * logicalScale;

         for (long islandKey : faction.islands()) {
            BlockPos islandPos = BlockPos.m_122022_(islandKey);
            double islandX = cx + ((double)islandPos.m_123341_() - this.cameraX) * logicalScale;
            double islandZ = cy + ((double)islandPos.m_123343_() - this.cameraZ) * logicalScale;
            XaeroMapRenderUtils.drawLine(guiGraphics, capitalX, capitalZ, islandX, islandZ, Math.max(1.0, logicalScale * 6.0), lineColor);
         }

         Component nameLabel = TaovNameUtils.getFactionDisplayName(faction.name1(), faction.name2());
         int nameW = Minecraft.m_91087_().f_91062_.m_92852_(nameLabel);
         int nameX = (int)capitalX - nameW / 2;
         int nameY = (int)capitalZ + 6;
         guiGraphics.m_280614_(Minecraft.m_91087_().f_91062_, nameLabel, nameX + 1, nameY + 1, Integer.MIN_VALUE, false);
         guiGraphics.m_280614_(Minecraft.m_91087_().f_91062_, nameLabel, nameX, nameY, textColor, false);
         if (faction.hasMetropolitan()) {
            Component metropolitanLabel = Component.m_237110_("minimap.taov_core.faction.metropolitan", new Object[]{faction.metropolitanTeam()});
            int metroW = Minecraft.m_91087_().f_91062_.m_92852_(metropolitanLabel);
            int metroX = (int)capitalX - metroW / 2;
            int metroY = nameY - 10;
            guiGraphics.m_280614_(Minecraft.m_91087_().f_91062_, metropolitanLabel, metroX + 1, metroY + 1, Integer.MIN_VALUE, false);
            guiGraphics.m_280614_(Minecraft.m_91087_().f_91062_, metropolitanLabel, metroX, metroY, textColor, false);
         }
      }
   }

   private static Component buildLabel(BattleRenderEntry entry) {
      return Component.m_237110_("minimap.taov_core.battle.display", new Object[]{entry.strength()});
   }
}
