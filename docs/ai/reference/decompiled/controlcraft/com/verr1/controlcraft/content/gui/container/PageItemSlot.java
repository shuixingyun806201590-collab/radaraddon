/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraftforge.items.IItemHandler
 *  net.minecraftforge.items.SlotItemHandler
 */
package com.verr1.controlcraft.content.gui.container;

import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.SlotItemHandler;

public class PageItemSlot
extends SlotItemHandler {
    protected boolean active = true;
    public int page = 0;
    public int line = 0;

    public PageItemSlot(IItemHandler itemHandler, int index, int xPosition, int yPosition) {
        super(itemHandler, index, xPosition, yPosition);
    }

    public PageItemSlot(IItemHandler itemHandler, int index, int xPosition, int yPosition, boolean isActive) {
        super(itemHandler, index, xPosition, yPosition);
        this.setActive(isActive);
    }

    public PageItemSlot withPage(int page) {
        this.page = page;
        return this;
    }

    public PageItemSlot withLine(int line) {
        this.line = line;
        return this;
    }

    public PageItemSlot active(boolean active) {
        this.active = active;
        return this;
    }

    public boolean m_6659_() {
        return this.active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}

