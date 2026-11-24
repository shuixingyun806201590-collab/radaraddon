package com.verr1.taov.compact.xaero.mixin;

import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.hud.minimap.module.MinimapRenderer;
import xaero.hud.minimap.module.MinimapSession;
import xaero.hud.render.module.ModuleRenderContext;

@Mixin(
   value = {MinimapRenderer.class},
   remap = false
)
public class MixinMinimapRenderer {
   @Inject(
      method = {"render(Lxaero/hud/minimap/module/MinimapSession;Lxaero/hud/render/module/ModuleRenderContext;Lnet/minecraft/client/gui/GuiGraphics;F)V"},
      at = {@At("TAIL")},
      remap = false
   )
   private void renderBattleOverlay(MinimapSession session, ModuleRenderContext context, GuiGraphics guiGraphics, float partialTick, CallbackInfo ci) {
   }
}
