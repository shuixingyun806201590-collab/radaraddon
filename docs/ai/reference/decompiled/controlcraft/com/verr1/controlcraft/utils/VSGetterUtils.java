/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  javax.annotation.Nullable
 *  net.minecraft.client.Minecraft
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Vec3i
 *  net.minecraft.server.MinecraftServer
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.Level
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  org.jetbrains.annotations.NotNull
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.ClientShip
 *  org.valkyrienskies.core.api.ships.LoadedServerShip
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.core.apigame.world.ServerShipWorldCore
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 */
package com.verr1.controlcraft.utils;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.apigame.world.ServerShipWorldCore;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class VSGetterUtils {
    public static Optional<LoadedServerShip> getLoadedServerShip(@NotNull ServerLevel level, BlockPos pos) {
        return Optional.ofNullable(VSGameUtilsKt.getShipObjectManagingPos((ServerLevel)level, (Vec3i)pos));
    }

    @OnlyIn(value=Dist.CLIENT)
    public static Optional<ClientShip> getClientShip(BlockPos pos) {
        return Optional.ofNullable(Minecraft.m_91087_().f_91073_).map(lvl -> ValkyrienSkies.getShipManagingBlock((Level)lvl, pos)).filter(ClientShip.class::isInstance).map(ClientShip.class::cast);
    }

    public static Optional<LoadedServerShip> getLoadedServerShip(WorldBlockPos pos) {
        return Optional.ofNullable(ControlCraftServer.INSTANCE).flatMap(s -> Optional.ofNullable(pos.level((MinecraftServer)s)).flatMap(lvl -> VSGetterUtils.getLoadedServerShip(lvl, pos.pos())));
    }

    public static Optional<Ship> getShip(Level level, BlockPos pos) {
        return Optional.ofNullable(ValkyrienSkies.getShipManagingBlock(level, pos));
    }

    public static Quaterniondc getQuaternion(WorldBlockPos pos) {
        return VSGetterUtils.getLoadedServerShip(pos).map(ship -> ship.getTransform().getShipToWorldRotation()).orElse((Quaterniondc)new Quaterniond());
    }

    public static Optional<Ship> getShip(WorldBlockPos pos) {
        return Optional.ofNullable(ControlCraftServer.INSTANCE == null ? (Ship)VSGetterUtils.getClientShip(pos.pos()).map(Ship.class::cast).orElse(null) : (Ship)VSGetterUtils.getLoadedServerShip(pos).map(Ship.class::cast).orElse(null));
    }

    public static Vector3d getAbsolutePosition(WorldBlockPos pos) {
        Vector3d worldPos = ValkyrienSkies.toJOML(pos.pos().m_252807_());
        Ship ship = ControlCraftServer.INSTANCE == null ? (Ship)VSGetterUtils.getClientShip(pos.pos()).orElse(null) : (Ship)VSGetterUtils.getLoadedServerShip(pos).orElse(null);
        return Optional.ofNullable(ship).map(s -> s.getShipToWorld().transformPosition(worldPos)).orElse(worldPos);
    }

    public static Vector3d getAbsoluteFacePosition(WorldBlockPos pos, Direction face) {
        Vector3d dir = ValkyrienSkies.set(new Vector3d(), face.m_122436_());
        Vector3d worldPos = ValkyrienSkies.set(new Vector3d(), (Vec3i)pos.pos()).fma(0.5, (Vector3dc)dir);
        return VSGetterUtils.getShip(pos).map(ship -> ship.getShipToWorld().transformPosition(worldPos)).orElse(worldPos);
    }

    public static boolean isOnSameShip(WorldBlockPos pos1, WorldBlockPos pos2) {
        return VSGetterUtils.getLoadedServerShip(pos1).map(ship -> ship.getId() == VSGetterUtils.getLoadedServerShip(pos2).map(Ship::getId).orElse(-1L).longValue()).orElse(false);
    }

    @Nullable
    public static ServerShipWorldCore getServerShipWorldCore() {
        return Optional.ofNullable(ValkyrienSkies.getShipWorld(ControlCraftServer.INSTANCE)).filter(ServerShipWorldCore.class::isInstance).map(ServerShipWorldCore.class::cast).orElse(null);
    }
}

