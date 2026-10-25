/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.blockEntity.SmartBlockEntity
 *  com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 */
package com.verr1.controlcraft.content.blocks;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class SidedTickedBlockEntity
extends SmartBlockEntity {
    public SidedTickedBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
        super(typeIn, pos, state);
    }

    public void addBehaviours(List<BlockEntityBehaviour> list) {
    }

    public boolean isServerSide() {
        return this.f_58857_ != null && !this.f_58857_.f_46443_;
    }

    public boolean isClientSide() {
        return this.f_58857_ != null && this.f_58857_.f_46443_;
    }

    public WorldBlockPos getWorldBlockPos() {
        return WorldBlockPos.of(this.f_58857_, this.f_58858_);
    }

    public void initializeServer() {
    }

    public void initializeClient() {
    }

    public void initializeCommon() {
    }

    public void initialize() {
        super.initialize();
        this.initializeCommon();
        if (this.f_58857_ != null && this.f_58857_.f_46443_) {
            this.initializeClient();
        } else {
            this.initializeServer();
        }
    }

    public void tickServer() {
    }

    public void tickClient() {
    }

    public void tickCommon() {
    }

    public void lazyTickServer() {
    }

    public void lazyTickClient() {
    }

    public void lazyTickCommon() {
    }

    public void lazyTick() {
        super.lazyTick();
        this.lazyTickCommon();
        if (this.f_58857_ != null && this.f_58857_.f_46443_) {
            this.lazyTickClient();
        } else {
            this.lazyTickServer();
        }
    }

    public void tick() {
        super.tick();
        this.tickCommon();
        if (this.f_58857_ != null && this.f_58857_.f_46443_) {
            this.tickClient();
        } else {
            this.tickServer();
        }
    }

    public void removeServer() {
    }

    public void removeClient() {
    }

    public void removeCommon() {
    }

    public void remove() {
        super.remove();
        this.removeCommon();
        if (this.f_58857_ != null && this.f_58857_.f_46443_) {
            this.removeClient();
        } else {
            this.removeServer();
        }
    }
}

