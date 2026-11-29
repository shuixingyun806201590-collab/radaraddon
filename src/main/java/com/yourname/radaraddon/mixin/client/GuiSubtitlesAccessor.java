package com.yourname.radaraddon.mixin.client;

import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.components.SubtitleOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Gui.class)
public interface GuiSubtitlesAccessor {
    @Accessor("subtitleOverlay")
    SubtitleOverlay radaraddon$flightSubtitles();
}
