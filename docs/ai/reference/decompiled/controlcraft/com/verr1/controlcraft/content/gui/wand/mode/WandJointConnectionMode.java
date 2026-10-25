/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.jozufozu.flywheel.util.Color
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

import com.jozufozu.flywheel.util.Color;
import com.verr1.controlcraft.content.blocks.joints.RevoluteJointBlockEntity;
import com.verr1.controlcraft.content.gui.wand.WandGUI;
import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractDualSelectionMode;
import com.verr1.controlcraft.content.gui.wand.mode.base.WandAbstractMultipleSelectionMode;
import com.verr1.controlcraft.foundation.api.operatable.IBruteConnectable;
import com.verr1.controlcraft.foundation.data.WandSelection;
import com.verr1.controlcraft.foundation.managers.ClientOutliner;
import com.verr1.controlcraft.foundation.network.packets.GenericServerPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MinecraftUtils;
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
public class WandJointConnectionMode
extends WandAbstractDualSelectionMode {
    public static final String ID = "hinge_connection";
    public static WandJointConnectionMode instance;

    public static void createInstance() {
        instance = new WandJointConnectionMode();
    }

    @Override
    public WandJointConnectionMode getInstance() {
        return instance;
    }

    private WandJointConnectionMode() {
    }

    @Override
    public String getID() {
        return ID;
    }

    @Override
    public String tickCallBackInfo() {
        if (this.state == WandAbstractMultipleSelectionMode.State.TO_SELECT_X) {
            return "please select Hinge X";
        }
        if (this.state == WandAbstractMultipleSelectionMode.State.TO_SELECT_Y) {
            return "please select Hinge Y";
        }
        if (this.state == WandAbstractMultipleSelectionMode.State.TO_CONFIRM) {
            return "right click to confirm assembly";
        }
        return "";
    }

    private RevoluteJointBlockEntity EntityOrNull(WandSelection selection) {
        if (!this.isValid(selection)) {
            return null;
        }
        BlockEntity be = Minecraft.m_91087_().f_91074_.m_9236_().getExistingBlockEntity(selection.pos());
        if (!(be instanceof RevoluteJointBlockEntity)) {
            return null;
        }
        RevoluteJointBlockEntity rvl = (RevoluteJointBlockEntity)be;
        return rvl;
    }

    @Override
    public void tick() {
        LocalPlayer player = Minecraft.m_91087_().f_91074_;
        if (player == null) {
            return;
        }
        if (!WandGUI.isClientWandInHand() && !WandGUI.isWrenchInHand()) {
            return;
        }
        BlockEntity blockEntity = MinecraftUtils.lookingAt();
        if (blockEntity instanceof RevoluteJointBlockEntity) {
            RevoluteJointBlockEntity rvl = (RevoluteJointBlockEntity)blockEntity;
            ClientOutliner.drawOutline(rvl.m_58899_(), rvl.getJointDirection(), Color.RED.getRGB(), "rvl_joint_dir");
        }
        super.tick();
    }

    @Override
    protected void confirm(WandSelection x, WandSelection y) {
        BlockPos jointPos = x.pos();
        BlockPos compPos = y.pos();
        Optional.ofNullable(Minecraft.m_91087_().f_91074_).map(Entity::m_9236_).map(level -> level.m_7702_(jointPos)).filter(be -> be instanceof IBruteConnectable).map(IBruteConnectable.class::cast).ifPresent(joint -> {
            GenericServerPacket p = new GenericServerPacket.builder(RegisteredPacketType.BRUTE_CONNECT).withLong(jointPos.m_121878_()).withLong(Direction.UP.ordinal()).withLong(MinecraftUtils.getVerticalDirectionSimple(Direction.UP).ordinal()).withLong(compPos.m_121878_()).withLong(Direction.UP.ordinal()).withLong(MinecraftUtils.getVerticalDirectionSimple(Direction.UP).ordinal()).build();
            ControlCraftPackets.getChannel().sendToServer((Object)p);
        });
    }
}

