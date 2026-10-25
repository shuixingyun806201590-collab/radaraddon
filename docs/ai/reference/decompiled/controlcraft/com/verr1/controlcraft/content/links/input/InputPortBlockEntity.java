/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.utility.Couple
 *  net.minecraft.core.BlockPos
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 */
package com.verr1.controlcraft.content.links.input;

import com.simibubi.create.foundation.utility.Couple;
import com.verr1.controlcraft.content.links.CimulinkBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.port.inout.InputLinkPort;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.NumericField;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.CompoundTagPort;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.redstone.DirectReceiver;
import com.verr1.controlcraft.foundation.redstone.DirectSlotControl;
import com.verr1.controlcraft.foundation.redstone.DirectSlotGroup;
import com.verr1.controlcraft.foundation.redstone.IReceiver;
import com.verr1.controlcraft.foundation.type.descriptive.GroupPolicy;
import com.verr1.controlcraft.foundation.type.descriptive.SlotDirection;
import com.verr1.controlcraft.foundation.type.descriptive.SlotType;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class InputPortBlockEntity
extends CimulinkBlockEntity<InputLinkPort>
implements IReceiver {
    public static final NetworkKey INPUT = NetworkKey.create("link_input");
    private final DirectReceiver receiver = new DirectReceiver();
    private final Cooldown neighborCooldown = new Cooldown();

    private void inputWithCooldown(double t) {
        ((InputLinkPort)this.linkPort()).input(t);
        this.neighborCooldown.activateCooldown();
    }

    private void inputCooldownBlocked(double t) {
        if (!this.neighborCooldown.activated()) {
            ((InputLinkPort)this.linkPort()).input(t);
        }
    }

    public InputPortBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
        this.buildRegistry(INPUT).withBasic(SerializePort.of(() -> ((InputLinkPort)this.linkPort()).peek(), this::inputWithCooldown, SerializeUtils.DOUBLE)).withClient(ClientBuffer.DOUBLE.get()).register();
        this.buildRegistry(FIELD).withBasic(CompoundTagPort.of(() -> this.receiver().serialize(), t -> this.receiver().deserialize((CompoundTag)t))).withClient(new ClientBuffer<CompoundTag>(SerializeUtils.UNIT, CompoundTag.class)).dispatchToSync().register();
        this.receiver().register(new NumericField(() -> ((InputLinkPort)this.linkPort()).peek(), this::inputCooldownBlocked, "input"), new DirectReceiver.InitContext(SlotType.INPUT, (Couple<Double>)Couple.create((Object)0.0, (Object)1.0)), 6);
        DirectSlotGroup dsg = this.receiver().view().get(0);
        for (int i = 0; i < 6; ++i) {
            DirectSlotControl dsc = dsg.view().get(i);
            dsc.direction = SlotDirection.values()[i];
            dsc.min_max = Couple.create((Object)0.0, (Object)15.0);
        }
        dsg.setPolicy(GroupPolicy.SUM);
    }

    @Override
    public void tickServer() {
        super.tickServer();
        ((InputLinkPort)this.linkPort()).tick();
        this.neighborCooldown.tickCooldown();
    }

    @Override
    protected InputLinkPort create() {
        return new InputLinkPort();
    }

    @Override
    public DirectReceiver receiver() {
        return this.receiver;
    }

    @Override
    public String receiverName() {
        return "input_link";
    }

    private static class Cooldown {
        private int neighborInputCooldown = 0;

        private Cooldown() {
        }

        private void tickCooldown() {
            if (this.neighborInputCooldown > 0) {
                --this.neighborInputCooldown;
            }
        }

        private void activateCooldown() {
            this.neighborInputCooldown = 2;
        }

        private boolean activated() {
            return this.neighborInputCooldown > 0;
        }
    }
}

