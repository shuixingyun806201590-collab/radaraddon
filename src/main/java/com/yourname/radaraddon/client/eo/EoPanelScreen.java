package com.yourname.radaraddon.client.eo;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Panels retain the pod session but own mouse input while open. */
public abstract class EoPanelScreen extends Screen {
    protected EoPanelScreen(Component title) { super(title); }
    @Override public boolean isPauseScreen() { return false; }
}
