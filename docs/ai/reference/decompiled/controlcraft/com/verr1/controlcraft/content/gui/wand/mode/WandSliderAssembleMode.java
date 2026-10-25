/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.player.LocalPlayer
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 */
package com.verr1.controlcraft.content.gui.wand.mode;

import com.verr1.controlcraft.content.blocks.slider.AbstractSlider;
import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractMultipleSelectionMode;
import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractTripleSelectionMode;
import com.verr1.controlcraft.foundation.api.IWandMode;
import com.verr1.controlcraft.foundation.api.operatable.IBruteConnectable;
import com.verr1.controlcraft.foundation.data.WandSelection;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.foundation.network.packets.GenericServerPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.type.WandModesType;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import java.awt.Color;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@OnlyIn(value=Dist.CLIENT)
public class WandSliderAssembleMode
extends WandAbstractTripleSelectionMode {
    public static final String ID = "slider_assemble";
    public static WandSliderAssembleMode instance;

    @Override
    public IWandMode getInstance() {
        return instance;
    }

    public static void createInstance() {
        instance = new WandSliderAssembleMode();
    }

    @Override
    public void onSelection(WandSelection selection) {
        BlockEntity be;
        if (this.state == WandAbstractMultipleSelectionMode.State.TO_SELECT_X && !((be = Minecraft.m_91087_().f_91074_.m_9236_().getExistingBlockEntity(selection.pos())) instanceof AbstractSlider)) {
            return;
        }
        if (this.state == WandAbstractMultipleSelectionMode.State.TO_SELECT_Y && selection.pos().equals((Object)this.x.pos())) {
            return;
        }
        if (this.state == WandAbstractMultipleSelectionMode.State.TO_SELECT_Z && (selection.face() == this.y.face() || selection.face() == this.y.face().m_122424_())) {
            return;
        }
        super.onSelection(selection);
    }

    @Override
    protected void confirm(WandSelection x, WandSelection y, WandSelection z) {
        BlockPos sliderPos = x.pos();
        BlockPos compPos = y.pos();
        Direction compAlign = y.face();
        Direction compForward = z.face();
        Optional.ofNullable(Minecraft.m_91087_().f_91074_).map(Entity::m_9236_).map(level -> level.m_7702_(sliderPos)).filter(be -> be instanceof IBruteConnectable).map(IBruteConnectable.class::cast).ifPresent(IBC -> {
            Direction sliderAlign = IBC.getAlign();
            Direction sliderForward = IBC.getForward();
            GenericServerPacket p = new GenericServerPacket.builder(RegisteredPacketType.CONNECT).withLong(sliderPos.m_121878_()).withLong(sliderAlign.ordinal()).withLong(sliderForward.ordinal()).withLong(compPos.m_121878_()).withLong(compAlign.ordinal()).withLong(compForward.ordinal()).withLong(compAlign.ordinal()).withLong(compForward.ordinal()).build();
            ControlCraftPackets.getChannel().sendToServer((Object)p);
        });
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
        if (!(be instanceof AbstractSlider)) {
            return;
        }
        AbstractSlider joint = (AbstractSlider)be;
        Direction align = joint.getAlign();
        Direction forward = joint.getForward();
        ClientOutliner.drawOutline(this.x.pos(), align, Color.RED.getRGB(), "x1");
        ClientOutliner.drawOutline(this.x.pos(), forward, Color.YELLOW.getRGB(), "x2");
        if (this.y != WandSelection.NULL) {
            ClientOutliner.drawOutline(this.y.pos(), this.y.face(), Color.RED.getRGB(), "y");
        }
        if (this.z != WandSelection.NULL) {
            ClientOutliner.drawOutline(this.z.pos(), this.z.face(), Color.YELLOW.getRGB(), "z");
        }
    }

    @Override
    public String tickCallBackInfo() {
        return WandModesType.SLIDER.tickCallBackInfo(this.state).getString();
    }

    @Override
    public String getID() {
        return ID;
    }
}

