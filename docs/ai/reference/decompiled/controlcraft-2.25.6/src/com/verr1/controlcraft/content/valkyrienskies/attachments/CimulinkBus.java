package com.verr1.controlcraft.content.valkyrienskies.attachments;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import com.google.common.collect.Sets;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.PlantDiscoveryEntry;
import com.verr1.controlcraft.foundation.cimulink.game.port.bus.IBusContext;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.utils.LazyTicker;
import com.verr1.controlcraft.utils.VSAccessUtils;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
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
public class CimulinkBus implements IBusContext {
   @JsonIgnore
   private final Map<String, Set<WorldBlockPos>> addresses = new ConcurrentHashMap<>();
   @JsonIgnore
   private final Map<WorldBlockPos, String> names = new ConcurrentHashMap<>();
   @JsonIgnore
   private final Map<WorldBlockPos, Integer> lives = new ConcurrentHashMap<>();
   @JsonIgnore
   private final Map<WorldBlockPos, NamedComponent> devices = new ConcurrentHashMap<>();
   @JsonIgnore
   private final Map<WorldBlockPos, CimulinkBus.PlantDescriptor> plantDescriptors = new ConcurrentHashMap<>();
   @JsonIgnore
   private static final int MAX_LIVES = 10;
   @JsonIgnore
   private static final LazyTicker ticker = new LazyTicker(5, CimulinkBus::tickAllAttachments);

   public void activate(@NotNull WorldBlockPos address, @NotNull NamedComponent device, @NotNull String name) {
      this.activate(address, device, name, ControlCraft.asResource("unknown"), Map.of());
   }

   public void activate(
      @NotNull WorldBlockPos address,
      @NotNull NamedComponent device,
      @NotNull String name,
      @Nullable ResourceLocation typeKey,
      @Nullable Map<String, Object> metadata
   ) {
      this.lives.put(address, 10);
      this.devices.put(address, device);
      this.plantDescriptors
         .put(
            address,
            new CimulinkBus.PlantDescriptor(
               typeKey == null ? ControlCraft.asResource("unknown").toString() : typeKey.toString(), this.sanitizeMetadata(metadata)
            )
         );
      this.replace(name, address);
   }

   @NotNull
   public Set<WorldBlockPos> allPositions() {
      return Set.copyOf(this.names.keySet());
   }

   @NotNull
   public Set<PlantDiscoveryEntry> allPlantEntries(long shipId) {
      return this.names
         .entrySet()
         .stream()
         .map(entry -> this.toPlantEntry(shipId, entry.getKey(), entry.getValue()))
         .flatMap(Optional::stream)
         .collect(Collectors.toSet());
   }

   public void tick() {
      this.tickLives();
   }

   @NotNull
   @Override
   public Set<NamedComponent> access(String name) {
      return Optional.ofNullable(this.addresses.get(name))
         .map(set -> set.stream().map(this.devices::get).filter(Objects::nonNull).collect(Collectors.toSet()))
         .orElseGet(Sets::newConcurrentHashSet);
   }

   public void onPositiveEdge() {
      this.devices
         .values()
         .forEach(
            c -> {
               try {
                  c.onPositiveEdge();
               } catch (RuntimeException var2) {
                  ControlCraft.LOGGER
                     .error("Error During Temporal Propagation For {} At CimulinkBus: {}, {}", new Object[]{c.getClass(), var2.getCause(), var2.getMessage()});
                  throw new RuntimeException(var2);
               }
            }
         );
   }

   @NotNull
   @Override
   public Set<String> allNames() {
      return Set.copyOf(this.addresses.keySet());
   }

   private void tickLives() {
      this.lives.entrySet().forEach(e -> e.setValue(e.getValue() - 1));
      this.lives.entrySet().stream().filter(e -> e.getValue() < 0).toList().forEach(e -> {
         this.remove(e.getKey());
         this.devices.remove(e.getKey());
         this.lives.remove(e.getKey());
         this.plantDescriptors.remove(e.getKey());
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
      if (sets != null) {
         sets.remove(address);
         if (sets.isEmpty()) {
            this.addresses.remove(name);
         }
      }
   }

   private void remove(WorldBlockPos address) {
      String name = this.names.get(address);
      if (name != null) {
         Set<WorldBlockPos> sets = this.addresses.get(name);
         if (sets != null) {
            sets.remove(address);
            if (sets.isEmpty()) {
               this.addresses.remove(name);
            }

            this.plantDescriptors.remove(address);
         }
      }
   }

   private Optional<PlantDiscoveryEntry> toPlantEntry(long shipId, WorldBlockPos address, String name) {
      NamedComponent device = this.devices.get(address);
      if (device == null) {
         return Optional.empty();
      } else {
         CimulinkBus.PlantDescriptor descriptor = this.plantDescriptors
            .getOrDefault(address, new CimulinkBus.PlantDescriptor(ControlCraft.asResource("unknown").toString(), Map.of()));
         return Optional.of(
            new PlantDiscoveryEntry(
               address, shipId, descriptor.typeKey(), name, List.copyOf(device.inputs()), List.copyOf(device.outputs()), descriptor.metadata()
            )
         );
      }
   }

   private Map<String, Object> sanitizeMetadata(@Nullable Map<String, Object> metadata) {
      return metadata != null && !metadata.isEmpty()
         ? metadata.entrySet()
            .stream()
            .filter(entry -> entry.getKey() != null && entry.getValue() != null)
            .collect(Collectors.toUnmodifiableMap(Entry::getKey, Entry::getValue))
         : Map.of();
   }

   public static CimulinkBus getOrCreate(ServerShip ship) {
      CimulinkBus obj = (CimulinkBus)ship.getAttachment(CimulinkBus.class);
      if (obj == null) {
         obj = new CimulinkBus();
         ship.saveAttachment(CimulinkBus.class, obj);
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

   private static record PlantDescriptor(String typeKey, Map<String, Object> metadata) {
   }
}
