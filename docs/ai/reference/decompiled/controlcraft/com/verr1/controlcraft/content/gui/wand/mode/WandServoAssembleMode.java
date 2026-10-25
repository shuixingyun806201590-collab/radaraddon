/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.player.LocalPlayer
 *  net.minecraft.core.Direction
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 */
package com.verr1.controlcraft.content.gui.wand.mode;

import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractDualSelectionMode;
import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractMultipleSelectionMode;
import com.verr1.controlcraft.foundation.api.operatable.IBruteConnectable;
import com.verr1.controlcraft.foundation.data.WandSelection;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.foundation.network.packets.GenericServerPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.type.WandModesType;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MinecraftUtils;
import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(value=Dist.CLIENT)
public class WandServoAssembleMode
extends WandAbstractDualSelectionMode {
    public static final String ID = "servo_assemble";
    public static WandServoAssembleMode instance;

    public static void createInstance() {
        instance = new WandServoAssembleMode();
    }

    @Override
    public WandServoAssembleMode getInstance() {
        return instance;
    }

    @Override
    public String getID() {
        return ID;
    }

    @Override
    public void onSelection(WandSelection selection) {
        BlockEntity be;
        if (this.state == WandAbstractMultipleSelectionMode.State.TO_SELECT_X && !((be = Minecraft.m_91087_().f_91074_.m_9236_().getExistingBlockEntity(selection.pos())) instanceof IBruteConnectable)) {
            return;
        }
        if (this.state == WandAbstractMultipleSelectionMode.State.TO_SELECT_Y && selection.pos().equals((Object)this.x.pos())) {
            return;
        }
        super.onSelection(selection);
    }

    @Override
    public void tick() {
        LocalPlayer player = Minecraft.m_91087_().f_91074_;
        if (player == null) {
            return;
        }
        if (this.x == WandSelection.NULL) {
            return;
        }
        BlockEntity be = Minecraft.m_91087_().f_91074_.m_9236_().getExistingBlockEntity(this.x.pos());
        if (!(be instanceof IBruteConnectable)) {
            return;
        }
        IBruteConnectable servo = (IBruteConnectable)be;
        Direction face = servo.getForward();
        ClientOutliner.drawOutline(this.x.pos(), face, Color.RED.getRGB(), "source");
        if (this.y != WandSelection.NULL) {
            ClientOutliner.drawOutline(this.y.pos(), this.y.face(), Color.YELLOW.getRGB(), "deploy");
        }
    }

    @Override
    public String tickCallBackInfo() {
        return WandModesType.SERVO.tickCallBackInfo(this.state).getString();
    }

    @Override
    protected void confirm(WandSelection x, WandSelection y) {
        if (x == WandSelection.NULL) {
            return;
        }
        BlockEntity be = Minecraft.m_91087_().f_91074_.m_9236_().getExistingBlockEntity(x.pos());
        if (!(be instanceof IBruteConnectable)) {
            return;
        }
        IBruteConnectable servo = (IBruteConnectable)be;
        Direction face = servo.getForward();
        GenericServerPacket p = new GenericServerPacket.builder(RegisteredPacketType.CONNECT).withLong(x.pos().m_121878_()).withLong(servo.getForward().ordinal()).withLong(servo.getAlign().ordinal()).withLong(y.pos().m_121878_()).withLong(MinecraftUtils.getVerticalDirectionSimple(y.face()).ordinal()).withLong(y.face().ordinal()).withLong(y.face().ordinal()).withLong(MinecraftUtils.getVerticalDirectionSimple(y.face()).ordinal()).build();
        ControlCraftPackets.getChannel().sendToServer((Object)p);
    }
}

