/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.fasterxml.jackson.annotation.JsonAutoDetect
 *  com.fasterxml.jackson.annotation.JsonAutoDetect$Visibility
 *  com.fasterxml.jackson.annotation.JsonIgnore
 *  com.fasterxml.jackson.annotation.JsonIgnoreProperties
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  org.jetbrains.annotations.Nullable
 *  org.valkyrienskies.core.api.ships.ServerShip
 */
package com.verr1.controlcraft.content.valkyrienskies.attachments;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.verr1.controlcraft.content.links.computer.ComputerBlockEntity;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.utils.LazyTicker;
import com.verr1.controlcraft.utils.VSAccessUtils;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.api.ships.ServerShip;

@JsonAutoDetect(fieldVisibility=JsonAutoDetect.Visibility.ANY, getterVisibility=JsonAutoDetect.Visibility.NONE, isGetterVisibility=JsonAutoDetect.Visibility.NONE, setterVisibility=JsonAutoDetect.Visibility.NONE)
@JsonIgnoreProperties(ignoreUnknown=true)
public class CimulinkPorts {
    @JsonIgnore
    private static final LazyTicker TICKER = new LazyTicker(20, CimulinkPorts::tickAllAttachments);
    @JsonIgnore
    private final Map<WorldBlockPos, String> ports = new HashMap<WorldBlockPos, String>();
    @JsonIgnore
    private final Map<WorldBlockPos, ComputerBlockEntity> computers = new ConcurrentHashMap<WorldBlockPos, ComputerBlockEntity>();

    public static CimulinkPorts getOrCreate(ServerShip ship) {
        CimulinkPorts obj = (CimulinkPorts)ship.getAttachment(CimulinkPorts.class);
        if (obj == null) {
            obj = new CimulinkPorts();
            ship.saveAttachment(CimulinkPorts.class, (Object)obj);
        }
        return obj;
    }

    @Nullable
    public static CimulinkPorts get(ServerShip ship) {
        return (CimulinkPorts)ship.getAttachment(CimulinkPorts.class);
    }

    public static void tick() {
        TICKER.tick();
    }

    public static void tickAllAttachments() {
        VSAccessUtils.getAllShips().stream().map(CimulinkPorts::get).filter(Objects::nonNull).forEach(CimulinkPorts::cleanupRemovedComputers);
    }

    public Set<WorldBlockPos> getAll() {
        return Collections.unmodifiableSet(this.ports.keySet());
    }

    public void set(WorldBlockPos pos, String name) {
        this.ports.put(pos, name);
    }

    public List<WorldBlockPos> getLinksOf(String name) {
        return this.ports.entrySet().stream().filter(e -> ((String)e.getValue()).equals(name)).map(Map.Entry::getKey).toList();
    }

    public void remove(WorldBlockPos pos) {
        this.ports.remove(pos);
    }

    public void putComputer(WorldBlockPos pos, ComputerBlockEntity computer) {
        this.computers.put(pos, computer);
    }

    public void removeComputer(WorldBlockPos pos) {
        this.computers.remove(pos);
    }

    public List<ComputerBlockEntity> getComputersOf(String deviceName) {
        return this.computers.values().stream().filter(Objects::nonNull).filter(be -> !be.m_58901_()).filter(be -> Objects.equals(be.deviceName(), deviceName)).toList();
    }

    public void cleanupRemovedComputers() {
        this.computers.entrySet().removeIf(entry -> {
            BlockEntity blockEntity = (BlockEntity)entry.getValue();
            return blockEntity == null || blockEntity.m_58901_();
        });
    }
}

