/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.multiplayer.ClientLevel
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.phys.Vec3
 *  org.joml.Vector3dc
 *  org.joml.primitives.AABBdc
 */
package com.verr1.controlcraft.content.gui.wand.mode;

import com.verr1.controlcraft.content.gui.wand.mode.WandLinkMode;
import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractMultipleSelectionMode;
import com.verr1.controlcraft.foundation.api.IWandMode;
import com.verr1.controlcraft.foundation.data.WandSelection;
import com.verr1.controlcraft.foundation.data.links.ClientViewContext;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.foundation.managers.render.CimulinkRenderCenter;
import com.verr1.controlcraft.foundation.network.packets.GenericServerPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.MinecraftUtils;
import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3dc;
import org.joml.primitives.AABBdc;

public class WandDelinkMode
extends WandAbstractMultipleSelectionMode {
    public static WandDelinkMode instance;

    public static void createInstance() {
        instance = new WandDelinkMode();
    }

    @Override
    public IWandMode getInstance() {
        return instance;
    }

    @Override
    public String getID() {
        return "delink";
    }

    @Override
    protected void tick() {
        this.tickLooking();
    }

    public void tickLooking() {
        Vec3 lookingAtVec = MinecraftUtils.lookingAtVec();
        BlockPos lookingAtPos = MinecraftUtils.lookingAtPos();
        ClientLevel level = Minecraft.m_91087_().f_91073_;
        if (lookingAtPos == null || lookingAtVec == null || level == null) {
            return;
        }
        ClientViewContext cvc = CimulinkRenderCenter.computeContext(lookingAtPos, lookingAtVec, (Level)level);
        if (cvc == null) {
            return;
        }
        Color c = cvc.isInput() != false ? Color.GREEN.darker() : Color.RED.darker();
        ClientOutliner.drawOutline(ValkyrienSkies.toMinecraft((AABBdc)MathUtils.centerWithRadius((Vector3dc)ValkyrienSkies.toJOML(cvc.portPos()), 0.05)), c.getRGB(), "link_looking", 0.4, 0.0625);
    }

    @Override
    public void onSelection(WandSelection selection) {
        ClientViewContext cvc = WandLinkMode.computeContext(selection);
        if (cvc == null) {
            return;
        }
        GenericServerPacket p = new GenericServerPacket.builder(RegisteredPacketType.DELINK).withLong(cvc.pos().m_121878_()).withUtf8(cvc.portName()).withBoolean(cvc.isInput()).build();
        ControlCraftPackets.getChannel().sendToServer((Object)p);
    }
}

