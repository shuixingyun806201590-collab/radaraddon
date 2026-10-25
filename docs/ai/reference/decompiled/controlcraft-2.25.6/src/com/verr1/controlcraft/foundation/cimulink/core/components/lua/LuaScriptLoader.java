package com.verr1.controlcraft.foundation.cimulink.core.components.lua;

import com.verr1.controlcraft.ControlCraft;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import org.jetbrains.annotations.NotNull;

public class LuaScriptLoader extends SimplePreparableReloadListener<Map<String, String>> {
   private static final String LUA_PATH = "lua";
   private static final Predicate<ResourceLocation> LUA_FILTER = rl -> rl.m_135815_().endsWith(".lua");
   public static final Map<String, String> LUA_SCRIPTS = new ConcurrentHashMap<>();

   @NotNull
   protected Map<String, String> prepare(ResourceManager resourceManager, @NotNull ProfilerFiller profiler) {
      Map<String, String> scripts = new HashMap<>();
      Map<ResourceLocation, Resource> resources = resourceManager.m_214159_("lua", LUA_FILTER);

      for (Entry<ResourceLocation, Resource> entry : resources.entrySet()) {
         ResourceLocation loc = entry.getKey();
         if (loc.m_135827_().equals("vscontrolcraft")) {
            Resource res = entry.getValue();

            try (InputStream is = res.m_215507_()) {
               String content = new String(is.readAllBytes(), StandardCharsets.UTF_8);
               String fileName = loc.m_135815_().substring(loc.m_135815_().lastIndexOf(47) + 1);
               scripts.put(fileName, content);
            } catch (IOException var14) {
               System.err.println("Failed to load Lua script: " + loc + " - " + var14.getMessage());
            }
         }
      }

      return scripts;
   }

   protected void apply(@NotNull Map<String, String> scripts, @NotNull ResourceManager resourceManager, @NotNull ProfilerFiller profiler) {
      LUA_SCRIPTS.clear();
      LUA_SCRIPTS.putAll(scripts);
      ControlCraft.LOGGER.info("Loaded {} Lua scripts.", LUA_SCRIPTS.size());
   }

   public static String getScript(String fileName) {
      String cached = LUA_SCRIPTS.get(fileName);
      if (cached != null) {
         return cached;
      } else {
         String bundled = loadBundledScript(fileName);
         if (bundled != null) {
            LUA_SCRIPTS.put(fileName, bundled);
         }

         return bundled;
      }
   }

   private static String loadBundledScript(String fileName) {
      String resourcePath = "data/vscontrolcraft/lua/" + fileName;

      try {
         String var3;
         try (InputStream is = LuaScriptLoader.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (is == null) {
               return null;
            }

            var3 = new String(is.readAllBytes(), StandardCharsets.UTF_8);
         }

         return var3;
      } catch (IOException var7) {
         ControlCraft.LOGGER.warn("Failed to read bundled Lua script {}: {}", resourcePath, var7.getMessage());
         return null;
      }
   }
}
