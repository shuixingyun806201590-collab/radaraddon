/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.links.tweakerminal;

import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.compact.tweak.TweakControllerServerRecorder;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.core.utils.ArrayUtils;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.TweakerminalPlant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

public class TweakerminalBlockEntity
extends OnShipBlockEntity
implements IPlant {
    private UUID userUUID = null;
    private final List<Double> cachedAxis = new ArrayList<Double>(ArrayUtils.ListOf(10, 0.0));
    private final List<Boolean> cachedButtons = new ArrayList<Boolean>(ArrayUtils.ListOf(15, false));
    protected final TweakerminalPlant plant = new TweakerminalPlant(this);

    public TweakerminalBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public UUID getUserUUID() {
        return this.userUUID;
    }

    public void setUserUUID(UUID userUUID) {
        this.userUUID = userUUID;
    }

    public void update() {
        TweakControllerServerRecorder.PlayerInput input = TweakControllerServerRecorder.RECORDED_INPUTS.getOrDefault(this.userUUID, TweakControllerServerRecorder.PlayerInput.EMPTY);
        this.updateWith(input);
    }

    public void updateWith(TweakControllerServerRecorder.PlayerInput input) {
        this.cachedAxis.clear();
        this.cachedButtons.clear();
        this.cachedAxis.addAll(input.asAxisList());
        for (int i = 0; i < 15; ++i) {
            this.cachedButtons.add(input.buttons[i]);
        }
    }

    @Override
    public void tickServer() {
        super.tickServer();
    }

    public double getAxis(int axisIndex) {
        if (this.userUUID == null || axisIndex < 0 || axisIndex >= this.cachedAxis.size()) {
            return 0.0;
        }
        return Optional.ofNullable(this.cachedAxis.get(axisIndex)).orElse(0.0);
    }

    public boolean getButton(int buttonIndex) {
        if (this.userUUID == null || buttonIndex < 0 || buttonIndex >= this.cachedButtons.size()) {
            return false;
        }
        return Optional.ofNullable(this.cachedButtons.get(buttonIndex)).orElse(false);
    }

    @Override
    @NotNull
    public NamedComponent plant() {
        return this.plant;
    }
}

