package com.verr1.controlcraft.content.valkyrienskies.attachments;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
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
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.api.ships.ServerShip;

@JsonAutoDetect(
   fieldVisibility = Visibility.ANY,
   getterVisibility = Visibility.NONE,
   isGetterVisibility = Visibility.NONE,
   setterVisibility = Visibility.NONE
)
@JsonIgnoreProperties(
   ignoreUnknown = true
)
public class CimulinkPorts {
   @JsonIgnore
   private static final LazyTicker TICKER = new LazyTicker(20, CimulinkPorts::tickAllAttachments);
   @JsonIgnore
   private final Map<WorldBlockPos, String> ports = new HashMap<>();
   @JsonIgnore
   private final Map<WorldBlockPos, ComputerBlockEntity> computers = new ConcurrentHashMap<>();

   public static CimulinkPorts getOrCreate(ServerShip ship) {
      CimulinkPorts obj = (CimulinkPorts)ship.getAttachment(CimulinkPorts.class);
      if (obj == null) {
         obj = new CimulinkPorts();
         ship.saveAttachment(CimulinkPorts.class, obj);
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
      return this.ports.entrySet().stream().filter(e -> e.getValue().equals(name)).map(Entry::getKey).toList();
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
      return this.computers
         .values()
         .stream()
         .filter(Objects::nonNull)
         .filter(be -> !be.m_58901_())
         .filter(be -> Objects.equals(be.deviceName(), deviceName))
         .toList();
   }

   public void cleanupRemovedComputers() {
      this.computers.entrySet().removeIf(entry -> {
         BlockEntity blockEntity = (BlockEntity)entry.getValue();
         return blockEntity == null || blockEntity.m_58901_();
      });
   }
}
