/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.fasterxml.jackson.annotation.JsonAutoDetect
 *  com.fasterxml.jackson.annotation.JsonAutoDetect$Visibility
 *  com.fasterxml.jackson.annotation.JsonIgnore
 *  com.fasterxml.jackson.annotation.JsonIgnoreProperties
 *  com.google.common.collect.Sets
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.valkyrienskies.core.api.ships.ServerShip
 */
package com.verr1.controlcraft.content.valkyrienskies.attachments;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.google.common.collect.Sets;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.port.bus.IBusContext;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.utils.LazyTicker;
import com.verr1.controlcraft.utils.VSAccessUtils;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.api.ships.ServerShip;

@JsonAutoDetect(fieldVisibility=JsonAutoDetect.Visibility.ANY, getterVisibility=JsonAutoDetect.Visibility.NONE, isGetterVisibility=JsonAutoDetect.Visibility.NONE, setterVisibility=JsonAutoDetect.Visibility.NONE)
@JsonIgnoreProperties(ignoreUnknown=true)
public class CimulinkBus
implements IBusContext {
    @JsonIgnore
    private final Map<String, Set<WorldBlockPos>> addresses = new ConcurrentHashMap<String, Set<WorldBlockPos>>();
    @JsonIgnore
    private final Map<WorldBlockPos, String> names = new ConcurrentHashMap<WorldBlockPos, String>();
    @JsonIgnore
    private final Map<WorldBlockPos, Integer> lives = new ConcurrentHashMap<WorldBlockPos, Integer>();
    @JsonIgnore
    private final Map<WorldBlockPos, NamedComponent> devices = new ConcurrentHashMap<WorldBlockPos, NamedComponent>();
    @JsonIgnore
    private static final int MAX_LIVES = 10;
    @JsonIgnore
    private static final LazyTicker ticker = new LazyTicker(5, CimulinkBus::tickAllAttachments);

    public void activate(@NotNull WorldBlockPos address, @NotNull NamedComponent device, @NotNull String name) {
        this.lives.put(address, 10);
        this.devices.put(address, device);
        this.replace(name, address);
    }

    @NotNull
    public Set<WorldBlockPos> allPositions() {
        return Set.copyOf(this.names.keySet());
    }

    public void tick() {
        this.tickLives();
    }

    @Override
    @NotNull
    public Set<NamedComponent> access(String name) {
        return Optional.ofNullable(this.addresses.get(name)).map(set -> set.stream().map(this.devices::get).filter(Objects::nonNull).collect(Collectors.toSet())).orElseGet(Sets::newConcurrentHashSet);
    }

    public void onPositiveEdge() {
        this.devices.values().forEach(c -> {
            try {
                c.onPositiveEdge();
            }
            catch (RuntimeException e) {
                ControlCraft.LOGGER.error("Error During Temporal Propagation For {} At CimulinkBus: {}, {}", new Object[]{c.getClass(), e.getCause(), e.getMessage()});
                throw new RuntimeException(e);
            }
        });
    }

    @Override
    @NotNull
    public Set<String> allNames() {
        return Set.copyOf(this.addresses.keySet());
    }

    private void tickLives() {
        this.lives.entrySet().forEach(e -> e.setValue((Integer)e.getValue() - 1));
        this.lives.entrySet().stream().filter(e -> (Integer)e.getValue() < 0).toList().forEach(e -> {
            this.remove((WorldBlockPos)e.getKey());
            this.devices.remove(e.getKey());
            this.lives.remove(e.getKey());
        });
    }

    private void replace(@NotNull String name, @NotNull WorldBlockPos address) {
        String original = this.names.get(address);
        if (original != null && !original.equals(name)) {
            this.remove(original, address);
        }
        this.put(name, address);
    }

    private void put(@NotNull String name, @NotNull WorldBlockPos address) {
        this.names.put(address, name);
        this.addresses.computeIfAbsent(name, $ -> Sets.newConcurrentHashSet()).add(address);
    }

    private void remove(String name, WorldBlockPos address) {
        this.names.remove(address);
        Set<WorldBlockPos> sets = this.addresses.get(name);
        if (sets == null) {
            return;
        }
        sets.remove(address);
        if (sets.isEmpty()) {
            this.addresses.remove(name);
        }
    }

    private void remove(WorldBlockPos address) {
        String name = this.names.get(address);
        if (name == null) {
            return;
        }
        Set<WorldBlockPos> sets = this.addresses.get(name);
        if (sets == null) {
            return;
        }
        sets.remove(address);
        if (sets.isEmpty()) {
            this.addresses.remove(name);
        }
    }

    public static CimulinkBus getOrCreate(ServerShip ship) {
        CimulinkBus obj = (CimulinkBus)ship.getAttachment(CimulinkBus.class);
        if (obj == null) {
            obj = new CimulinkBus();
            ship.saveAttachment(CimulinkBus.class, (Object)obj);
        }
        return obj;
    }

    @Nullable
    public static CimulinkBus get(ServerShip ship) {
        return (CimulinkBus)ship.getAttachment(CimulinkBus.class);
    }

    public static void tickAll() {
        ticker.tick();
    }

    public static void tickAllAttachments() {
        VSAccessUtils.getAllShips().stream().map(s -> (CimulinkBus)s.getAttachment(CimulinkBus.class)).filter(Objects::nonNull).forEach(CimulinkBus::tick);
    }
}

