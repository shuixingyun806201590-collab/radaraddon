package com.verr1.taov.compact.vmod;

import com.verr1.taov.TaovMod;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.jetbrains.annotations.NotNull;

public class VModSchematicLoader implements ResourceManagerReloadListener {
   public static final VModSchematicLoader INSTANCE = new VModSchematicLoader();
   private static final String FOLDER = "vmod";
   private Map<String, byte[]> schematicCache = Map.of();

   private VModSchematicLoader() {
   }

   public void m_6213_(@NotNull ResourceManager resourceManager) {
      Map<String, byte[]> loaded = new HashMap<>();
      Map<ResourceLocation, Resource> resources = resourceManager.m_214159_("vmod", path -> path.m_135815_().endsWith(".vschem"));
      resources.forEach((location, resource) -> {
         String filename = location.m_135815_();
         String simpleName = location.m_135815_();
         int lastSlash = simpleName.lastIndexOf(47);
         if (lastSlash >= 0) {
            simpleName = simpleName.substring(lastSlash + 1);
         }

         if (simpleName.endsWith(".vschem")) {
            simpleName = simpleName.substring(0, simpleName.length() - 7);
         }

         try (InputStream stream = resource.m_215507_()) {
            byte[] bytes = stream.readAllBytes();
            loaded.put(simpleName, bytes);
         } catch (IOException var11) {
            TaovMod.LOGGER.error("Failed to load VMod schematic {}", location, var11);
         }
      });
      this.schematicCache = Collections.unmodifiableMap(loaded);
      TaovMod.LOGGER.info("Loaded {} VMod schematics", this.schematicCache.size());
   }

   public byte[] getSchematic(String name) {
      return this.schematicCache.get(name);
   }
}
