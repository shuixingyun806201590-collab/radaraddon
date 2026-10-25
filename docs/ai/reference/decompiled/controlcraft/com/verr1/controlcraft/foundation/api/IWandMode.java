/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.AllIcons
 *  net.minecraft.network.chat.Component
 */
package com.verr1.controlcraft.foundation.api;

import com.simibubi.create.foundation.gui.AllIcons;
import com.verr1.controlcraft.foundation.data.WandSelection;
import java.util.List;
import net.minecraft.network.chat.Component;

public interface IWandMode {
    public IWandMode getInstance();

    public String getID();

    public boolean isRunning();

    default public void onSelection(WandSelection selection) {
    }

    default public void onConfirm() {
    }

    default public void onClear() {
    }

    default public void onDeselect() {
    }

    default public void onTick() {
    }

    default public String tickCallBackInfo() {
        return "";
    }

    default public List<Component> getDescription() {
        return List.of();
    }

    default public AllIcons getIcon() {
        return new AllIcons(0, 0);
    }
}

