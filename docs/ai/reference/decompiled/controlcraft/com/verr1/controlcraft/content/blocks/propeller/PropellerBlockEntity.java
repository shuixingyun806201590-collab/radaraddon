/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation
 *  com.simibubi.create.foundation.utility.Lang
 *  com.simibubi.create.foundation.utility.animation.LerpedFloat
 *  com.simibubi.create.foundation.utility.animation.LerpedFloat$Chaser
 *  net.minecraft.ChatFormatting
 *  net.minecraft.core.BlockPos
 *  net.minecraft.network.chat.Component
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.network.NetworkEvent$Context
 *  net.minecraftforge.network.PacketDistributor
 */
package com.verr1.controlcraft.content.blocks.propeller;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.utility.Lang;
import com.simibubi.create.foundation.utility.animation.LerpedFloat;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundClientPacket;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundServerPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

public class PropellerBlockEntity
extends OnShipBlockEntity
implements IHaveGoggleInformation,
IPacketHandler {
    public static NetworkKey THRUST = NetworkKey.create("thrust");
    public static NetworkKey TORQUE = NetworkKey.create("torque");
    public static NetworkKey SPEED = NetworkKey.create("speed");
    private double ThrustRatio = 1000.0;
    private double TorqueRatio = 1000.0;
    private double rotationalSpeed = 5.0;
    private final LerpedFloat angle;
    private float targetAngle = 0.0f;

    public double getRotationalSpeed() {
        return this.rotationalSpeed;
    }

    public double getThrustRatio() {
        return this.ThrustRatio;
    }

    public double getTorqueRatio() {
        return this.TorqueRatio;
    }

    public void setVisualRotationalSpeed(double speed) {
        this.rotationalSpeed = speed;
        this.queueUpdate(SPEED);
    }

    public LerpedFloat angle() {
        return this.angle;
    }

    public void setThrustRatio(double thrustRatio) {
        this.ThrustRatio = thrustRatio;
    }

    public void setTorqueRatio(double torqueRatio) {
        this.TorqueRatio = torqueRatio;
    }

    public void setProperty(double torqueRatio, double thrustRatio) {
        this.TorqueRatio = torqueRatio;
        this.ThrustRatio = thrustRatio;
        this.m_6596_();
    }

    @Override
    public void tickCommon() {
        super.tickCommon();
        this.targetAngle = MathUtils.angleReset(this.targetAngle + (float)(this.rotationalSpeed * 0.05 * 0.175));
    }

    @Override
    public void tickClient() {
        super.tickClient();
        this.tickAnimation();
    }

    @Override
    public void lazyTickServer() {
    }

    @OnlyIn(value=Dist.CLIENT)
    private void tickAnimation() {
        this.angle.chase((double)this.targetAngle, 0.1, LerpedFloat.Chaser.EXP);
        this.angle.tickChaser();
    }

    public PropellerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.buildRegistry(THRUST).withBasic(SerializePort.of(this::getThrustRatio, this::setThrustRatio, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).register();
        this.buildRegistry(TORQUE).withBasic(SerializePort.of(this::getTorqueRatio, this::setTorqueRatio, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).register();
        this.buildRegistry(SPEED).withBasic(SerializePort.of(this::getRotationalSpeed, this::setVisualRotationalSpeed, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).dispatchToSync().register();
        this.angle = LerpedFloat.angular();
        this.lazyTickRate = 3;
    }

    public void syncClient() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.SYNC_0).withDouble(this.rotationalSpeed).build();
        ControlCraftPackets.getChannel().send(PacketDistributor.ALL.noArg(), (Object)p);
    }

    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        Lang.text((String)"Propeller Statistic").style(ChatFormatting.GRAY).forGoggles(tooltip);
        float omega = (float)this.rotationalSpeed;
        Lang.number((double)omega).text("/s").style(ChatFormatting.AQUA).space().add(Lang.text((String)"current omega").style(ChatFormatting.DARK_GRAY)).forGoggles(tooltip, 1);
        return true;
    }

    public void displayScreen(ServerPlayer player) {
        BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.OPEN_SCREEN_0).withDouble(this.TorqueRatio).withDouble(this.ThrustRatio).build();
        ControlCraftPackets.sendToPlayer(p, player);
    }

    @Override
    @OnlyIn(value=Dist.CLIENT)
    public void handleClient(NetworkEvent.Context context, BlockBoundClientPacket packet) {
        if (packet.getType() == RegisteredPacketType.SYNC_0) {
            double speed = packet.getDoubles().get(0);
            this.setVisualRotationalSpeed(speed);
        }
    }

    @Override
    public void handleServer(NetworkEvent.Context context, BlockBoundServerPacket packet) {
        if (packet.getType() == RegisteredPacketType.SETTING_0) {
            double thrust_ratio = packet.getDoubles().get(0);
            double torque_ratio = packet.getDoubles().get(1);
            this.setProperty(torque_ratio, thrust_ratio);
        }
    }
}

