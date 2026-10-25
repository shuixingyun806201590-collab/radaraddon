/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.phys.Vec3
 *  org.joml.Matrix3d
 *  org.joml.Matrix3dc
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.LoadedServerShip
 */
package com.verr1.controlcraft.foundation.data.logical;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.api.ISpatialTarget;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.VSGetterUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;

public record LogicalActorSpatial(WorldBlockPos worldBlockPos, Direction align, Direction forward, long shipID, String dimensionID, long protocol, BlockPos orignialBlockPos, UnaryOperator<Vec3> rotation, Vec3 position) implements ISpatialTarget
{
    @Override
    public ServerLevel level() {
        return Optional.ofNullable(ControlCraftServer.INSTANCE).map(this.worldBlockPos::level).orElse(null);
    }

    @Override
    public BlockPos pos() {
        return this.worldBlockPos.pos();
    }

    @Override
    public boolean isStatic() {
        return true;
    }

    @Override
    public Quaterniondc qBase() {
        Quaterniondc q_ship = VSGetterUtils.getQuaternion(this.worldBlockPos());
        Function<Vector3dc, Vector3dc> wrapper = v -> ValkyrienSkies.set(new Vector3d(), (Vec3)this.rotation.apply(new Vec3(v.x(), v.y(), v.z())));
        Vector3dc rx = wrapper.apply((Vector3dc)new Vector3d(1.0, 0.0, 0.0));
        Vector3dc ry = wrapper.apply((Vector3dc)new Vector3d(0.0, 1.0, 0.0));
        Vector3dc rz = wrapper.apply((Vector3dc)new Vector3d(0.0, 0.0, 1.0));
        Matrix3d a2s = new Matrix3d().setColumn(0, rx).setColumn(1, ry).setColumn(2, rz);
        Quaterniond q_extra = VSMathUtils.m2q((Matrix3dc)a2s.transpose());
        return q_extra.mul(q_ship, new Quaterniond());
    }

    @Override
    public Vector3dc vPos() {
        Vector3d p_sc = ValkyrienSkies.set(new Vector3d(), this.position);
        return (Vector3dc)VSGetterUtils.getLoadedServerShip(this.worldBlockPos()).map(arg_0 -> LogicalActorSpatial.lambda$vPos$1((Vector3dc)p_sc, arg_0)).orElse(new Vector3d((Vector3dc)p_sc));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof LogicalActorSpatial)) {
            return false;
        }
        LogicalActorSpatial that = (LogicalActorSpatial)o;
        return Objects.equals(this.orignialBlockPos, that.orignialBlockPos);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(this.orignialBlockPos);
    }

    private static /* synthetic */ Vector3d lambda$vPos$1(Vector3dc p_sc, LoadedServerShip ship) {
        return ship.getTransform().getShipToWorld().transformPosition(p_sc, new Vector3d());
    }
}

