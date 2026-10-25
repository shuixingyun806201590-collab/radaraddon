/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.google.common.cache.CacheBuilder
 *  com.google.common.cache.CacheLoader
 *  com.google.common.cache.LoadingCache
 *  com.google.common.collect.Sets
 *  net.minecraft.server.MinecraftServer
 *  org.jetbrains.annotations.NotNull
 *  org.valkyrienskies.core.api.ships.ServerShip
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.core.apigame.constraints.VSConstraint
 *  org.valkyrienskies.core.apigame.world.ServerShipWorldCore
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 */
package com.verr1.controlcraft.utils;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.google.common.collect.Sets;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.mixin.accessor.ShipObjectServerWorldAccessor;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.NotNull;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;
import org.valkyrienskies.core.apigame.world.ServerShipWorldCore;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class ConstraintClusterUtil {
    public static final LoadingCache<Long, Set<Long>> CLUSTER_CACHE = CacheBuilder.newBuilder().maximumSize(256L).concurrencyLevel(4).expireAfterWrite(2L, TimeUnit.SECONDS).build((CacheLoader)new CacheLoader<Long, Set<Long>>(){

        @NotNull
        public Set<Long> load(@NotNull Long key) throws Exception {
            return ConstraintClusterUtil.clusterOf(key);
        }
    });

    public static Optional<Long> shipOf(long id) {
        return Optional.ofNullable((ServerShip)ConstraintClusterUtil.vsWorld().getAllShips().getById(id)).map(Ship::getId);
    }

    public static String dimensionOf(long id) {
        return ConstraintClusterUtil.getShipOf(id).map(Ship::getChunkClaimDimension).orElse("null");
    }

    public static Optional<ServerShip> getShipOf(long id) {
        return Optional.ofNullable((ServerShip)ConstraintClusterUtil.vsWorld().getAllShips().getById(id));
    }

    private static ServerShipWorldCore vsWorld() {
        return Objects.requireNonNull(VSGameUtilsKt.getShipObjectWorld((MinecraftServer)ControlCraftServer.INSTANCE));
    }

    private static Optional<ShipObjectServerWorldAccessor> safeCast() {
        return Optional.ofNullable(ConstraintClusterUtil.vsWorld()).map(ShipObjectServerWorldAccessor.class::cast);
    }

    public static List<VSConstraint> constraintsOf(long id, Predicate<VSConstraint> filter) {
        return ConstraintClusterUtil.safeCast().map(accessor -> {
            Map<Integer, VSConstraint> constraints = accessor.controlCraft$getConstraints();
            Map<Long, Set<Integer>> shipIdToConstraints = accessor.controlCraft$getShipIdToConstraints();
            return Optional.ofNullable(shipIdToConstraints.get(id)).map(set -> set.stream().map(constraints::get).filter(filter).toList()).orElse(List.of());
        }).orElse(List.of());
    }

    public static List<Long> connectedOf(long id, Predicate<Long> filter) {
        return ConstraintClusterUtil.constraintsOf(id, constraint -> true).stream().map(constraint -> {
            long id_0 = constraint.getShipId0();
            long id_1 = constraint.getShipId1();
            return id == id_0 ? id_1 : id_0;
        }).filter(filter).distinct().toList();
    }

    @NotNull
    public static Set<Long> cachedClusterOf(long id) {
        return (Set)CLUSTER_CACHE.getUnchecked((Object)id);
    }

    @NotNull
    public static Set<Long> clusterOf(long id) {
        if (ConstraintClusterUtil.shipOf(id).isEmpty()) {
            return Set.of();
        }
        int max_depth = 1024;
        Long GROUND_BODY_ID = (Long)ConstraintClusterUtil.vsWorld().getDimensionToGroundBodyIdImmutable().get(ConstraintClusterUtil.dimensionOf(id));
        Set clusterSet = Sets.newConcurrentHashSet();
        ArrayDeque<Long> unvisited = new ArrayDeque<Long>(List.of(Long.valueOf(id)));
        while (!unvisited.isEmpty() && max_depth > 0) {
            long current = (Long)unvisited.poll();
            clusterSet.add(current);
            ConstraintClusterUtil.connectedOf(current, id_ -> !clusterSet.contains(id_) && !Objects.equals(id_, GROUND_BODY_ID)).forEach(unvisited::offer);
            if (max_depth-- != 1) continue;
            ControlCraft.LOGGER.warn("Cluster search depth exceeded !");
        }
        return clusterSet;
    }
}

