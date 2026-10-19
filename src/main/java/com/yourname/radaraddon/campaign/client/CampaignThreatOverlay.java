package com.yourname.radaraddon.campaign.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/** Registered above all HUD layers; draws {@link CampaignThreatHud}. */
public final class CampaignThreatOverlay implements IGuiOverlay {
    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int width, int height) {
        CampaignThreatHud.render(graphics, width, height);
    }
}
