/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.google.common.collect.Lists
 *  com.google.common.collect.Maps
 *  dan200.computercraft.shared.computer.core.ServerComputer
 *  dan200.computercraft.shared.computer.core.ServerContext
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Vec3i
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.entity.LivingEntity
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.phys.BlockHitResult
 *  net.minecraft.world.phys.EntityHitResult
 *  net.minecraft.world.phys.Vec3
 *  org.joml.Matrix3dc
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.joml.Vector4dc
 *  org.joml.primitives.AABBic
 *  org.valkyrienskies.core.api.ships.LoadedShip
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 */
package com.verr1.controlcraft.utils;

import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import com.verr1.controlcraft.foundation.data.ShipHitResult;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.mixinducks.IEntityDuck;
import dan200.computercraft.shared.computer.core.ServerComputer;
import dan200.computercraft.shared.computer.core.ServerContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3dc;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.joml.Vector4dc;
import org.joml.primitives.AABBic;
import org.valkyrienskies.core.api.ships.LoadedShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class CCUtils {
    public static ServerContext context;
    public static Map<Integer, ServerComputer> computers;

    public static ServerComputer getComputerById(int id) {
        return computers.getOrDefault(id, null);
    }

    public static Map<String, Double> dumpVec3(Vector3dc vec) {
        return Map.of("x", vec.x(), "y", vec.y(), "z", vec.z());
    }

    public static Map<String, Double> dumpVec3(double x, double y, double z) {
        return Map.of("x", x, "y", y, "z", z);
    }

    public static Map<String, Double> dumpVec4(Vector4dc vec) {
        return Map.of("x", vec.x(), "y", vec.y(), "z", vec.z(), "w", vec.w());
    }

    public static Map<String, Double> dumpVec4(Quaterniondc vec) {
        return Map.of("x", vec.x(), "y", vec.y(), "z", vec.z(), "w", vec.w());
    }

    public static Map<String, Double> dumpVec4(double x, double y, double z, double w) {
        return Map.of("x", x, "y", y, "z", z, "w", w);
    }

    public static Map<String, Map<String, Double>> dumpAABB(AABBic aabb) {
        if (aabb == null) {
            return Map.of();
        }
        return Map.of("min", CCUtils.dumpVec3(aabb.minX(), aabb.minY(), aabb.minZ()), "max", CCUtils.dumpVec3(aabb.maxX(), aabb.maxY(), aabb.maxZ()));
    }

    public static List<List<Double>> dumpMat3(Matrix3dc mat3) {
        ArrayList mat = Lists.newArrayList();
        for (int i = 0; i < 3; ++i) {
            Vector3d row = mat3.getRow(i, new Vector3d());
            mat.add(List.of(Double.valueOf(row.x), Double.valueOf(row.y), Double.valueOf(row.z)));
        }
        return mat;
    }

    public static Vec3 getEntityVelocity(Entity entity) {
        if (entity instanceof IEntityDuck) {
            IEntityDuck ea = (IEntityDuck)entity;
            return ea.controlCraft$velocityObserver();
        }
        return Vec3.f_82478_;
    }

    public static Map<String, Object> parse(EntityHitResult hitResult) {
        return Map.of("hit", CCUtils.dumpVec3((Vector3dc)ValkyrienSkies.set(new Vector3d(), hitResult.m_82450_())), "type", hitResult.m_82443_().m_6095_().toString(), "name", hitResult.m_82443_().m_7755_().getString(), "velocity", CCUtils.dumpVec3((Vector3dc)ValkyrienSkies.set(new Vector3d(), CCUtils.getEntityVelocity(hitResult.m_82443_()))), "position", CCUtils.dumpVec3((Vector3dc)ValkyrienSkies.set(new Vector3d(), hitResult.m_82443_().m_146892_())));
    }

    public static Map<String, Object> parse(Entity entity) {
        Number number;
        String string = entity.m_6095_().toString();
        String string2 = entity.m_7755_().getString();
        if (entity instanceof LivingEntity) {
            LivingEntity lv = (LivingEntity)entity;
            number = Float.valueOf(lv.m_21223_());
        } else {
            number = 0;
        }
        return Map.of("type", string, "name", string2, "health", number, "velocity", CCUtils.dumpVec3((Vector3dc)ValkyrienSkies.set(new Vector3d(), CCUtils.getEntityVelocity(entity))), "position", CCUtils.dumpVec3((Vector3dc)ValkyrienSkies.set(new Vector3d(), entity.m_146892_())));
    }

    public static Map<String, Object> parse(BlockHitResult hitResult) {
        return Map.of("hit", Map.of("x", hitResult.m_82450_().f_82479_, "y", hitResult.m_82450_().f_82480_, "z", hitResult.m_82450_().f_82481_), "direction", hitResult.m_82434_().m_122433_().toUpperCase());
    }

    public static Map<String, Object> parse(ShipHitResult hitResult) {
        return Map.of("id", hitResult.ship().getId(), "hit", CCUtils.dumpVec3((Vector3dc)ValkyrienSkies.set(new Vector3d(), hitResult.hitLocation())), "position", CCUtils.dumpVec3(hitResult.ship().getTransform().getPositionInWorld()), "velocity", CCUtils.dumpVec3(hitResult.ship().getVelocity()), "AABB", CCUtils.dumpAABB(hitResult.ship().getShipAABB()));
    }

    public static Map<String, Object> parse(BlockHitResult hitResult, Level level) {
        return Map.of("hit", CCUtils.dumpVec3((Vector3dc)ValkyrienSkies.set(new Vector3d(), hitResult.m_82450_())), "direction", hitResult.m_82434_().m_122433_().toUpperCase(), "onShip", VSGameUtilsKt.isBlockInShipyard((Level)level, (BlockPos)hitResult.m_82425_()), "shipHitResult", CCUtils.parseShipHitResult(hitResult.m_82425_(), level));
    }

    public static Map<String, Object> parseShipHitResult(BlockPos pos, Level level) {
        LoadedShip ship = VSGameUtilsKt.getShipObjectManagingPos((Level)level, (Vec3i)pos);
        if (ship == null) {
            return Map.of();
        }
        return Map.of("id", ship.getId(), "slug", ship.getSlug() == null ? "null" : ship.getSlug(), "position", CCUtils.dumpVec3(ship.getTransform().getPositionInWorld()), "velocity", CCUtils.dumpVec3(ship.getVelocity()), "AABB", CCUtils.dumpAABB(ship.getShipAABB()));
    }

    public static Double[] parseAsArray(ShipHitResult hitResult) {
        return List.of(Double.valueOf(hitResult.hitLocation().f_82479_), Double.valueOf(hitResult.hitLocation().f_82480_), Double.valueOf(hitResult.hitLocation().f_82481_), Double.valueOf(hitResult.ship().getTransform().getPositionInWorld().x()), Double.valueOf(hitResult.ship().getTransform().getPositionInWorld().y()), Double.valueOf(hitResult.ship().getTransform().getPositionInWorld().z()), Double.valueOf(hitResult.ship().getVelocity().x()), Double.valueOf(hitResult.ship().getVelocity().y()), Double.valueOf(hitResult.ship().getVelocity().z())).toArray(new Double[0]);
    }

    static {
        computers = Maps.newConcurrentMap();
    }
}

