/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.multiplayer.ClientLevel
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Vec3i
 *  net.minecraft.server.MinecraftServer
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.phys.AABB
 *  net.minecraft.world.phys.Vec3
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.joml.Vector3i
 *  org.joml.Vector3ic
 *  org.joml.primitives.AABBd
 *  org.joml.primitives.AABBdc
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.core.api.world.ServerShipWorld
 *  org.valkyrienskies.core.apigame.world.ClientShipWorldCore
 *  org.valkyrienskies.core.apigame.world.ServerShipWorldCore
 *  org.valkyrienskies.core.apigame.world.ShipWorldCore
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 *  org.valkyrienskies.mod.common.util.VectorConversionsMCKt
 */
package com.verr1.controlcraft.foundation.vsapi;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector3i;
import org.joml.Vector3ic;
import org.joml.primitives.AABBd;
import org.joml.primitives.AABBdc;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.api.world.ServerShipWorld;
import org.valkyrienskies.core.apigame.world.ClientShipWorldCore;
import org.valkyrienskies.core.apigame.world.ServerShipWorldCore;
import org.valkyrienskies.core.apigame.world.ShipWorldCore;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

public class ValkyrienSkies {
    public static ServerShipWorld getShipWorld(MinecraftServer server) {
        return VSGameUtilsKt.getShipObjectWorld((MinecraftServer)server);
    }

    public static ServerShipWorldCore getShipWorld(ServerLevel level) {
        return VSGameUtilsKt.getShipObjectWorld((ServerLevel)level);
    }

    public static ShipWorldCore getShipWorld(Level level) {
        return VSGameUtilsKt.getShipObjectWorld((Level)level);
    }

    public static ClientShipWorldCore getShipWorld(ClientLevel level) {
        return VSGameUtilsKt.getShipObjectWorld((ClientLevel)level);
    }

    public static ClientShipWorldCore getShipWorld(Minecraft client) {
        return VSGameUtilsKt.getShipObjectWorld((Minecraft)client);
    }

    public static Ship getShipManagingBlock(@Nullable Level level, BlockPos pos) {
        return VSGameUtilsKt.getShipManagingPos((Level)level, (BlockPos)pos);
    }

    public static Vector3d set(Vector3d dest, Vec3i source) {
        return VectorConversionsMCKt.set((Vector3d)dest, (Vec3i)source);
    }

    public static Vector3d set(Vector3d dest, Vec3 source) {
        return VectorConversionsMCKt.set((Vector3d)dest, (Vec3)source);
    }

    public static Vector3i set(Vector3i dest, Vec3i source) {
        return VectorConversionsMCKt.set((Vector3i)dest, (Vec3i)source);
    }

    public static String getDimensionId(Level level) {
        return VSGameUtilsKt.getDimensionId((Level)level);
    }

    public static Vector3d toJOML(Vec3 source) {
        return VectorConversionsMCKt.toJOML((Vec3)source);
    }

    public static Vec3 toMinecraft(Vector3dc source) {
        return VectorConversionsMCKt.toMinecraft((Vector3dc)source);
    }

    public static Vec3i toMinecraft(Vector3ic source) {
        return new Vec3i(source.x(), source.y(), source.z());
    }

    public static AABBd toJOML(AABB source) {
        return VectorConversionsMCKt.toJOML((AABB)source);
    }

    public static AABB toMinecraft(AABBdc source) {
        return VectorConversionsMCKt.toMinecraft((AABBdc)source);
    }
}

