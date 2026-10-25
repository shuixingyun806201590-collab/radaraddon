/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.utility.Couple
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 */
package com.verr1.controlcraft.content.links.output;

import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.port.inout.OutputLinkPort;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.redstone.DirectReceiver;
import com.verr1.controlcraft.foundation.redstone.DirectSlotControl;
import com.verr1.controlcraft.foundation.redstone.IReceiver;
import com.verr1.controlcraft.foundation.type.descriptive.SlotDirection;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class OutputPortBlockEntity
extends CimulinkBlockEntity<OutputLinkPort>
implements IReceiver {
    public static final NetworkKey OUTPUT = NetworkKey.create("link_output");
    private final DirectReceiver receiver = new DirectReceiver();
    private int lastOutputSignal = 0;
    private boolean receivedSignalChanged = false;

    public OutputPortBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        this.buildRegistry(OUTPUT).withBasic(SerializePort.of(() -> ((OutputLinkPort)this.linkPort()).peek(), $ -> {}, SerializeUtils.DOUBLE)).runtimeOnly().withClient(ClientBuffer.DOUBLE.get()).register();
        this.buildRegistry(FIELD).withBasic(CompoundTagPort.of(() -> this.receiver().serialize(), t -> this.receiver().deserialize((CompoundTag)t))).withClient(new ClientBuffer<CompoundTag>(SerializeUtils.UNIT, CompoundTag.class)).dispatchToSync().register();
        this.receiver().register(new NumericField(() -> 1.0, $ -> {}, "sensor"), new DirectReceiver.InitContext(SlotType.OUTPUT, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)));
        DirectSlotControl dsc = this.receiver().view().get(0).view().get(0);
        dsc.direction = SlotDirection.ALL;
    }

    public void updateOutputSignal() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        double d = ((OutputLinkPort)this.linkPort()).peek();
        double a = (Double)this.receiver().view().get((int)0).view().get((int)0).min_max.get(true);
        double b = (Double)this.receiver().view().get((int)0).view().get((int)0).min_max.get(false);
        double ratio = MathUtils.clampHalf(Math.abs(d - a) / (Math.abs(a - b) + 1.0E-8), 1.0);
        int newSignal = (int)d;
        if (newSignal != this.lastOutputSignal) {
            this.receivedSignalChanged = true;
            this.lastOutputSignal = newSignal;
            this.m_6596_();
        }
    }

    @Override
    public String receiverName() {
        return "output_link";
    }

    public int getOutputSignal() {
        return this.lastOutputSignal;
    }

    public void updateNeighbor() {
        if (this.f_58857_ == null) {
            return;
        }
        if (!this.receivedSignalChanged) {
            return;
        }
        this.receivedSignalChanged = false;
        Arrays.stream(Direction.values()).filter(this.receiver().view().get((int)0).view().get((int)0).direction::test).forEach(face -> {
            BlockPos attachedPos = this.f_58858_.m_121945_(face);
            this.f_58857_.m_6289_(this.f_58858_, this.f_58857_.m_8055_(this.f_58858_).m_60734_());
            this.f_58857_.m_6289_(attachedPos, this.f_58857_.m_8055_(attachedPos).m_60734_());
        });
    }

    @Override
    public void tickServer() {
        super.tickServer();
        this.updateOutputSignal();
        this.updateNeighbor();
    }

    @Override
    protected OutputLinkPort create() {
        return new OutputLinkPort();
    }

    @Override
    public DirectReceiver receiver() {
        return this.receiver;
    }
}

