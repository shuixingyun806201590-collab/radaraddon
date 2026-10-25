/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.blockEntity.SmartBlockEntity
 *  com.verr1.gearwork.content.landinggear.LandingGearBlockEntity
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  org.jetbrains.annotations.NotNull
 *  org.spongepowered.asm.mixin.Mixin
 *  org.spongepowered.asm.mixin.Unique
 *  org.spongepowered.asm.mixin.injection.At
 *  org.spongepowered.asm.mixin.injection.Inject
 *  org.spongepowered.asm.mixin.injection.callback.CallbackInfo
 */
package com.verr1.controlcraft.mixin.qol;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.compact.gearwork.GearworkPlant;
import com.verr1.controlcraft.foundation.api.IOnShipBlockEntity;
import com.verr1.controlcraft.foundation.api.delegate.INetworkHandle;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.network.handler.NetworkHandler;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.gearwork.content.landinggear.LandingGearBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value={LandingGearBlockEntity.class})
public class MixinGearBlockEntity
implements INetworkHandle,
IPlant,
IOnShipBlockEntity {
    @Unique
    NetworkHandler controlCraft$handler;
    @Unique
    GearworkPlant controlCraft$plant;
    @Unique
    int controlCraft$tickCounter = 0;

    @Inject(method={"<init>"}, at={@At(value="TAIL")}, remap=false)
    void registerNetworkToken(BlockEntityType<?> type, BlockPos pos, BlockState state, CallbackInfo ci) {
        LandingGearBlockEntity gear = (LandingGearBlockEntity)LandingGearBlockEntity.class.cast(this);
        this.controlCraft$handler = new NetworkHandler((SmartBlockEntity)gear);
        this.controlCraft$plant = new GearworkPlant(gear);
        this.handler().buildRegistry(SharedKeys.COMPONENT_NAME).withBasic(SerializePort.of(this::controlCraft$name, this::setControlCraft$name, SerializeUtils.STRING)).withClient(ClientBuffer.STRING.get()).register();
    }

    @Inject(method={"read"}, at={@At(value="TAIL")}, remap=false)
    void saveMore(CompoundTag compound, boolean clientPacket, CallbackInfo ci) {
        this.controlCraft$handler.onRead(compound, clientPacket);
    }

    @Inject(method={"write"}, at={@At(value="TAIL")}, remap=false)
    void writeMore(CompoundTag compound, boolean clientPacket, CallbackInfo ci) {
        this.controlCraft$handler.onWrite(compound, clientPacket);
    }

    @Inject(method={"tick"}, at={@At(value="TAIL")}, remap=false)
    void tickMore(CallbackInfo ci) {
        if (this.level().f_46443_) {
            return;
        }
        ++this.controlCraft$tickCounter;
        if (this.controlCraft$tickCounter > 10) {
            this.tickBus();
            this.controlCraft$tickCounter = 0;
        }
    }

    @Unique
    public String controlCraft$name() {
        return this.plant().name();
    }

    @Unique
    public void setControlCraft$name(String controlCraft$name) {
        this.plant().withName(controlCraft$name);
    }

    @Override
    public NetworkHandler handler() {
        return this.controlCraft$handler;
    }

    @Override
    @NotNull
    public NamedComponent plant() {
        return this.controlCraft$plant;
    }

    @Override
    public Level level() {
        LandingGearBlockEntity self = (LandingGearBlockEntity)LandingGearBlockEntity.class.cast(this);
        return self.m_58904_();
    }

    @Override
    public BlockPos blockPos() {
        LandingGearBlockEntity self = (LandingGearBlockEntity)LandingGearBlockEntity.class.cast(this);
        return self.m_58899_();
    }
}

