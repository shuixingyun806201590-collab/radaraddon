/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.multiplayer.ClientLevel
 *  net.minecraft.client.player.AbstractClientPlayer
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.server.level.ServerPlayer
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.phys.AABB
 *  net.minecraft.world.phys.EntityHitResult
 *  net.minecraft.world.phys.Vec3
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Vector3dc
 *  org.joml.primitives.AABBdc
 *  org.valkyrienskies.core.api.ships.LoadedShip
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 *  org.valkyrienskies.mod.common.util.VectorConversionsMCKt
 */
package com.verr1.controlcraft.utils;

import com.verr1.controlcraft.foundation.data.ShipHitResult;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;
import org.joml.primitives.AABBdc;
import org.valkyrienskies.core.api.ships.LoadedShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.util.VectorConversionsMCKt;

public class ClipUtils {
    @Nullable
    public static EntityHitResult clipEntity(Vec3 from, Vec3 to, AABB aabb, double coneRatio, Level level, Predicate<Entity> filter) {
        double maxDistance = to.m_82546_(from).m_82556_();
        List<Entity> list = level.m_45933_(null, aabb).stream().filter(filter).toList();
        for (Entity candidate : list) {
            Vec3 clip;
            double d = from.m_82554_(new Vec3(candidate.m_20185_(), candidate.m_20186_(), candidate.m_20189_()));
            Optional clip0 = candidate.m_20191_().m_82400_(Math.min(d, 1.0) * coneRatio).m_82371_(from, to);
            if (clip0.isEmpty() || (clip = (Vec3)clip0.get()).m_82554_(from) > maxDistance) continue;
            return new EntityHitResult(candidate, clip);
        }
        return null;
    }

    @Nullable
    public static EntityHitResult clipEntityInView(Vec3 from, Vec3 to, AABB aabb, double coneAngle, Level level, Predicate<Entity> filter) {
        double maxDistance = to.m_82546_(from).m_82556_();
        Vec3 r_v = to.m_82546_(from);
        Function<Entity, Double> calcAngle = e -> {
            Vec3 r_e = e.m_20182_().m_82546_(from);
            return Math.acos(r_e.m_82541_().m_82526_(r_v.m_82541_()));
        };
        Entity result = level.m_45933_(null, aabb).stream().filter(filter).filter(e -> (Double)calcAngle.apply((Entity)e) < coneAngle).min((a, b) -> {
            double d_a = a.m_20182_().m_82554_(from);
            double d_b = b.m_20182_().m_82554_(from);
            return Double.compare(d_a, d_b);
        }).orElse(null);
        if (result == null) {
            return null;
        }
        return new EntityHitResult(result, result.m_20182_());
    }

    @NotNull
    public static List<Entity> clipAllEntityInView(Vec3 from, Vec3 to, AABB aabb, double coneAngle, Level level, Predicate<Entity> filter) {
        double maxDistance = to.m_82546_(from).m_82556_();
        return level.m_45933_(null, aabb).stream().filter(filter).filter(e -> {
            Vec3 r_e = e.m_20182_().m_82546_(from);
            Vec3 r_v = to.m_82546_(from);
            double acos = Math.acos(r_e.m_82541_().m_82526_(r_v.m_82541_()));
            return acos < coneAngle;
        }).toList();
    }

    @Nullable
    public static ShipHitResult clipShip(Vec3 from, Vec3 to, AABB aabb, double coneRatio, Level level, Predicate<Ship> filter) {
        double maxDistance = to.m_82546_(from).m_82556_();
        List<LoadedShip> list = VSGameUtilsKt.getShipObjectWorld((Level)level).getLoadedShips().stream().filter(filter).filter(s -> s.getWorldAABB().intersectsAABB(VectorConversionsMCKt.toJOML((AABB)aabb))).toList();
        for (LoadedShip candidate : list) {
            Vec3 clip;
            double d = from.m_82554_(VectorConversionsMCKt.toMinecraft((Vector3dc)candidate.getTransform().getPositionInWorld()));
            Optional clip0 = VectorConversionsMCKt.toMinecraft((AABBdc)candidate.getWorldAABB()).m_82400_(Math.min(d, 1.0) * coneRatio).m_82371_(from, to);
            if (clip0.isEmpty() || (clip = (Vec3)clip0.get()).m_82554_(from) > maxDistance) continue;
            return new ShipHitResult(clip, (Ship)candidate);
        }
        return null;
    }

    @Nullable
    public static EntityHitResult clipClientPlayer(Vec3 from, Vec3 to, AABB aabb, double coneRatio, ClientLevel level, Predicate<AbstractClientPlayer> filter) {
        double maxDistance = to.m_82546_(from).m_82556_();
        List list = level.m_6907_();
        return null;
    }

    @Nullable
    public static EntityHitResult clipServerPlayer(Vec3 from, Vec3 to, AABB aabb, double coneRatio, ServerLevel level, Predicate<ServerPlayer> filter) {
        double maxDistance = to.m_82546_(from).m_82556_();
        List<ServerPlayer> list = level.m_6907_().stream().filter(filter).filter(p -> p.m_20191_().m_82381_(aabb)).toList();
        for (ServerPlayer candidate : list) {
            Vec3 clip;
            double d = from.m_82554_(new Vec3(candidate.m_20185_(), candidate.m_20186_(), candidate.m_20189_()));
            Optional clip0 = candidate.m_20191_().m_82400_(Math.min(d, 1.0) * coneRatio).m_82371_(from, to);
            if (clip0.isEmpty() || (clip = (Vec3)clip0.get()).m_82554_(from) > maxDistance) continue;
            return new EntityHitResult((Entity)candidate, clip);
        }
        return null;
    }
}

