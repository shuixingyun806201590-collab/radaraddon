/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.menu.GhostItemMenu
 *  net.minecraft.network.FriendlyByteBuf
 *  net.minecraft.world.entity.player.Inventory
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.inventory.ClickType
 *  net.minecraft.world.inventory.MenuType
 *  net.minecraft.world.inventory.Slot
 *  net.minecraftforge.items.IItemHandler
 *  net.minecraftforge.items.ItemStackHandler
 */
package com.verr1.controlcraft.foundation.cimulink.game.misc;

import com.simibubi.create.foundation.gui.menu.GhostItemMenu;
import com.verr1.controlcraft.content.gui.container.PageItemSlot;
import com.verr1.controlcraft.content.links.integration.CircuitBlockEntity;
import com.verr1.controlcraft.content.links.integration.WrappedChannel;
import com.verr1.controlcraft.registry.ControlCraftMenuTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;

public class CircuitWirelessMenu
extends GhostItemMenu<WrappedChannel> {
    public CircuitWirelessMenu(MenuType<?> type, int id, Inventory inv, FriendlyByteBuf extraData) {
        super(type, id, inv, extraData);
    }

    public CircuitWirelessMenu(MenuType<?> type, int id, Inventory inv, WrappedChannel contentHolder) {
        super(type, id, inv, (Object)contentHolder);
    }

    public static CircuitWirelessMenu create(int id, Inventory inv, WrappedChannel packet) {
        return new CircuitWirelessMenu((MenuType)ControlCraftMenuTypes.CIRCUIT.get(), id, inv, packet);
    }

    protected ItemStackHandler createGhostInventory() {
        return CircuitBlockEntity.getFrequencyItems((WrappedChannel)this.contentHolder);
    }

    protected boolean allowRepeats() {
        return true;
    }

    protected WrappedChannel createOnClient(FriendlyByteBuf extraData) {
        return new WrappedChannel(extraData);
    }

    public void setPage(int page) {
        this.f_38839_.stream().filter(PageItemSlot.class::isInstance).map(PageItemSlot.class::cast).forEach(s -> s.setActive(s.page == page));
    }

    public void setPage(int page, int maxLine) {
        this.f_38839_.stream().filter(PageItemSlot.class::isInstance).map(PageItemSlot.class::cast).forEach(s -> s.setActive(s.page == page && s.line < maxLine));
    }

    protected void addSlots() {
        this.addPlayerSlots(48, 155);
        int totalPages = (((WrappedChannel)this.contentHolder).size() - 1) / 6 + 1;
        int x = 12;
        int y = 4;
        int slot = 0;
        for (int p = 0; p < totalPages; ++p) {
            for (int row = 0; row < 6; ++row) {
                for (int column = 0; column < 2 && slot < this.ghostInventory.getSlots(); ++column) {
                    this.m_38897_((Slot)new PageItemSlot((IItemHandler)this.ghostInventory, slot++, x + column * 18, y + row * 18).withPage(p).withLine(row).active(p == 0));
                }
            }
        }
    }

    public void m_150399_(int slotId, int dragType, ClickType clickTypeIn, Player player) {
        if (slotId == this.playerInventory.f_35977_ && clickTypeIn != ClickType.THROW) {
            return;
        }
        super.m_150399_(slotId, dragType, clickTypeIn, player);
    }

    public boolean m_6875_(Player playerIn) {
        return true;
    }

    protected void saveData(WrappedChannel contentHolder) {
        contentHolder.serialize(this.ghostInventory.serializeNBT());
    }
}

