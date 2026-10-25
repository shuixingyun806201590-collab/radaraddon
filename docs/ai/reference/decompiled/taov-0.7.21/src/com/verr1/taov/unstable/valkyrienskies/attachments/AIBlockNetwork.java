package com.verr1.taov.unstable.valkyrienskies.attachments;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.taov.unstable.ai.api.IAIListener;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.blocks.AiBoundFakePlayer;
import java.util.HashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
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
public class AIBlockNetwork implements IAIListener {
   @JsonIgnore
   private final HashMap<WorldBlockPos, IAIListener> aiEventListeners = new HashMap<>();
   @JsonIgnore
   private final HashMap<WorldBlockPos, Object> blockObjects = new HashMap<>();
   @JsonIgnore
   private final HashMap<WorldBlockPos, Integer> blockLives = new HashMap<>();
   @JsonIgnore
   private AiBoundFakePlayer fp = null;
   @JsonIgnore
   private final Blackboard attachedData = new Blackboard();

   public void tick() {
      this.blockLives.entrySet().forEach(e -> e.setValue(e.getValue() - 1));
      this.blockLives.entrySet().stream().filter(e -> e.getValue() < 0).toList().forEach(e -> this.remove(e.getKey()));
      this.tickFakePlayer();
   }

   public Blackboard getAttachedData() {
      return this.attachedData;
   }

   public AiBoundFakePlayer getOrCreateFakePlayer(Supplier<AiBoundFakePlayer> factory) {
      if (this.fp == null) {
         this.fp = factory.get();
      }

      return this.fp;
   }

   public void tickFakePlayer() {
      if (this.fp != null && !this.fp.isInPool()) {
         this.fp.activate();
      }
   }

   private void remove(WorldBlockPos wbp) {
      this.blockLives.remove(wbp);
      this.aiEventListeners.remove(wbp);
      this.blockObjects.remove(wbp);
   }

   private void activate(WorldBlockPos key) {
      this.blockLives.put(key, 3);
   }

   public void activateListener(WorldBlockPos key, IAIListener listener) {
      this.aiEventListeners.put(key, listener);
      this.activate(key);
   }

   public void activateObject(WorldBlockPos key, Object obj) {
      this.blockObjects.put(key, obj);
      this.activate(key);
   }

   public <T> void forEachObject(Class<T> type, Consumer<T> operation) {
      this.blockObjects.values().stream().filter(type::isInstance).map(type::cast).forEach(operation);
   }

   public static AIBlockNetwork getOrCreate(ServerShip ship) {
      AIBlockNetwork obj = (AIBlockNetwork)ship.getAttachment(AIBlockNetwork.class);
      if (obj == null) {
         obj = new AIBlockNetwork();
         ship.saveAttachment(AIBlockNetwork.class, obj);
      }

      return obj;
   }

   @Nullable
   public static AIBlockNetwork get(ServerShip ship) {
      return (AIBlockNetwork)ship.getAttachment(AIBlockNetwork.class);
   }

   @Override
   public void onDiscard() {
      this.attachedData.clear();
      this.aiEventListeners.values().forEach(IAIListener::onDiscard);
   }

   @Override
   public void onPostRepair() {
      this.aiEventListeners.values().forEach(IAIListener::onPostRepair);
   }

   @Override
   public void onPreRepair() {
      this.aiEventListeners.values().forEach(IAIListener::onPreRepair);
   }

   @Override
   public void onPreRestore() {
      this.aiEventListeners.values().forEach(IAIListener::onPreRestore);
   }

   @Override
   public void onPostRestore() {
      this.aiEventListeners.values().forEach(IAIListener::onPostRestore);
   }

   @Override
   public void onProjectileImpact() {
      this.aiEventListeners.values().forEach(IAIListener::onProjectileImpact);
   }

   @Override
   public void onSpawn() {
      this.aiEventListeners.values().forEach(IAIListener::onSpawn);
   }
}
