/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.server.MinecraftServer
 *  net.minecraft.server.level.ServerLevel
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.core.apigame.constraints.VSConstraint
 *  org.valkyrienskies.core.apigame.world.ServerShipWorldCore
 *  org.valkyrienskies.core.impl.game.ships.ShipObjectServerWorld
 *  org.valkyrienskies.core.impl.hooks.VSEvents$ShipLoadEvent
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 */
package com.verr1.controlcraft.foundation.managers;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.data.constraint.ConstraintKey;
import com.verr1.controlcraft.foundation.data.constraint.ConstraintSerializable;
import com.verr1.controlcraft.foundation.data.constraint.ConstraintWithID;
import com.verr1.controlcraft.foundation.data.constraint.SavedConstraintObject;
import com.verr1.controlcraft.foundation.managers.ConstraintSavedData;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.mixin.accessor.ShipObjectServerWorldAccessor;
import com.verr1.controlcraft.utils.LazyTicker;
import com.verr1.controlcraft.utils.VSGetterUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;
import org.valkyrienskies.core.apigame.world.ServerShipWorldCore;
import org.valkyrienskies.core.impl.game.ships.ShipObjectServerWorld;
import org.valkyrienskies.core.impl.hooks.VSEvents;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class ConstraintCenter {
    private static MinecraftServer server;
    private static final Map<ConstraintKey, ConstraintWithID> cache;
    private static final LazyTicker lazySaver;

    public static void onServerStaring(MinecraftServer _server) {
        cache.clear();
        server = _server;
        ConstraintSavedData loadedStorage = ConstraintSavedData.load(server);
        List<SavedConstraintObject> constraintList = loadedStorage.data.entrySet().stream().map(entry -> new SavedConstraintObject((ConstraintKey)entry.getKey(), (ConstraintSerializable)entry.getValue())).toList();
        VSEvents.ShipLoadEvent.Companion.on((shipLoadEvent, registeredHandler) -> {
            ControlCraftServer.SERVER_EXECUTOR.executeLater(() -> constraintList.forEach(ConstraintCenter::createOrReplaceNewConstrain), 4);
            registeredHandler.unregister();
        });
    }

    public static void onServerStopping(MinecraftServer server) {
        ConstraintCenter.saveAll();
    }

    public static void saveAll() {
        ConstraintSavedData storage = ConstraintSavedData.load(server);
        storage.clear();
        ControlCraft.LOGGER.info("Saving {} constrains", (Object)cache.size());
        cache.forEach((key, data) -> {
            try {
                storage.put((ConstraintKey)key, data.constrain());
            }
            catch (Exception e) {
                ControlCraft.LOGGER.error("Failed to save constrain", (Throwable)e);
            }
        });
    }

    public static void removeConstraintIfPresent(ConstraintKey key) {
        boolean removed;
        if (cache.containsKey(key) && (removed = ConstraintCenter.removeConstraint(cache.get(key).ID()))) {
            cache.remove(key);
        }
    }

    private static boolean removeConstraint(int id) {
        AtomicBoolean removed = new AtomicBoolean(false);
        Optional.ofNullable(ValkyrienSkies.getShipWorld(server)).filter(ServerShipWorldCore.class::isInstance).map(ServerShipWorldCore.class::cast).ifPresent(shipWorldCore -> {
            shipWorldCore.removeConstraint(id);
            removed.set(true);
        });
        return removed.get();
    }

    public static void destroyAllConstrains(ServerLevel level, BlockPos pos) {
        try {
            ServerShipWorldCore sswc = VSGameUtilsKt.getShipObjectWorld((ServerLevel)level);
            ShipObjectServerWorldAccessor accessor = (ShipObjectServerWorldAccessor)sswc;
            Map<Long, Set<Integer>> constraints = accessor.controlCraft$getShipIdToConstraints();
            long id = VSGetterUtils.getLoadedServerShip(level, pos).map(Ship::getId).orElse(-1L);
            if (id == -1L) {
                return;
            }
            Map<Integer, ConstraintKey> constraintIDs = cache.entrySet().stream().collect(Collectors.toMap(entry -> ((ConstraintWithID)entry.getValue()).ID(), Map.Entry::getKey));
            new ArrayList<Integer>((Collection)constraints.get(id)).forEach(cid -> {
                if (constraintIDs.containsKey(cid)) {
                    ConstraintCenter.removeConstraintIfPresent((ConstraintKey)constraintIDs.get(cid));
                } else {
                    ConstraintCenter.removeConstraint(cid);
                }
            });
        }
        catch (Exception e) {
            ControlCraft.LOGGER.error("Failed to destroy all constraints", (Throwable)e);
        }
    }

    @Nullable
    private static Object createNewConstraint(@Nullable VSConstraint constraint) {
        if (constraint == null) {
            return null;
        }
        return Optional.ofNullable(ValkyrienSkies.getShipWorld(server)).filter(ServerShipWorldCore.class::isInstance).map(ServerShipWorldCore.class::cast).map(shipWorldCore -> shipWorldCore.createNewConstraint(constraint)).orElse(null);
    }

    private static boolean updateConstraint(int id, VSConstraint constraint) {
        if (constraint == null) {
            return false;
        }
        return Optional.ofNullable(ValkyrienSkies.getShipWorld(server)).filter(ShipObjectServerWorld.class::isInstance).map(ShipObjectServerWorld.class::cast).map(shipWorldCore -> shipWorldCore.updateConstraint(id, constraint)).orElse(false);
    }

    public static void createOrReplaceNewConstrain(@NotNull ConstraintKey key, @Nullable VSConstraint constraint) {
        if (constraint == null) {
            return;
        }
        ConstraintCenter.removeConstraintIfPresent(key);
        Optional.ofNullable(ConstraintCenter.createNewConstraint(constraint)).map(Number.class::cast).ifPresent(id -> cache.put(key, new ConstraintWithID(constraint, id.intValue())));
    }

    public static void updateOrCreateConstraint(ConstraintKey key, VSConstraint constraint) {
        if (!cache.containsKey(key)) {
            ConstraintCenter.createOrReplaceNewConstrain(key, constraint);
        } else {
            ConstraintWithID data = cache.get(key);
            if (!ConstraintCenter.updateConstraint(data.ID(), constraint)) {
                ConstraintCenter.removeConstraint(data.ID());
                ConstraintCenter.createOrReplaceNewConstrain(key, constraint);
            } else {
                cache.put(key, new ConstraintWithID(constraint, data.ID()));
            }
        }
    }

    public static void createOrReplaceNewConstrain(@NotNull SavedConstraintObject obj) {
        ConstraintCenter.createOrReplaceNewConstrain(obj.key(), obj.getConstraint());
    }

    public static VSConstraint get(@NotNull ConstraintKey key) {
        return cache.containsKey(key) ? cache.get(key).constrain() : null;
    }

    public static boolean isRegistered(ConstraintKey key) {
        return cache.containsKey(key);
    }

    public static void tick() {
        lazySaver.tick();
    }

    static {
        cache = new ConcurrentHashMap<ConstraintKey, ConstraintWithID>();
        lazySaver = new LazyTicker(3600, ConstraintCenter::saveAll);
    }
}

