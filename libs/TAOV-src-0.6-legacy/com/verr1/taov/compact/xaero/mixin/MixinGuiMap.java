package com.verr1.taov.compact.xaero.mixin;

import com.verr1.taov.network.TaovNetworks;
import com.verr1.taov.network.packets.worldmap.WorldMapCheckBattleC2S;
import com.verr1.taov.network.packets.worldmap.WorldMapCheckIslandC2S;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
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
   @Shadow
   private int rightClickX;
   @Shadow
   private int rightClickY;
   @Shadow
   private int rightClickZ;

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
      }
   }
}
