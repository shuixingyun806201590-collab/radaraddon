package com.verr1.taov.foundation.vs.attachments;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.workers.TimeCache;
import java.util.HashMap;
import java.util.Optional;
import java.util.Map.Entry;
import java.util.function.Consumer;
import java.util.function.Predicate;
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
public class BlockNetwork {
   @JsonIgnore
   private final HashMap<WorldBlockPos, Object> blockObjects = new HashMap<>();
   @JsonIgnore
   private final HashMap<WorldBlockPos, Long> blockTimestamp = new HashMap<>();
   @JsonIgnore
   private static final long EXPIRATION_TIME = 2000L;

   public static BlockNetwork getOrCreate(ServerShip ship) {
      BlockNetwork obj = (BlockNetwork)ship.getAttachment(BlockNetwork.class);
      if (obj == null) {
         obj = new BlockNetwork();
         ship.saveAttachment(BlockNetwork.class, obj);
      }

      return obj;
   }

   public static Optional<BlockNetwork> getOptional(ServerShip ship) {
      return Optional.ofNullable((BlockNetwork)ship.getAttachment(BlockNetwork.class));
   }

   public static void tickAll() {
      AIServer.MANAGER.getAllShips().stream().map(BlockNetwork::getOptional).filter(Optional::isPresent).forEach(o -> o.get().tick());
   }

   public void remove(WorldBlockPos wbp) {
      this.blockObjects.remove(wbp);
      this.blockTimestamp.remove(wbp);
   }

   public void activateObject(WorldBlockPos wbp, Object obj) {
      this.blockObjects.put(wbp, obj);
      this.blockTimestamp.put(wbp, TimeCache.time());
   }

   public <T> void forEachObject(Class<T> clazz, Consumer<T> operation) {
      this.forEachObject(clazz, $ -> true, operation);
   }

   public <T> void forAnyObject(Class<T> clazz, Predicate<T> objectFilter, Consumer<T> operation) {
      this.forAnyObject(clazz, operation, $ -> true, objectFilter);
   }

   public <T> void forAnyObject(Class<T> clazz, Consumer<T> operation) {
      this.forAnyObject(clazz, $ -> true, operation);
   }

   public <T> void forEachObject(Class<T> clazz, Predicate<WorldBlockPos> positionFilter, Consumer<T> operation) {
      this.blockObjects.forEach((wbp, obj) -> {
         if (clazz.isInstance(obj) && positionFilter.test(wbp)) {
            operation.accept(clazz.cast(obj));
         }
      });
   }

   public <T> void forAnyObject(Class<T> clazz, Consumer<T> operation, Predicate<WorldBlockPos> positionFilter, Predicate<T> objectFilter) {
      for (Entry<WorldBlockPos, Object> e : this.blockObjects.entrySet()) {
         if (positionFilter.test(e.getKey()) && clazz.isInstance(e.getValue())) {
            T obj = clazz.cast(e.getValue());
            if (!objectFilter.test(obj)) {
               return;
            }

            operation.accept(obj);
            break;
         }
      }
   }

   public boolean isExpired(long timestamp) {
      return TimeCache.time() - timestamp > 2000L;
   }

   public void tick() {
      this.blockTimestamp.entrySet().stream().filter(e -> this.isExpired(e.getValue())).map(Entry::getKey).toList().forEach(this::remove);
   }
}
