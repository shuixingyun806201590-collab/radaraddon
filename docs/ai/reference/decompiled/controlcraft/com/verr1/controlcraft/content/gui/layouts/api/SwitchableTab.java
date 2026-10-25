/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.gui.components.tabs.Tab
 */
package com.verr1.controlcraft.content.gui.layouts.api;

import com.verr1.controlcraft.content.gui.layouts.api.TabListener;
import net.minecraft.client.gui.components.tabs.Tab;

public interface SwitchableTab
extends TabListener,
Tab {
    public void onScreenInit();

    public void apply();

    public void syncUI();
}

