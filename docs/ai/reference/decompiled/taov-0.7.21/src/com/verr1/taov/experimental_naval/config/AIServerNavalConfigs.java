package com.verr1.taov.experimental_naval.config;

import com.verr1.taov.experimental_ai.config.AIServerTreeConfigs;
import com.verr1.taov.experimental_ai.config.AirPersistedConfig;
import com.verr1.taov.experimental_ai.config.AirTreeConfig;
import com.verr1.taov.experimental_ai.config.AirTreeConfigSchema;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.server.MinecraftServer;

public class AIServerNavalConfigs {
   public static final String AI_CONFIG_FOLDER = "ai_config/naval";
   private final Map<String, Supplier<AirTreeConfigSchema>> schemaSuppliers = new LinkedHashMap<>();
   private final AIServerTreeConfigs delegate = new AIServerTreeConfigs("naval", this::registeredTypeIds, this::defaultProfile, this::defaultSchema);

   public synchronized void registerTemplate(String typeId, Supplier<AirTreeConfigSchema> schemaSupplier) {
      if (typeId != null && !typeId.isBlank() && schemaSupplier != null) {
         this.schemaSuppliers.put(typeId.trim(), schemaSupplier);
      }
   }

   public synchronized void reload() {
      this.delegate.reload();
   }

   public synchronized void reload(MinecraftServer server) {
      this.delegate.reload(server);
   }

   public synchronized void loadConfigs(MinecraftServer server) {
      this.delegate.loadConfigs(server);
   }

   public synchronized Optional<AirPersistedConfig> getLoaded(String treeTypeId) {
      return this.delegate.getLoaded(treeTypeId);
   }

   public synchronized Optional<AirTreeConfig> configFor(String treeTypeId) {
      return this.delegate.configFor(treeTypeId);
   }

   public synchronized Map<String, AirPersistedConfig> view() {
      return this.delegate.view();
   }

   public synchronized long revision() {
      return this.delegate.revision();
   }

   public synchronized int loadedCount() {
      return this.delegate.loadedCount();
   }

   private synchronized Set<String> registeredTypeIds() {
      return Set.copyOf(this.schemaSuppliers.keySet());
   }

   private AirPersistedConfig defaultProfile(String typeId) {
      AirTreeConfigSchema schema = this.defaultSchema(typeId);
      return new AirPersistedConfig(schema.typeId(), schema.toDefaultConfig());
   }

   private synchronized AirTreeConfigSchema defaultSchema(String typeId) {
      Supplier<AirTreeConfigSchema> supplier = this.schemaSuppliers.get(typeId);
      if (supplier == null) {
         return new AirTreeConfigSchema(typeId, List.of());
      } else {
         AirTreeConfigSchema schema = supplier.get();
         return schema == null ? new AirTreeConfigSchema(typeId, List.of()) : schema;
      }
   }
}
