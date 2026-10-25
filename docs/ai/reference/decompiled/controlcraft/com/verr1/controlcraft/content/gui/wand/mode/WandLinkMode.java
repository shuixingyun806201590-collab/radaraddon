/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.ChatFormatting
 *  net.minecraft.client.Minecraft
 *  net.minecraft.network.chat.Component
 *  net.minecraft.network.chat.MutableComponent
 *  net.minecraft.world.level.Level
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Vector3dc
 *  org.joml.primitives.AABBdc
 */
package com.verr1.controlcraft.content.gui.wand.mode;

import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractDualSelectionMode;
import com.verr1.controlcraft.foundation.api.IWandMode;
import com.verr1.controlcraft.foundation.data.WandSelection;
import com.verr1.controlcraft.foundation.data.links.BlockPort;
import com.verr1.controlcraft.foundation.data.links.ClientViewContext;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.foundation.managers.render.CimulinkRenderCenter;
import com.verr1.controlcraft.foundation.network.packets.specific.CimulinkLinkPacket;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MathUtils;
import java.awt.Color;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;
import org.joml.primitives.AABBdc;

public class WandLinkMode
extends WandAbstractDualSelectionMode {
    public static final String ID = "wand_link_mode";
    public static WandLinkMode instance;

    public static void createInstance() {
        instance = new WandLinkMode();
    }

    @Override
    public IWandMode getInstance() {
        return instance;
    }

    @Nullable
    public static ClientViewContext computeContext(WandSelection ws) {
        if (Minecraft.m_91087_().f_91073_ == null) {
            return null;
        }
        return CimulinkRenderCenter.computeContextUntransformed(ws.pos(), ws.location(), (Level)Minecraft.m_91087_().f_91073_);
    }

    @Override
    public void tick() {
        this.tickSelected(this.x, "x_sel");
        this.tickSelected(this.y, "y_sel");
    }

    public static List<MutableComponent> makeHoverTip(ClientViewContext cvc) {
        MutableComponent in = Component.m_237113_((String)cvc.portName()).m_130938_(s -> s.m_131140_(ChatFormatting.GREEN));
        MutableComponent port = Component.m_237113_((String)"Port: ").m_130938_(s -> s.m_131136_(Boolean.valueOf(true)).m_131140_(ChatFormatting.DARK_AQUA));
        MutableComponent placeHolder = Component.m_237113_((String)"");
        return List.of(placeHolder, placeHolder, port.m_7220_((Component)in));
    }

    public void tickSelected(WandSelection sel, String slot) {
        if (sel.equals(WandSelection.NULL)) {
            return;
        }
        ClientViewContext cvc = WandLinkMode.computeContext(sel);
        if (cvc == null) {
            return;
        }
        Color c = cvc.isInput() != false ? Color.GREEN.darker() : Color.RED.darker();
        ClientOutliner.drawOutline(ValkyrienSkies.toMinecraft((AABBdc)MathUtils.centerWithRadius((Vector3dc)ValkyrienSkies.toJOML(cvc.portPos()), 0.05)), c.getRGB(), slot, 0.4, 0.0625);
    }

    @Override
    public String getID() {
        return ID;
    }

    @Override
    protected void confirm(WandSelection x, WandSelection y) {
        if (x == WandSelection.NULL || y == WandSelection.NULL) {
            return;
        }
        ClientViewContext xc = WandLinkMode.computeContext(x);
        ClientViewContext yc = WandLinkMode.computeContext(y);
        if (xc == null || yc == null) {
            return;
        }
        if (xc.isInput() == yc.isInput()) {
            Optional.ofNullable(Minecraft.m_91087_().f_91074_).ifPresent(p -> p.m_213846_((Component)Component.m_237113_((String)"can not link 2 input/output port together")));
        }
        BlockPort xp = xc.toPort((Level)Minecraft.m_91087_().f_91073_);
        BlockPort yp = yc.toPort((Level)Minecraft.m_91087_().f_91073_);
        CimulinkLinkPacket p2 = xc.isInput() != false ? new CimulinkLinkPacket(xp, yp) : new CimulinkLinkPacket(yp, xp);
        ControlCraftPackets.getChannel().sendToServer((Object)p2);
    }
}

