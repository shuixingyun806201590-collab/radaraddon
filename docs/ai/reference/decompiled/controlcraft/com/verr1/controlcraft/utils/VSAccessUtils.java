/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Position
 *  net.minecraft.server.MinecraftServer
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.level.Level
 *  org.jetbrains.annotations.NotNull
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.LoadedShip
 *  org.valkyrienskies.core.api.ships.ServerShip
 *  org.valkyrienskies.core.apigame.world.ServerShipWorldCore
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 *  org.valkyrienskies.mod.common.entity.ShipMountedToData
 *  org.valkyrienskies.mod.common.entity.ShipMountedToDataProvider
 */
package com.verr1.controlcraft.utils;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Position;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedShip;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.apigame.world.ServerShipWorldCore;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.entity.ShipMountedToData;
import org.valkyrienskies.mod.common.entity.ShipMountedToDataProvider;

public class VSAccessUtils {
    @NotNull
    public static Vector3dc velocity(Vector3dc blockPositionShip, ServerLevel level) {
        BlockPos blockPos = BlockPos.m_274446_((Position)ValkyrienSkies.toMinecraft(blockPositionShip));
        ServerShip ship = VSAccessUtils.getShipAt(WorldBlockPos.of((Level)level, blockPos)).orElse(null);
        if (ship == null) {
            return new Vector3d();
        }
        Vector3dc sv_wc = ship.getVelocity();
        Vector3dc sw_wc = ship.getOmega();
        Vector3d r_sc = new Vector3d(blockPositionShip).sub(ship.getTransform().getPositionInShip());
        Vector3d r_wc = ship.getShipToWorld().transformDirection((Vector3dc)r_sc, new Vector3d());
        return new Vector3d(sv_wc).add((Vector3dc)new Vector3d(sw_wc).cross((Vector3dc)r_wc));
    }

    public static Optional<ServerShip> getShipAt(WorldBlockPos pos) {
        return Optional.ofNullable(VSGameUtilsKt.getShipManagingPos((ServerLevel)pos.level(VSAccessUtils.server()), (BlockPos)pos.pos()));
    }

    private static ServerShipWorldCore vsWorld() {
        return Objects.requireNonNull(VSGameUtilsKt.getShipObjectWorld((MinecraftServer)VSAccessUtils.server()));
    }

    public static Optional<ServerShip> getShipOf(long id) {
        return Optional.ofNullable((ServerShip)VSAccessUtils.vsWorld().getAllShips().getById(id));
    }

    public static MinecraftServer server() {
        return ControlCraftServer.INSTANCE;
    }

    @NotNull
    public static List<ServerShip> getAllShips() {
        return VSAccessUtils.vsWorld().getAllShips().stream().toList();
    }

    public static Vector3dc aimPredict(Vector3dc p_t, Vector3dc v_t, Vector3dc p_c, double v_b) {
        double c;
        Vector3d p_rel = new Vector3d(p_t).sub(p_c);
        double v_t_mag_sq = v_t.lengthSquared();
        double a = v_t_mag_sq - v_b * v_b;
        double b = 2.0 * v_t.dot((Vector3dc)p_rel);
        double delta = b * b - 4.0 * a * (c = p_rel.lengthSquared());
        if (delta < 0.0) {
            return null;
        }
        double sqrtDelta = Math.sqrt(delta);
        double t1 = (-b + sqrtDelta) / (2.0 * a);
        double t2 = (-b - sqrtDelta) / (2.0 * a);
        double t_hit = Double.POSITIVE_INFINITY;
        if (t1 > 0.0) {
            t_hit = t1;
        }
        if (t2 > 0.0 && t2 < t_hit) {
            t_hit = t2;
        }
        if (t_hit == Double.POSITIVE_INFINITY) {
            return null;
        }
        return new Vector3d(v_t).mul(t_hit).add(p_t);
    }

    public static ShipMountedToData getShipMountedToData(Entity entity, float partialTicks) {
        Entity vehicle = entity.m_20202_();
        if (vehicle == null) {
            return null;
        }
        if (vehicle instanceof ShipMountedToDataProvider) {
            ShipMountedToDataProvider ve = (ShipMountedToDataProvider)vehicle;
            return ve.provideShipMountedToData(entity, Float.valueOf(partialTicks));
        }
        LoadedShip shipObjectEntityMountedTo = VSGameUtilsKt.getShipObjectManagingPos((Level)entity.m_9236_(), (Vector3dc)ValkyrienSkies.toJOML(vehicle.m_20182_()));
        if (shipObjectEntityMountedTo == null) {
            return null;
        }
        Vector3d mountedPosInShip = ValkyrienSkies.toJOML(vehicle.m_20318_(partialTicks).m_82520_(0.0, vehicle.m_6048_() + entity.m_6049_(), 0.0));
        return new ShipMountedToData(shipObjectEntityMountedTo, (Vector3dc)mountedPosInShip);
    }

    public static LoadedShip getShipMountedTo(Entity entity) {
        return Optional.ofNullable(VSAccessUtils.getShipMountedToData(entity, 1.0f)).map(ShipMountedToData::getShipMountedTo).orElse(null);
    }
}

