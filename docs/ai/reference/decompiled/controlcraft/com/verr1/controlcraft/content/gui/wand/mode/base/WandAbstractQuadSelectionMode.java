/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.player.LocalPlayer
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 */
package com.verr1.controlcraft.content.gui.wand.mode.base;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractMultipleSelectionMode;
import com.verr1.controlcraft.foundation.data.WandSelection;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(value=Dist.CLIENT)
public abstract class WandAbstractQuadSelectionMode
extends WandAbstractMultipleSelectionMode {
    protected WandAbstractQuadSelectionMode() {
    }

    @Override
    public void onSelection(WandSelection selection) {
        switch (this.state) {
            case TO_SELECT_X: {
                this.x = selection;
                this.next_state = WandAbstractMultipleSelectionMode.State.TO_SELECT_Y;
                break;
            }
            case TO_SELECT_Y: {
                this.y = selection;
                this.next_state = WandAbstractMultipleSelectionMode.State.TO_SELECT_Z;
                break;
            }
            case TO_SELECT_Z: {
                this.z = selection;
                this.next_state = WandAbstractMultipleSelectionMode.State.TO_SELECT_W;
                break;
            }
            case TO_SELECT_W: {
                this.w = selection;
                this.next_state = WandAbstractMultipleSelectionMode.State.TO_CONFIRM;
            }
        }
        this.state = this.next_state;
    }

    @Override
    public void onConfirm() {
        switch (this.state) {
            case TO_SELECT_X: 
            case TO_SELECT_Y: 
            case TO_SELECT_Z: 
            case TO_SELECT_W: {
                break;
            }
            case TO_CONFIRM: {
                this.confirm();
                this.clear();
                this.next_state = WandAbstractMultipleSelectionMode.State.TO_SELECT_X;
            }
        }
        this.state = this.next_state;
    }

    @Override
    public void tick() {
        LocalPlayer player = Minecraft.m_91087_().f_91074_;
        if (player == null) {
            return;
        }
        if (this.x != WandSelection.NULL) {
            ClientOutliner.drawOutline(this.x.pos(), this.x.face(), 11192882, "x");
        }
        if (this.y != WandSelection.NULL) {
            ClientOutliner.drawOutline(this.y.pos(), this.y.face(), 16763764, "y");
        }
        if (this.z != WandSelection.NULL) {
            ClientOutliner.drawOutline(this.z.pos(), this.z.face(), 0xAABBCC, "z");
        }
        if (this.w != WandSelection.NULL) {
            ClientOutliner.drawOutline(this.w.pos(), this.w.face(), 0xFF66CC, "w");
        }
    }

    private void confirm() {
        if (this.x == WandSelection.NULL || this.y == WandSelection.NULL || this.z == WandSelection.NULL || this.w == WandSelection.NULL) {
            ControlCraft.LOGGER.info("Invalid state");
            return;
        }
        this.confirm(this.x, this.y, this.z, this.w);
    }

    protected abstract void confirm(WandSelection var1, WandSelection var2, WandSelection var3, WandSelection var4);

    @Override
    public abstract String getID();
}

