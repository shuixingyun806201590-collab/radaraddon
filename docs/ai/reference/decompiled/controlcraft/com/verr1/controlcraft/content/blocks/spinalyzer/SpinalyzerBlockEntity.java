/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  dan200.computercraft.shared.Capabilities
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.common.capabilities.Capability
 *  net.minecraftforge.common.util.LazyOptional
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Matrix3d
 *  org.joml.Matrix3dc
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.content.blocks.spinalyzer;

import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.SpinalyzerPeripheral;
import com.verr1.controlcraft.content.valkyrienskies.attachments.Observer;
import com.verr1.controlcraft.content.valkyrienskies.attachments.QueueForceInducer;
import com.verr1.controlcraft.foundation.data.ExpirableListener;
import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.shared.Capabilities;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class SpinalyzerBlockEntity
extends OnShipBlockEntity {
    private SpinalyzerPeripheral peripheral;
    private LazyOptional<IPeripheral> peripheralCap;

    @NotNull
    public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
        if (cap == Capabilities.CAPABILITY_PERIPHERAL) {
            if (this.peripheral == null) {
                this.peripheral = new SpinalyzerPeripheral(this);
            }
            if (this.peripheralCap == null || !this.peripheralCap.isPresent()) {
                this.peripheralCap = LazyOptional.of(() -> this.peripheral);
            }
            return this.peripheralCap.cast();
        }
        return super.getCapability(cap, side);
    }

    public SpinalyzerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public Matrix3dc getTs2w() {
        return this.readSelf().rotationMatrix();
    }

    public Matrix3dc getTw2s() {
        return this.readSelf().rotationMatrix().transpose(new Matrix3d());
    }

    public Quaterniondc getQuaternion() {
        return this.readSelf().quaternion();
    }

    public Vector3dc getPosition() {
        return this.readSelf().position();
    }

    public Vector3dc getVelocity() {
        return this.readSelf().velocity();
    }

    public Vector3dc getSpinalyzerPosition() {
        Vector3d p_sc = ValkyrienSkies.set(new Vector3d(), this.m_58899_().m_252807_());
        return (Vector3dc)Optional.ofNullable(this.getShipOn()).map(ship -> ship.getTransform().getShipToWorld().transformPosition(p_sc)).orElse(p_sc);
    }

    public Vector3dc getSpinalyzerVelocity() {
        return (Vector3dc)Optional.ofNullable(this.getShipOn()).map(ship -> {
            ShipPhysics p = this.readSelf();
            Vector3dc sv_wc = p.velocity();
            Vector3dc sw_wc = p.omega();
            Vector3dc s_sc = p.positionInShip();
            Vector3d p_sc = ValkyrienSkies.set(new Vector3d(), this.m_58899_().m_252807_());
            Vector3d r_sc = new Vector3d((Vector3dc)p_sc).sub(s_sc);
            Vector3d r_wc = p.s2wTransform().transformDirection((Vector3dc)r_sc, new Vector3d());
            return new Vector3d(sv_wc).add((Vector3dc)new Vector3d(sw_wc).cross((Vector3dc)r_wc));
        }).orElse(new Vector3d());
    }

    public Vector3dc getAngularVelocity() {
        return this.readSelf().omega();
    }

    public void applyInvariantForce(double x, double y, double z) {
        Optional.ofNullable(this.getLoadedServerShip()).map(QueueForceInducer::getOrCreate).ifPresent(qfi -> qfi.applyInvariantForce((Vector3dc)new Vector3d(x, y, z)));
    }

    public void applyInvariantTorque(double x, double y, double z) {
        Optional.ofNullable(this.getLoadedServerShip()).map(QueueForceInducer::getOrCreate).ifPresent(qfi -> qfi.applyInvariantTorque((Vector3dc)new Vector3d(x, y, z)));
    }

    public void applyRotDependentForce(double x, double y, double z) {
        Optional.ofNullable(this.getLoadedServerShip()).map(QueueForceInducer::getOrCreate).ifPresent(qfi -> qfi.applyRotDependentForce((Vector3dc)new Vector3d(x, y, z)));
    }

    public void applyRotDependentTorque(double x, double y, double z) {
        Optional.ofNullable(this.getLoadedServerShip()).map(QueueForceInducer::getOrCreate).ifPresent(qfi -> qfi.applyRotDependentTorque((Vector3dc)new Vector3d(x, y, z)));
    }

    @Override
    public void lazyTickServer() {
        super.lazyTickServer();
        this.syncAttachInducer();
    }

    public void syncAttachInducer() {
        if (this.f_58857_ != null && this.f_58857_.f_46443_) {
            return;
        }
        Optional.ofNullable(this.getLoadedServerShip()).map(Observer::getOrCreate).ifPresent(inducer -> inducer.replace(WorldBlockPos.of(this.f_58857_, this.m_58899_()), new ExpirableListener<ShipPhysics>(sp -> Optional.ofNullable(this.peripheral).ifPresent(p -> p.queueEvent((ShipPhysics)sp)), 60)));
    }
}

