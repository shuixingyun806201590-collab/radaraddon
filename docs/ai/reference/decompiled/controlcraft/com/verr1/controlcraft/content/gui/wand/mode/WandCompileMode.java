/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.player.LocalPlayer
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.phys.AABB
 */
package com.verr1.controlcraft.content.gui.wand.mode;

import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractDualSelectionMode;
import com.verr1.controlcraft.foundation.api.IWandMode;
import com.verr1.controlcraft.foundation.data.WandSelection;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.foundation.network.packets.specific.CimulinkCompilePacket;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

public class WandCompileMode
extends WandAbstractDualSelectionMode {
    public static final String ID = "circuit_compile";
    public static WandCompileMode instance;

    public static void createInstance() {
        instance = new WandCompileMode();
    }

    @Override
    public IWandMode getInstance() {
        return instance;
    }

    @Override
    public String getID() {
        return ID;
    }

    @Override
    public void tick() {
        LocalPlayer player = Minecraft.m_91087_().f_91074_;
        if (player == null) {
            return;
        }
        if (this.x != WandSelection.NULL && this.y == WandSelection.NULL) {
            ClientOutliner.drawOutline(this.x.pos(), 11192882, "source");
        }
        if (this.y != WandSelection.NULL) {
            int min_x = Math.min(this.x.pos().m_123341_(), this.y.pos().m_123341_());
            int min_y = Math.min(this.x.pos().m_123342_(), this.y.pos().m_123342_());
            int min_z = Math.min(this.x.pos().m_123343_(), this.y.pos().m_123343_());
            int max_x = Math.max(this.x.pos().m_123341_(), this.y.pos().m_123341_());
            int max_y = Math.max(this.x.pos().m_123342_(), this.y.pos().m_123342_());
            int max_z = Math.max(this.x.pos().m_123343_(), this.y.pos().m_123343_());
            ClientOutliner.drawOutline(new AABB((double)min_x, (double)min_y, (double)min_z, (double)(max_x + 1), (double)(max_y + 1), (double)(max_z + 1)), 16763764, "deploy", 0.2f, 0.2f);
        }
    }

    @Override
    protected void confirm(WandSelection x, WandSelection y) {
        if (x == WandSelection.NULL || y == WandSelection.NULL) {
            return;
        }
        BlockPos sel0 = x.pos();
        BlockPos sel1 = y.pos();
        CimulinkCompilePacket p = new CimulinkCompilePacket(sel0, sel1);
        ControlCraftPackets.getChannel().sendToServer((Object)p);
    }
}

